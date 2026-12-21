package com.example.medcare.ui.doctor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medcare.data.AppNotification
import com.example.medcare.data.AppointmentDetails
import com.example.medcare.data.MedCareRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DoctorNotificationDialog(
    accountId: Long,
    repository: MedCareRepository?,
    notifications: List<AppNotification>,
    loadingNotifications: Boolean,
    notificationError: String?,
    markingNotifications: Boolean,
    pushWarning: String?,
    onMarkRead: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var appointments by remember(accountId) { mutableStateOf<List<AppointmentDetails>>(emptyList()) }
    var loading by remember(accountId) { mutableStateOf(true) }
    var error by remember(accountId) { mutableStateOf<String?>(null) }

    LaunchedEffect(accountId, repository) {
        loading = true
        error = null
        try {
            appointments = withContext(Dispatchers.IO) {
                if (repository != null && accountId > 0L) {
                    repository.getAppointmentsForDoctor(accountId)
                        .filter { it.appointment.status in setOf("CHO_KHAM", "DA_DAT", "DA_XAC_NHAN", "DA_CHECK_IN", "DANG_KHAM") }
                } else {
                    emptyList()
                }
            }
        } catch (exception: kotlinx.coroutines.CancellationException) {
            throw exception
        } catch (exception: Exception) {
            error = exception.message ?: "Không thể tải thông báo và lịch hẹn."
        } finally {
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = Color(0xFF006194))
                    Text("Thông báo Bác sĩ", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF131B2E))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pushWarning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (loading || loadingNotifications) Text("Đang tải...")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                notificationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!loading && !loadingNotifications && error == null && notificationError == null &&
                    notifications.isEmpty() && appointments.isEmpty()
                ) {
                    Text("Chưa có thông báo hoặc lịch hẹn đang chờ.")
                }
                notifications.forEach { notif ->
                    DoctorNotificationItemCard(
                        title = notif.title,
                        message = notif.message,
                        time = notif.createdAt.replace("T", " "),
                        isUnread = !notif.isRead
                    )
                }
                if (appointments.isNotEmpty()) {
                    Text("Lịch hẹn đang chờ", style = MaterialTheme.typography.titleSmall)
                }
                appointments.forEach { details ->
                    DoctorNotificationItemCard(
                        title = "Lịch khám: ${details.patientName}",
                        message = "Mã hẹn: ${details.appointment.code}",
                        time = details.appointment.time.replace("T", " "),
                        isUnread = false
                    )
                }
            }
        },
        confirmButton = {
            if (repository != null && notifications.any { !it.isRead }) {
                Button(
                    onClick = { notifications.maxOfOrNull { it.id }?.let(onMarkRead) },
                    enabled = !markingNotifications,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006194))
                ) {
                    Text(if (markingNotifications) "Đang lưu..." else "Đánh dấu thông báo đã đọc")
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Đóng")
            }
        }
    )
}

@Composable
private fun DoctorNotificationItemCard(
    title: String,
    message: String,
    time: String,
    isUnread: Boolean
) {
    Surface(
        color = if (isUnread) Color(0xFFEAEDFF) else Color(0xFFF2F3FF),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (isUnread) Color(0xFF006194) else Color(0xFF707881)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (title.contains("lịch", ignoreCase = true)) Icons.Default.EventAvailable else Icons.Default.MedicalServices,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF131B2E))
                Text(message, fontSize = 12.sp, color = Color(0xFF3F4850))
                Text(time, fontSize = 10.sp, color = Color(0xFF707881))
            }
        }
    }
}
