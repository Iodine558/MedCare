package com.example.medcare.ui.patient

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.medcare.data.PatientUpdate
import com.example.medcare.data.PatientUpdateDestination
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareSubScreenTopBar
import com.example.medcare.ui.state.UiState

@Composable
fun PatientNotificationsScreen(
    state: UiState<List<PatientUpdate>>,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onClearAll: () -> Unit,
    onNavigate: (PatientUpdateDestination) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    ) {
        MedCareSubScreenTopBar(
            title = "Thông báo",
            subtitle = "Cập nhật sức khỏe của bạn",
            onBack = onBack,
            trailingIcon = Icons.Default.Notifications,
            trailingContentDescription = "Thông báo"
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(28.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Luôn cập nhật", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Lịch khám, kết quả, đơn thuốc và chẩn đoán từ bác sĩ.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
            if (state is UiState.Success && state.data.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Tất cả (${state.data.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = onClearAll) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Xóa tất cả")
                        }
                    }
                }
                items(state.data, key = { it.fingerprint }) { update ->
                    PatientUpdateCard(update, Modifier.animateItem(), onClick = { onNavigate(update.destination) })
                }
                item {
                    Text(
                        "Xóa chỉ áp dụng trên thiết bị này. Cập nhật mới sẽ xuất hiện lại.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                item {
                    MedCareStateContent(
                        state = state,
                        onRetry = onRetry,
                        loadingMessage = "Đang tải thông báo..."
                    ) {
                        MedCareEmptyState(
                            title = "Chưa có thông báo.",
                            message = "Khi có cập nhật mới, bạn sẽ thấy ở đây.",
                            icon = Icons.Default.NotificationsNone
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PatientUpdateCard(update: PatientUpdate, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val (category, action, icon) = when (update.destination) {
        PatientUpdateDestination.APPOINTMENTS -> Triple("LỊCH KHÁM", "Xem lịch khám", Icons.Default.Event)
        PatientUpdateDestination.RESULTS -> Triple("KẾT QUẢ XÉT NGHIỆM", "Xem kết quả", Icons.Default.Science)
        PatientUpdateDestination.PRESCRIPTIONS -> Triple("ĐƠN THUỐC", "Xem đơn thuốc", Icons.Default.Medication)
        PatientUpdateDestination.PROFILE -> Triple("HỒ SƠ BỆNH ÁN", "Xem hồ sơ", Icons.Default.Person)
    }
    MedCareCard(onClick = onClick, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        icon,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    category,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(update.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(update.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    action,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}
