package com.example.medcare.data

import android.app.NotificationManager
import android.content.Context
import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

object PushNotifications {
    private const val PREFS = "medcare_push"
    private const val ACCOUNT = "account"
    private const val TOKEN = "token"
    private const val WORK = "register_push_device"
    const val NOTIFICATION_TAG = "consultation_result"
    const val DOCTOR_NOTIFICATION_TAG = "doctor_booking:"
    private val lock = Any()
    private val _doctorBookings = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val doctorBookings = _doctorBookings.asSharedFlow()

    fun activate(context: Context, accountId: Long) = synchronized(lock) {
        val previous = activeAccount(context)
        if (previous > 0 && previous != accountId) deactivate(context)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(ACCOUNT, accountId).apply()
        scheduleRegistration(context)
    }

    fun activeAccount(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(ACCOUNT, -1L)

    fun registeredToken(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(TOKEN, null)

    fun deactivate(context: Context) = synchronized(lock) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(ACCOUNT).remove(TOKEN).apply()
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.activeNotifications.filter {
            it.tag == NOTIFICATION_TAG || it.tag == NotificationHelper.QUEUE_TAG || it.tag?.startsWith(DOCTOR_NOTIFICATION_TAG) == true
        }.forEach {
            manager.cancel(it.tag, it.id)
        }
    }

    fun saveRegisteredToken(context: Context, accountId: Long, token: String) = synchronized(lock) {
        if (activeAccount(context) == accountId) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(TOKEN, token).apply()
        }
    }

    fun displayResult(context: Context, data: Map<String, String>) = synchronized(lock) {
        val accountId = activeAccount(context)
        val session = AuthSessionManager(context)
        val account = session.restore()
        if (session.isDemoSession() || account?.accountId != accountId || account.role != UserRole.PATIENT) return@synchronized
        val eventId = consultationResultEventId(data, accountId) ?: return@synchronized
        try {
            PatientNotificationInbox(MedCareDatabase.getInstance(context))
                .recordResult(PatientNotificationInbox.source(isDemo = false), accountId, eventId)
        } catch (error: SQLiteException) {
            Log.e("MedCarePush", "Could not save result notification", error)
        }
        NotificationHelper.sendConsultationResult(context, eventId)
    }

    fun displayDoctorBooking(context: Context, data: Map<String, String>) = synchronized(lock) {
        val session = AuthSessionManager(context)
        val account = session.restore()
        if (session.isDemoSession() || account?.accountId != activeAccount(context)) return@synchronized
        val eventId = doctorBookingEventId(data, account.accountId, account.role) ?: return@synchronized
        NotificationHelper.sendDoctorBooking(context, eventId)
        _doctorBookings.tryEmit(account.accountId)
    }

    fun displayQueueAbsence(context: Context, data: Map<String, String>) = synchronized(lock) {
        val session = AuthSessionManager(context)
        val account = session.restore()
        val accountId = activeAccount(context)
        if (data["type"] != "queue_absent" || session.isDemoSession() || account?.role != UserRole.PATIENT ||
            account.accountId != accountId || data["account_id"]?.toLongOrNull() != accountId
        ) return@synchronized
        val appointmentId = data["event_id"]?.toLongOrNull() ?: return@synchronized
        val until = data["absent_until"]?.toLongOrNull() ?: return@synchronized
        NotificationHelper.sendAbsenceCountdown(context, appointmentId, data["room_name"] ?: "phòng khám", until)
    }

    fun scheduleRegistration(context: Context) {
        if (FirebaseApp.getApps(context).isEmpty()) return
        val work = OneTimeWorkRequestBuilder<PushRegistrationWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, work)
    }
}

class PushRegistrationWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val session = AuthSessionManager(applicationContext)
        val account = session.restore()
        val token = session.getAccessToken()
        if (account == null || account.role !in setOf(UserRole.PATIENT, UserRole.DOCTOR) || session.isDemoSession() ||
            account.accountId != PushNotifications.activeAccount(applicationContext) || token == null
        ) return@withContext Result.failure()
        try {
            val deviceToken = Tasks.await(FirebaseMessaging.getInstance().token)
            val api = MedCareApiClient(tokenProvider = { token })
            api.putJsonObject("/notification-device", JSONObject().put("token", deviceToken))
            PushNotifications.saveRegisteredToken(applicationContext, account.accountId, deviceToken)
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiException.UnauthorizedException) {
            Log.w("MedCarePush", "Push registration requires a fresh login")
            Result.failure()
        } catch (error: Exception) {
            Log.w("MedCarePush", "Push registration failed; retrying", error)
            Result.retry()
        }
    }
}

class MedCareMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        PushNotifications.scheduleRegistration(this)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        PushNotifications.displayResult(this, message.data)
        PushNotifications.displayDoctorBooking(this, message.data)
        PushNotifications.displayQueueAbsence(this, message.data)
    }
}

internal fun doctorBookingEventId(
    data: Map<String, String>,
    activeAccount: Long,
    role: UserRole
): Long? {
    if (role != UserRole.DOCTOR || data["type"] != "doctor_booking" || activeAccount <= 0) return null
    if (data["account_id"]?.toLongOrNull() != activeAccount) return null
    return data["event_id"]?.toLongOrNull()?.takeIf { it > 0 }
}

internal fun consultationResultEventId(data: Map<String, String>, activeAccount: Long): Long? {
    if (data["type"] != "consultation_result" || activeAccount <= 0) return null
    if (data["account_id"]?.toLongOrNull() != activeAccount) return null
    return data["event_id"]?.toLongOrNull()?.takeIf { it > 0 }
}
