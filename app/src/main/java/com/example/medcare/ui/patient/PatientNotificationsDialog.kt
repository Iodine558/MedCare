package com.example.medcare.ui.patient

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.medcare.data.PatientNotification
import com.example.medcare.ui.state.UiState
import java.text.DateFormat
import java.util.Date

@Composable
fun PatientNotificationsDialog(
    state: UiState<List<PatientNotification>>,
    onDismiss: () -> Unit,
    onRetry: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thông báo") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Thông báo kết quả khám nhận trên thiết bị này từ khi cập nhật ứng dụng.",
                    style = MaterialTheme.typography.bodySmall
                )
                when (state) {
                    UiState.Loading -> Text("Đang tải thông báo...")
                    is UiState.Error -> {
                        Text(state.title)
                        TextButton(onClick = onRetry) { Text("Thử lại") }
                    }
                    is UiState.Empty -> Text(state.message)
                    is UiState.Success -> {
                        if (state.data.isEmpty()) {
                            Text("Chưa có thông báo.")
                        } else {
                            state.data.forEach { notification ->
                                HorizontalDivider()
                                Text("Có cập nhật kết quả khám mới", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                        .format(Date(notification.receivedAt)),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } }
    )
}
