package com.example.medcare.ui.doctor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.medcare.data.AppNotification
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.NotificationType
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.theme.medCareColors

@Composable
fun DoctorNotificationDialog(
    notifications: List<AppNotification>,
    onMarkAllRead: () -> Unit,
    onOpen: (AppNotification) -> Unit,
    onDismiss: () -> Unit,
    errorMessage: String? = null,
    hint: String? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thông báo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            errorMessage?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            hint?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (notifications.isEmpty()) {
                MedCareEmptyState(
                    title = "Chưa có thông báo",
                    message = "Lịch hẹn mới, check-in và hủy lịch của bệnh nhân sẽ hiện ở đây."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(notifications, key = { it.id }) { item ->
                        MedCareCard(
                            onClick = { onOpen(item) },
                            containerColor = if (item.isRead) MaterialTheme.medCareColors.surfaceSubtle else MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(
                                    if (item.type == NotificationType.APPOINTMENT) Icons.Default.EventAvailable else Icons.Default.MedicalServices,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (item.isRead) FontWeight.Normal else FontWeight.Bold
                                    )
                                    Text(item.message, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        ClinicSchedule.formatDateTime(item.createdAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        },
        confirmButton = {
            if (notifications.any { !it.isRead }) TextButton(onClick = onMarkAllRead) { Text("Đánh dấu đã đọc") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Đóng") } }
    )
}
