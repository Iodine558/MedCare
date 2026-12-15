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
import kotlinx.coroutines.withContext
import org.json.JSONObject

object PushNotifications {
    private const val PREFS = "medcare_push"
    private const val ACCOUNT = "account"
    private const val TOKEN = "token"
    private const val WORK = "register_push_device"
    const val NOTIFICATION_TAG = "consultation_result"
    private val lock = Any()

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
        manager.activeNotifications.filter { it.tag == NOTIFICATION_TAG }.forEach {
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
        val eventId = consultationResultEventId(data, accountId) ?: return@synchronized
        try {
            PatientNotificationInbox(MedCareDatabase.getInstance(context))
                .recordResult(PatientNotificationInbox.source(isDemo = false), accountId, eventId)
        } catch (error: SQLiteException) {
            Log.e("MedCarePush", "Could not save result notification", error)
        }
        NotificationHelper.sendConsultationResult(context, eventId)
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
        if (account == null || account.role != UserRole.PATIENT || session.isDemoSession() ||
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
    }
}

internal fun consultationResultEventId(data: Map<String, String>, activeAccount: Long): Long? {
    if (data["type"] != "consultation_result" || activeAccount <= 0) return null
    if (data["account_id"]?.toLongOrNull() != activeAccount) return null
    return data["event_id"]?.toLongOrNull()?.takeIf { it > 0 }
}
