package com.example.medcare.ui.doctor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.medcare.data.AppointmentStatus
import com.example.medcare.data.QueueEntry
import com.example.medcare.ui.components.MedCareFormDialog
import com.example.medcare.ui.components.MedCareStatusBadge

/** Bác sĩ đổi trạng thái lượt khám; chỉ hiện những trạng thái được phép chuyển tới. */
@Composable
internal fun VisitStatusDialog(
    visit: QueueEntry,
    isBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onOpenRecord: () -> Unit,
    onSave: (String) -> Unit
) {
    var selected by rememberSaveable(visit.appointmentId) { mutableStateOf<String?>(null) }
    MedCareFormDialog(
        title = "Cập nhật trạng thái",
        subtitle = "${visit.patientName}, ${visit.appointmentCode}",
        confirmText = if (selected == AppointmentStatus.CANCELLED) "Hủy lượt khám" else "Lưu trạng thái",
        confirmEnabled = selected != null,
        isDestructive = selected == AppointmentStatus.CANCELLED,
        isBusy = isBusy,
        error = error,
        onDismiss = onDismiss,
        onConfirm = { selected?.let(onSave) },
        secondaryText = "Mở bệnh án".takeIf { selected == AppointmentStatus.COMPLETED },
        onSecondary = onOpenRecord
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Hiện tại", style = MaterialTheme.typography.titleSmall)
            MedCareStatusBadge(text = AppointmentStatus.label(visit.status))
        }
        Text("Chuyển sang", style = MaterialTheme.typography.titleSmall)
        Column(Modifier.selectableGroup()) {
            AppointmentStatus.nextStatuses(visit.status).forEach { status ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = selected == status,
                            enabled = !isBusy,
                            role = Role.RadioButton,
                            onClick = { selected = status }
                        )
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RadioButton(selected = selected == status, onClick = null, enabled = !isBusy)
                    Column {
                        Text(AppointmentStatus.label(status), style = MaterialTheme.typography.titleSmall)
                        Text(
                            statusHint(status),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun statusHint(status: String): String = when (status) {
    AppointmentStatus.CHECKED_IN -> "Bệnh nhân đã đến, cấp số thứ tự chờ khám."
    AppointmentStatus.IN_PROGRESS -> "Mời bệnh nhân vào phòng khám."
    AppointmentStatus.COMPLETED -> "Cần có chẩn đoán trong phiếu khám."
    AppointmentStatus.CANCELLED -> "Bệnh nhân được báo hủy, không khôi phục lại được."
    else -> ""
}
