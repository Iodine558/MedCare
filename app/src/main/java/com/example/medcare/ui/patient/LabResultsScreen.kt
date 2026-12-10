package com.example.medcare.ui.patient

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.LabOrderWithResult
import com.example.medcare.data.LabResult
import com.example.medcare.data.MedCareRepository
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LabResultsScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {}
) {
    var selectedFilter by remember(accountId) { mutableIntStateOf(0) } // 0: Tất cả, 1: Xét nghiệm, 2: Chẩn đoán hình ảnh
    var uiState by remember(accountId) { mutableStateOf<UiState<List<LabOrderWithResult>>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var selectedItem by remember(accountId) { mutableStateOf<LabOrderWithResult?>(null) }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(previewLabOrders())
            return@LaunchedEffect
        }
        uiState = UiState.Loading
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val patient = repository.getPatientByAccountId(accountId)
                if (patient == null) {
                    UiState.Empty(
                        title = "Chưa có hồ sơ bệnh nhân",
                        message = "Không tìm thấy hồ sơ bệnh nhân gắn với tài khoản này."
                    )
                } else {
                    val items = repository.getLabOrdersWithResultsForPatient(patient.id, accountId)
                    if (items.isEmpty()) {
                        UiState.Empty(
                            title = "Chưa có kết quả cận lâm sàng",
                            message = "Các phiếu xét nghiệm và chẩn đoán hình ảnh sẽ hiển thị tại đây khi có chỉ định.",
                            actionLabel = "Tải lại"
                        )
                    } else {
                        UiState.Success(items)
                    }
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải kết quả CLS",
                    message = "Vui lòng kiểm tra lại hoặc thử tải lại."
                )
            }
        }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(bottom = 84.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "KẾT QUẢ CẬN LÂM SÀNG",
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
                    message = "Có ${allItems.count { it.result != null }} kết quả cận lâm sàng đã sẵn sàng cho hồ sơ của bạn.",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    accentColor = MaterialTheme.colorScheme.primary
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MedCareFilterChip(
                        title = "Tất cả",
                        count = allItems.size,
                        selected = selectedFilter == 0,
                        onClick = { selectedFilter = 0 }
                    )
                    MedCareFilterChip(
                        title = "Xét nghiệm",
                        count = labCount,
                        selected = selectedFilter == 1,
                        onClick = { selectedFilter = 1 }
                    )
                    MedCareFilterChip(
                        title = "Chẩn đoán hình ảnh",
                        count = imagingCount,
                        selected = selectedFilter == 2,
                        onClick = { selectedFilter = 2 }
                    )
                }

                val filteredItems = when (selectedFilter) {
                    1 -> allItems.filter { it.orderType == "XET_NGHIEM" }
                    2 -> allItems.filter { it.orderType == "CHAN_DOAN_HINH_ANH" }
                    else -> allItems
                }

                if (filteredItems.isEmpty()) {
                    MedCareEmptyState(
                        title = "Không có phiếu phù hợp",
                        message = "Không có kết quả nào trong danh mục đã chọn.",
                        icon = Icons.Default.Science,
                        actionLabel = "Xem tất cả",
                        onAction = { selectedFilter = 0 }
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

    selectedItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedItem = null },
            title = { Text(item.description, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Mã chỉ định: ${item.orderCode}")
                    Text("Bác sĩ chỉ định: ${item.doctorName}")
                    val res = item.result
                    if (res != null) {
                        Text(
                            text = "Kết quả: ${res.value ?: "Đang cập nhật"} ${res.unit ?: ""}".trim(),
                            fontWeight = FontWeight.Bold
                        )
                        if (!res.referenceRange.isNullOrBlank()) {
                            Text("Khoảng tham chiếu: ${res.referenceRange}")
                        }
                        if (!res.time.isNullOrBlank()) {
                            Text("Thời gian trả kết quả: ${res.time.replace("T", " ")}")
                        }
                    } else {
                        Text("Trạng thái: Đang chờ phòng cận lâm sàng trả kết quả.")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { selectedItem = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Đóng")
                }
            }
        )
    }
}

@Composable
private fun LabOrderCard(
    item: LabOrderWithResult,
    onViewDetail: () -> Unit
) {
    val isReady = item.result != null
    val statusText = if (isReady) "Đã có kết quả" else "Đang xử lý"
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
                            text = "Mã: ${item.orderCode} • ${item.result?.time?.take(10) ?: "Chưa trả KQ"}",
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
                            text = "Giá trị: ${item.result.value ?: "-"} ${item.result.unit ?: ""}".trim(),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            MedCareTonalButton(
                text = "Xem phiếu kết quả",
                icon = Icons.Default.Description,
                onClick = onViewDetail,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun previewLabOrders() = listOf(
    LabOrderWithResult(
        orderId = 1L,
        orderCode = "ORD-DEMO-001",
        orderType = "XET_NGHIEM",
        description = "Xét nghiệm máu tổng quát",
        orderStatus = "DA_CO_KET_QUA",
        doctorName = "BS. Lê Thu Hà",
        result = LabResult(
            id = 1L,
            code = "RES-DEMO-001",
            orderId = 1L,
            patientId = 1L,
            value = "7.2",
            unit = "g/dL",
            referenceRange = "12-16",
            status = "BINH_THUONG",
            time = "2026-12-08T10:00:00"
        )
    )
)

@Preview(showBackground = true)
@Composable
fun LabResultsScreenPreview() {
    MedCareTheme {
        LabResultsScreen()
    }
}
