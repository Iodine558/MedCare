package com.example.medcare.ui.doctor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.medcare.data.AppointmentStatus
import com.example.medcare.data.QueueEntry
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.patient.formatCountdown
import com.example.medcare.ui.patient.rememberRemainingSeconds
import com.example.medcare.ui.theme.medCareColors

/** Hàng đợi hôm nay theo đúng thứ tự sẽ gọi; chạm vào một số để mở phiếu khám. */
@Composable
internal fun QueueDiagram(entries: List<QueueEntry>, onOpen: (QueueEntry) -> Unit) {
    val line = entries.filter { it.queueNumber != null && it.status != AppointmentStatus.COMPLETED }
        .sortedWith(compareBy({ it.status != AppointmentStatus.IN_PROGRESS }, { it.order }))
    if (line.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Sơ đồ hàng đợi", style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Top) {
            line.forEachIndexed { index, entry ->
                if (index > 0) {
                    Box(Modifier.padding(top = 23.dp)) {
                        Surface(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.size(12.dp, 2.dp)) {}
                    }
                }
                val isInExam = entry.status == AppointmentStatus.IN_PROGRESS
                val state = if (isInExam) "Đang khám" else if (entry.absentUntil != null) "Vắng" else "Chờ ${index + if (line.first().status == AppointmentStatus.IN_PROGRESS) 0 else 1}"
                Column(
                    Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Surface(
                        onClick = { onOpen(entry) }, shape = CircleShape,
                        color = when {
                            isInExam -> MaterialTheme.colorScheme.primary
                            entry.absentUntil != null -> MaterialTheme.medCareColors.warningContainer
                            else -> MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = when {
                            isInExam -> MaterialTheme.colorScheme.onPrimary
                            entry.absentUntil != null -> MaterialTheme.medCareColors.onWarningContainer
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Số ${entry.queueNumber}, ${entry.patientName}, $state" }
                    ) {
                        Box(contentAlignment = Alignment.Center) { Text("${entry.queueNumber}", style = MaterialTheme.typography.titleMedium) }
                    }
                    Text(
                        entry.patientName.substringAfterLast(' '), style = MaterialTheme.typography.labelMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(state, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Đồng hồ chờ người vắng mặt và nút gọi lại. */
@Composable
internal fun AbsentRow(untilMillis: Long, patientName: String, enabled: Boolean, onRecall: () -> Unit) {
    val remaining = rememberRemainingSeconds(untilMillis)
    Surface(
        color = MaterialTheme.medCareColors.warningContainer, contentColor = MaterialTheme.medCareColors.onWarningContainer,
        shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (remaining > 0) "Vắng mặt, còn ${formatCountdown(remaining)} để quay lại" else "Hết giờ chờ, đang lùi lượt",
                style = MaterialTheme.typography.titleSmall
            )
            MedCareTonalButton(
                "Gọi lại ngay", onRecall, Modifier.fillMaxWidth().semantics { contentDescription = "Gọi lại $patientName" }, enabled = enabled
            )
        }
    }
}
