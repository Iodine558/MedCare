package com.example.medcare.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.medcare.data.DoctorReview
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.ReviewRepository
import com.example.medcare.data.ReviewResult
import com.example.medcare.data.ReviewStatus
import com.example.medcare.ui.components.ActionNotice
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareFormDialog
import com.example.medcare.ui.components.MedCareFormField
import com.example.medcare.ui.components.MedCareNotice
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareQuickPicks
import com.example.medcare.ui.components.MedCareSecondaryButton
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.components.ReviewCard
import com.example.medcare.ui.state.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Duyệt đánh giá 1-2 sao và khiếu nại trước khi công khai. */
@Composable
fun AdminReviewsScreen(
    accountId: Long, repository: MedCareRepository?, onNotificationClick: () -> Unit = {}, onProfileClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val reviews = remember(repository) { repository?.let { ReviewRepository(context, it) } }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(ReviewStatus.PENDING) }
    var state by remember { mutableStateOf<UiState<List<DoctorReview>>>(UiState.Loading) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<ActionNotice?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var rejecting by remember { mutableStateOf<DoctorReview?>(null) }
    var rejectReason by remember { mutableStateOf("") }
    var dialogError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(accountId, status, reloadKey) {
        state = withContext(Dispatchers.IO) {
            runCatching { UiState.Success(reviews?.getForAdmin(accountId, status).orEmpty()) }
                .getOrElse { UiState.Error("Không tải được đánh giá", "Kiểm tra kết nối rồi thử lại.") }
        }
    }

    fun moderate(review: DoctorReview, approve: Boolean, reason: String = "") {
        val store = reviews ?: return
        if (isBusy) return
        isBusy = true
        dialogError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { store.moderate(accountId, review.id, approve, reason) }
            isBusy = false
            when (result) {
                is ReviewResult.Success -> {
                    rejecting = null
                    notice = ActionNotice(result.message)
                    reloadKey++
                }
                is ReviewResult.Error -> if (rejecting != null) dialogError = result.message else notice = ActionNotice(result.message, true)
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "DUYỆT ĐÁNH GIÁ", showNotificationDot = false,
            onNotificationClick = onNotificationClick, onProfileClick = onProfileClick
        )
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "Đánh giá 1-2 sao và khiếu nại chỉ công khai, tính điểm sau khi được duyệt.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReviewStatus.entries.forEach { MedCareFilterChip(it.label, status == it, { state = UiState.Loading; status = it }) }
            }
            MedCareNotice(notice, onDismiss = { notice = null })
            MedCareStateContent(state, onRetry = { reloadKey++ }, loadingMessage = "Đang tải đánh giá...") { list ->
                if (list.isEmpty()) {
                    MedCareEmptyState(
                        if (status == ReviewStatus.PENDING) "Không có đánh giá chờ duyệt" else "Chưa có đánh giá nào",
                        "Đánh giá mới sẽ hiện ở đây.", icon = Icons.Default.RateReview
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    list.forEach { review ->
                        ReviewCard(review, "${review.patientName} đánh giá ${review.doctorName}", reviews?.media, showStatus = true) {
                            Text("Lịch ${review.appointmentCode}, đã khám xong", style = MaterialTheme.typography.bodySmall)
                            if (review.status == ReviewStatus.PENDING) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MedCareSecondaryButton("Từ chối", {
                                        rejectReason = ""
                                        dialogError = null
                                        rejecting = review
                                    }, Modifier.weight(1f), enabled = !isBusy)
                                    MedCarePrimaryButton("Duyệt", { moderate(review, true) }, Modifier.weight(1f), enabled = !isBusy)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    rejecting?.let { review ->
        MedCareFormDialog(
            title = "Từ chối đánh giá", subtitle = "${review.patientName}, ${review.rating} sao",
            confirmText = "Từ chối", isDestructive = true, confirmEnabled = rejectReason.isNotBlank(), isBusy = isBusy, error = dialogError,
            onDismiss = { rejecting = null }, onConfirm = { moderate(review, false, rejectReason) }
        ) {
            MedCareQuickPicks(
                listOf("Bằng chứng không liên quan", "Ngôn từ xúc phạm", "Lộ thông tin cá nhân người khác", "Không đủ căn cứ"),
                rejectReason, { rejectReason = it }
            )
            MedCareFormField("Lý do gửi cho bệnh nhân", rejectReason, { rejectReason = it }, minLines = 2, maxLength = 500)
        }
    }
}
