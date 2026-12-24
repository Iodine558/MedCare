package com.example.medcare.ui.patient

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.medcare.data.MediaImportResult
import com.example.medcare.data.PatientBookingItem
import com.example.medcare.data.ReviewMedia
import com.example.medcare.data.ReviewRepository
import com.example.medcare.data.ReviewResult
import com.example.medcare.data.ReviewRules
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareFormDialog
import com.example.medcare.ui.components.MedCareFormField
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.components.MediaThumbnail
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Attachment(val uri: Uri) {
    var progress by mutableFloatStateOf(0f)
    var media by mutableStateOf<ReviewMedia?>(null)
    var error by mutableStateOf<String?>(null)
    var job: Job? = null
}

/** Bệnh nhân đánh giá bác sĩ của một lịch đã khám xong. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReviewDialog(
    booking: PatientBookingItem,
    accountId: Long,
    reviews: ReviewRepository,
    onDismiss: () -> Unit,
    onSubmitted: (String) -> Unit
) {
    var rating by remember { mutableIntStateOf(0) }
    val reasons = remember { mutableStateListOf<String>() }
    var comment by remember { mutableStateOf("") }
    var isComplaint by remember { mutableStateOf(false) }
    val attachments = remember { mutableStateListOf<Attachment>() }
    var isSending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun upload(item: Attachment) {
        item.error = null
        item.progress = 0f
        item.job = scope.launch {
            when (val result = reviews.media.import(item.uri) { item.progress = it }) {
                is MediaImportResult.Success -> item.media = result.media
                is MediaImportResult.Error -> item.error = result.message
            }
        }
    }

    fun remove(item: Attachment) {
        item.job?.cancel()
        item.media?.let { reviews.media.delete(it.ref) }
        attachments -= item
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(ReviewRules.MAX_FILES)
    ) { uris ->
        val free = ReviewRules.MAX_FILES - attachments.size
        if (uris.size > free) error = "Tối đa ${ReviewRules.MAX_FILES} ảnh hoặc video."
        uris.take(free).forEach { uri -> Attachment(uri).also { attachments += it; upload(it) } }
    }

    val isUploading = attachments.any { it.media == null && it.error == null }
    val hasFailed = attachments.any { it.error != null }
    val needsEvidence = ReviewRules.needsEvidence(rating)

    MedCareFormDialog(
        title = "Đánh giá bác sĩ",
        subtitle = "${booking.doctorName}, khám ngày ${booking.dateLabel}",
        confirmText = "Gửi đánh giá",
        confirmEnabled = rating > 0 && !isUploading,
        isBusy = isSending,
        error = error,
        onDismiss = {
            attachments.toList().forEach(::remove)
            onDismiss()
        },
        onConfirm = {
            val media = attachments.mapNotNull { it.media }
            error = if (hasFailed) "Có tệp chưa tải lên được. Bấm Thử lại hoặc xóa tệp đó."
            else ReviewRules.submitError(rating, reasons, comment.trim(), media.size)
            if (error == null) {
                isSending = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        reviews.submit(accountId, booking.appointmentId, rating, reasons.toList(), comment, isComplaint, media)
                    }
                    isSending = false
                    when (result) {
                        is ReviewResult.Success -> onSubmitted(result.message)
                        is ReviewResult.Error -> error = result.message
                    }
                }
            }
        }
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            (1..5).forEach { star ->
                IconButton(onClick = { rating = star; error = null; if (!ReviewRules.needsEvidence(star)) reasons.clear() }) {
                    Icon(
                        if (star <= rating) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "$star sao", tint = MaterialTheme.medCareColors.warning, modifier = Modifier.size(36.dp)
                    )
                }
            }
        }
        Text(
            when (rating) {
                0 -> "Chọn số sao theo trải nghiệm của bạn"
                1 -> "Rất không hài lòng"
                2 -> "Không hài lòng"
                3 -> "Bình thường"
                4 -> "Hài lòng"
                else -> "Rất hài lòng"
            },
            style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        if (needsEvidence) {
            Text("Điều gì chưa tốt? (bắt buộc)", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ReviewRules.LOW_RATING_REASONS.forEach { reason ->
                    MedCareFilterChip(
                        title = reason, selected = reason in reasons,
                        onClick = { if (!reasons.remove(reason)) reasons += reason }
                    )
                }
            }
        }
        MedCareFormField(
            "Nhận xét", comment, { comment = it }, minLines = 3, maxLength = ReviewRules.MAX_COMMENT,
            placeholder = "Kể ngắn gọn trải nghiệm của bạn"
        )
        Text(
            if (needsEvidence) "Ảnh hoặc video làm bằng chứng (bắt buộc ít nhất 1)" else "Ảnh hoặc video (không bắt buộc)",
            style = MaterialTheme.typography.labelLarge
        )
        attachments.forEach { item -> AttachmentRow(item, reviews, onRetry = { upload(item) }, onRemove = { remove(item) }) }
        if (attachments.size < ReviewRules.MAX_FILES) {
            MedCareTonalButton(
                text = "Chọn ảnh hoặc video", icon = Icons.Default.AddPhotoAlternate, enabled = !isSending,
                onClick = {
                    error = null
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(
            "Ảnh tối đa 5 MB. Video tối đa 20 MB và 30 giây.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            Modifier.fillMaxWidth().toggleable(isComplaint, role = Role.Checkbox) { isComplaint = it },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = isComplaint, onCheckedChange = null)
            Text("  Đây là khiếu nại cần bệnh viện xem xét", style = MaterialTheme.typography.bodyMedium)
        }
        if (needsEvidence || isComplaint) {
            Text(
                "Quản trị viên sẽ xem trước khi đánh giá này được công khai và tính vào điểm.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AttachmentRow(item: Attachment, reviews: ReviewRepository, onRetry: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val media = item.media
        if (media != null) MediaThumbnail(media, reviews.media, Modifier.size(56.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val failure = item.error
            when {
                failure != null -> {
                    Text(failure, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry) { Text("Thử lại") }
                }
                media != null -> Text(if (media.isVideo) "Video đã sẵn sàng" else "Ảnh đã sẵn sàng", style = MaterialTheme.typography.bodyMedium)
                else -> {
                    Text("Đang tải lên ${(item.progress * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        IconButton(onClick = onRemove) { Icon(Icons.Default.Close, contentDescription = "Xóa tệp này") }
    }
}
