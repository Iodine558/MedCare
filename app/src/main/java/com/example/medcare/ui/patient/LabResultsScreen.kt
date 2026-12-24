package com.example.medcare.ui.patient

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.LabFlag
import com.example.medcare.data.LabOrderWithResult
import com.example.medcare.data.LabReference
import com.example.medcare.ui.components.AutoRefreshEffect
import androidx.compose.ui.platform.LocalContext
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.MediaVault
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareSecondaryButton
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LabResultsScreen(
    accountId: Long,
    repository: MedCareRepository?,
    onProfileClick: () -> Unit = {},
    onNotificationClick: () -> Unit = {},
    hasUnreadNotifications: Boolean = false
) {
    var selectedFilter by remember(accountId) { mutableStateOf(LabResultsFilter.ALL) }
    var uiState by remember(accountId) { mutableStateOf<UiState<List<LabOrderWithResult>>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var selectedItem by remember(accountId) { mutableStateOf<LabOrderWithResult?>(null) }

    LaunchedEffect(accountId, repository, reloadKey) {
        val loaded = withContext(Dispatchers.IO) {
            if (repository == null || accountId < 0L) {
                UiState.Error(
                    title = "Không thể tải kết quả CLS",
                    message = "Không có tài khoản hoặc dịch vụ dữ liệu hợp lệ."
                )
            } else {
                loadLabResults(
                    findPatientId = { repository.getPatientByAccountId(accountId)?.id },
                    loadOrders = { repository.getLabOrdersWithResultsForPatient(it, accountId) },
                    onError = { Log.w("LabResultsScreen", "Unable to load lab results: ${it.javaClass.simpleName}") }
                )
            }
        }
        // Lỗi khi tự làm mới không xóa danh sách đang xem.
        if (loaded !is UiState.Error || uiState !is UiState.Success) uiState = loaded
    }

    AutoRefreshEffect(key = accountId, enabled = repository != null) { reloadKey++ }

    val scrollState = rememberScrollState()
    val detail = selectedItem?.let { selected ->
        (uiState as? UiState.Success)?.data?.firstOrNull { it.orderCode == selected.orderCode } ?: selected
    }
    BackHandler(enabled = detail != null) { selectedItem = null }
    if (detail != null) {
        val context = LocalContext.current
        val vault = remember(repository) { MediaVault(context) { repository?.remoteClient } }
        LabResultDetailScreen(item = detail, vault = vault, onBack = { selectedItem = null })
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(bottom = 84.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "KẾT QUẢ CẬN LÂM SÀNG",
            onNotificationClick = onNotificationClick,
            showNotificationDot = hasUnreadNotifications,
            onProfileClick = onProfileClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải kết quả xét nghiệm và chẩn đoán hình ảnh...",
                onRetry = { reloadKey++ }
            ) { allItems ->
                val labCount = allItems.count { it.orderType == "XET_NGHIEM" }
                val imagingCount = allItems.count { it.orderType == "CHAN_DOAN_HINH_ANH" }

                MedCareAlertBanner(
                    icon = Icons.Default.NotificationsActive,
                    title = "THÔNG BÁO KẾT QUẢ",
                    message = "Có ${allItems.count { it.result != null }} phiếu kết quả được trả cho hồ sơ của bạn.",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    accentColor = MaterialTheme.colorScheme.primary
                )

                MedCareSecondaryButton(
                    text = "Tải lại kết quả",
                    icon = Icons.Default.Refresh,
                    onClick = {
                        selectedItem = null
                        reloadKey++
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MedCareFilterChip(
                        title = "Tất cả",
                        count = allItems.size,
                        selected = selectedFilter == LabResultsFilter.ALL,
                        onClick = { selectedFilter = LabResultsFilter.ALL }
                    )
                    MedCareFilterChip(
                        title = "Xét nghiệm",
                        count = labCount,
                        selected = selectedFilter == LabResultsFilter.LAB,
                        onClick = { selectedFilter = LabResultsFilter.LAB }
                    )
                    MedCareFilterChip(
                        title = "Chẩn đoán hình ảnh",
                        count = imagingCount,
                        selected = selectedFilter == LabResultsFilter.IMAGING,
                        onClick = { selectedFilter = LabResultsFilter.IMAGING }
                    )
                }

                val filteredItems = filterLabOrders(allItems, selectedFilter)

                if (filteredItems.isEmpty()) {
                    MedCareEmptyState(
                        title = "Không có phiếu phù hợp",
                        message = "Không có kết quả nào trong danh mục đã chọn.",
                        icon = Icons.Default.Science,
                        actionLabel = "Xem tất cả",
                        onAction = { selectedFilter = LabResultsFilter.ALL }
                    )
                } else {
                    filteredItems.forEach { item ->
                        LabOrderCard(
                            item = item,
                            onViewDetail = { selectedItem = item }
                        )
                    }
                }
            }
        }
    }

}

@Composable
internal fun LabFlagText(item: LabOrderWithResult) {
    val flag = LabReference.evaluate(item.result?.value, item.result?.referenceRange) ?: return
    Text(
        text = if (flag == LabFlag.NORMAL) "Trong khoảng tham chiếu" else "${flag.label} hơn khoảng tham chiếu",
        style = MaterialTheme.typography.labelLarge,
        color = if (flag == LabFlag.NORMAL) MaterialTheme.medCareColors.success else MaterialTheme.colorScheme.error
    )
}

@Composable
private fun LabOrderCard(
    item: LabOrderWithResult,
    onViewDetail: () -> Unit
) {
    val isReady = item.result != null && item.orderStatus != "DA_HUY"
    val statusText = labOrderStatus(item)
    val icon = if (item.orderType == "CHAN_DOAN_HINH_ANH") Icons.Default.Image else Icons.Default.Assignment

    MedCareCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.description,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Mã ${item.orderCode}, ${item.result?.time?.let(ClinicSchedule::formatDateTime) ?: "chưa trả kết quả"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                MedCareStatusBadge(
                    text = statusText,
                    containerColor = if (isReady) {
                        MaterialTheme.medCareColors.successContainer
                    } else {
                        MaterialTheme.medCareColors.warningContainer
                    },
                    contentColor = if (isReady) {
                        MaterialTheme.medCareColors.onSuccessContainer
                    } else {
                        MaterialTheme.medCareColors.onWarningContainer
                    }
                )
            }

            Surface(
                color = MaterialTheme.medCareColors.surfaceSubtle,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Bác sĩ phụ trách: ${item.doctorName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.result != null) {
                        Text(
                            text = "Kết quả: ${item.result.value?.takeIf { it.isNotBlank() } ?: "Chưa được cung cấp"}" +
                                (item.result.unit?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        LabFlagText(item)
                    }
                }
            }

            MedCareTonalButton(
                text = if (item.result == null) "Xem chỉ định" else "Xem kết quả",
                icon = Icons.Default.Description,
                onClick = onViewDetail,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
