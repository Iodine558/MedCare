package com.example.medcare.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.DoctorReview
import com.example.medcare.data.MediaVault
import com.example.medcare.data.RatingSummary
import com.example.medcare.data.ReviewStatus
import com.example.medcare.ui.theme.medCareColors
import java.util.Locale

fun RatingSummary?.label(): String =
    this?.average?.let { "${String.format(Locale("vi", "VN"), "%.1f", it)} ($count đánh giá)" } ?: "Chưa có đánh giá"

@Composable
fun StarRow(rating: Int, size: Dp = 18.dp) {
    Row(Modifier.clearAndSetSemantics { contentDescription = "$rating trên 5 sao" }) {
        repeat(5) { index ->
            Icon(
                if (index < rating) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = null,
                tint = MaterialTheme.medCareColors.warning, modifier = Modifier.size(size)
            )
        }
    }
}

@Composable
fun ReviewStatusBadge(status: ReviewStatus) = MedCareStatusBadge(
    text = status.label,
    containerColor = when (status) {
        ReviewStatus.PENDING -> MaterialTheme.medCareColors.warningContainer
        ReviewStatus.APPROVED -> MaterialTheme.medCareColors.successContainer
        ReviewStatus.REJECTED -> MaterialTheme.colorScheme.errorContainer
    },
    contentColor = when (status) {
        ReviewStatus.PENDING -> MaterialTheme.medCareColors.onWarningContainer
        ReviewStatus.APPROVED -> MaterialTheme.medCareColors.onSuccessContainer
        ReviewStatus.REJECTED -> MaterialTheme.colorScheme.onErrorContainer
    }
)

/** Một đánh giá; [title] là tên hiển thị phù hợp với người đang xem. */
@Composable
fun ReviewCard(
    review: DoctorReview,
    title: String,
    vault: MediaVault?,
    showStatus: Boolean,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {}
) {
    MedCareCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        ClinicSchedule.formatDateTime(review.createdAt), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (showStatus) ReviewStatusBadge(review.status)
            }
            StarRow(review.rating)
            if (review.isComplaint) {
                Text("Người bệnh gửi kèm khiếu nại", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
            }
            if (review.reasons.isNotEmpty()) {
                Text("Lý do: ${review.reasons.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium)
            }
            review.comment?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (review.media.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    review.media.forEach { MediaThumbnail(it, vault, title = "Bằng chứng kèm đánh giá") }
                }
            }
            if (showStatus) review.rejectReason?.let {
                Text("Lý do từ chối: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            actions()
        }
    }
}
