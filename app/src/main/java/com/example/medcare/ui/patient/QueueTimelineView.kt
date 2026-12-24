package com.example.medcare.ui.patient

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.medcare.data.AppointmentStatus
import com.example.medcare.data.QueueRules
import com.example.medcare.data.QueueSpot
import com.example.medcare.data.QueueTimeline
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.delay

/** Số giây còn lại, tự giảm mỗi giây. */
@Composable
fun rememberRemainingSeconds(untilMillis: Long): Long {
    val remaining by produceState(QueueRules.remainingSeconds(untilMillis, System.currentTimeMillis()), untilMillis) {
        while (value > 0) {
            delay(500)
            value = QueueRules.remainingSeconds(untilMillis, System.currentTimeMillis())
        }
    }
    return remaining
}

fun formatCountdown(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)

@Composable
internal fun AbsenceCountdown(untilMillis: Long, roomName: String, isBusy: Boolean, onReturned: () -> Unit) {
    val remaining = rememberRemainingSeconds(untilMillis)
    Surface(
        color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Bác sĩ đã gọi nhưng chưa thấy bạn", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(formatCountdown(remaining), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Text(
                if (remaining > 0) "Hãy quay lại $roomName. Hết giờ, lượt của bạn lùi ${QueueRules.PUSH_BACK_STEPS} số."
                else "Đã hết giờ chờ, lượt của bạn đang được lùi xuống.",
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center
            )
            if (remaining > 0) {
                MedCarePrimaryButton("Tôi đã quay lại phòng khám", onReturned, Modifier.fillMaxWidth(), loading = isBusy)
            }
        }
    }
}

/** Dòng hàng đợi của phòng khám. Chỉ hiện số thứ tự, không lộ tên người khác. */
@Composable
internal fun QueueTimelineView(timeline: QueueTimeline) {
    val mine = timeline.mine
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QueueFact("Số của bạn", mine?.number?.toString() ?: "-", Modifier.weight(1f), isStrong = true)
            QueueFact("Đang khám", timeline.inExam?.number?.toString() ?: "Trống", Modifier.weight(1f))
            QueueFact("Chờ trước", timeline.aheadCount.toString(), Modifier.weight(1f))
            QueueFact("Chờ sau", timeline.afterCount.toString(), Modifier.weight(1f))
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.Top
        ) {
            timeline.spots.forEachIndexed { index, spot ->
                if (index > 0) {
                    Box(Modifier.padding(top = 21.dp).width(14.dp)) {
                        Surface(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.width(14.dp).size(width = 14.dp, height = 2.dp)) {}
                    }
                }
                QueueStop(spot)
            }
        }
        if (mine != null && mine.status != AppointmentStatus.IN_PROGRESS) {
            Text(
                if (timeline.aheadCount == 0) "Bạn là người tiếp theo, hãy ở gần ${timeline.roomName}."
                else "Dự kiến chờ khoảng ${timeline.waitMinutes} phút.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun QueueFact(label: String, value: String, modifier: Modifier, isStrong: Boolean = false) {
    Surface(
        color = if (isStrong) MaterialTheme.colorScheme.primary else MaterialTheme.medCareColors.surfaceSubtle,
        contentColor = if (isStrong) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.medium, modifier = modifier
    ) {
        Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
private fun QueueStop(spot: QueueSpot) {
    val label = when {
        spot.isMine -> "Bạn"
        spot.status == AppointmentStatus.IN_PROGRESS -> "Đang khám"
        spot.status == AppointmentStatus.COMPLETED -> "Đã xong"
        spot.isAbsent -> "Vắng"
        else -> "Đang chờ"
    }
    val container = when {
        spot.isMine -> MaterialTheme.colorScheme.primary
        spot.status == AppointmentStatus.IN_PROGRESS -> MaterialTheme.medCareColors.successContainer
        spot.isAbsent -> MaterialTheme.medCareColors.warningContainer
        spot.status == AppointmentStatus.COMPLETED -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.surface
    }
    val content = when {
        spot.isMine -> MaterialTheme.colorScheme.onPrimary
        spot.status == AppointmentStatus.IN_PROGRESS -> MaterialTheme.medCareColors.onSuccessContainer
        spot.isAbsent -> MaterialTheme.medCareColors.onWarningContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        Modifier.width(60.dp).clearAndSetSemantics { contentDescription = "Số ${spot.number}, $label" },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            shape = CircleShape, color = container, contentColor = content, modifier = Modifier.size(44.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Box(contentAlignment = Alignment.Center) { Text(spot.number.toString(), style = MaterialTheme.typography.titleMedium) }
        }
        Text(
            label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
            fontWeight = if (spot.isMine) FontWeight.Bold else FontWeight.Normal
        )
    }
}
