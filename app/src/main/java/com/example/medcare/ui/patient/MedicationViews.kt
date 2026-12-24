package com.example.medcare.ui.patient

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.MedicationPhase
import com.example.medcare.data.Prescription
import com.example.medcare.data.PrescriptionSchedule
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.theme.medCareColors
import java.time.LocalDate

/** Các đơn mới nhất trước; mỗi nhóm là một lần khám. */
internal fun List<Prescription>.byVisit(): List<List<Prescription>> =
    groupBy { it.encounterId }.values.sortedByDescending { it.first().prescribedAt.orEmpty() }

@Composable
internal fun PrescriptionHeader(items: List<Prescription>) {
    Column {
        Text(
            items.first().prescribedAt?.let { "Kê lúc ${ClinicSchedule.formatDateTime(it)}" } ?: "Chưa ghi nhận giờ kê đơn",
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary
        )
        items.first().doctorName?.takeIf(String::isNotBlank)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Một loại thuốc: liều dùng, ngày bắt đầu, số ngày uống và tiến độ. */
@Composable
internal fun MedicationCourse(prescription: Prescription, footer: @Composable () -> Unit = {}) {
    val today = LocalDate.now()
    val phase = prescription.phase(today)
    val start = prescription.start
    val days = prescription.durationDays
    Surface(
        color = MaterialTheme.medCareColors.surfaceSubtle, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(prescription.medicine, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                MedCareStatusBadge(
                    text = phase.label,
                    containerColor = when (phase) {
                        MedicationPhase.ACTIVE -> MaterialTheme.medCareColors.successContainer
                        MedicationPhase.UPCOMING -> MaterialTheme.medCareColors.warningContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    contentColor = when (phase) {
                        MedicationPhase.ACTIVE -> MaterialTheme.medCareColors.onSuccessContainer
                        MedicationPhase.UPCOMING -> MaterialTheme.medCareColors.onWarningContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CourseFact("Liều lượng", prescription.dosage?.takeIf(String::isNotBlank) ?: "Theo chỉ dẫn", Modifier.weight(1.2f))
                CourseFact("Bắt đầu uống", start?.let { ClinicSchedule.formatDate(it.toString()) } ?: "Khi cần", Modifier.weight(1f))
                CourseFact("Số ngày", days?.let { "$it ngày" } ?: "Khi cần", Modifier.weight(0.7f))
            }
            if (start != null && days != null) {
                val index = PrescriptionSchedule.dayIndex(start, days, today)
                LinearProgressIndicator(progress = { index / days.toFloat() }, modifier = Modifier.fillMaxWidth())
                Text(
                    when (phase) {
                        MedicationPhase.UPCOMING -> "Bắt đầu từ ${ClinicSchedule.formatDate(start.toString())}"
                        MedicationPhase.FINISHED -> "Đã hết đợt uống ngày ${ClinicSchedule.formatDate(prescription.end.toString())}"
                        else -> "Ngày thứ $index trên $days, uống tới hết ${ClinicSchedule.formatDate(prescription.end.toString())}"
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            prescription.instructions?.takeIf(String::isNotBlank)?.let { Text("Cách dùng: $it", style = MaterialTheme.typography.bodyMedium) }
            footer()
        }
    }
}

@Composable
private fun CourseFact(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}
