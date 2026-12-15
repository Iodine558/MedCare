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
import com.example.medcare.data.MedCareRepository

@Composable
fun DoctorNotificationDialog(
    accountId: Long,
    repository: MedCareRepository?,
    onDismiss: () -> Unit
) {
    var notifications by remember(accountId) {
        mutableStateOf(
            if (repository != null && accountId > 0L) {
                repository.getNotificationsForAccount(accountId)
            } else emptyList()
        )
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
                if (notifications.isEmpty()) {
                    // Demo notifications sent from Patient actions
                    DoctorNotificationItemCard(
                        title = "Bệnh nhân Nguyễn Minh An vừa đặt lịch khám mới",
                        message = "Thời gian: 09:00 (Khám định kỳ Hô hấp) • Mã hẹn: APT-DEMO-001 tại Phòng 204",
                        time = "Vừa xong",
                        isUnread = true
                    )
                    DoctorNotificationItemCard(
                        title = "Kết quả CLS X-Quang ngực thẳng mới",
                        message = "Bệnh nhân Lê Thị Mai (BN-2024-0902) đã hoàn tất kết quả chụp X-Quang ngực.",
                        time = "15 phút trước",
                        isUnread = true
                    )
                    DoctorNotificationItemCard(
                        title = "Nhắc nhở lịch trực ca Sáng",
                        message = "Ca làm việc tại Phòng khám 204 bắt đầu từ 07:30. Dự kiến có 12 bệnh nhân đặt trước.",
                        time = "1 giờ trước",
                        isUnread = false
                    )
                } else {
                    notifications.forEach { notif ->
                        DoctorNotificationItemCard(
                            title = notif.title,
                            message = notif.message,
                            time = notif.createdAt.replace("T", " "),
                            isUnread = !notif.isRead
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (repository != null && accountId > 0L) {
                        repository.markNotificationsAsRead(accountId)
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006194))
            ) {
                Text("Đánh dấu tất cả đã đọc")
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
