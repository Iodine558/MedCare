package com.example.medcare.ui.patient

import com.example.medcare.data.ApiException
import com.example.medcare.data.LabOrderWithResult
import com.example.medcare.ui.state.UiState
import kotlinx.coroutines.CancellationException

internal enum class LabResultsFilter {
    ALL, LAB, IMAGING
}

internal fun filterLabOrders(
    orders: List<LabOrderWithResult>,
    filter: LabResultsFilter
): List<LabOrderWithResult> = when (filter) {
    LabResultsFilter.ALL -> orders
    LabResultsFilter.LAB -> orders.filter { it.orderType == "XET_NGHIEM" }
    LabResultsFilter.IMAGING -> orders.filter { it.orderType == "CHAN_DOAN_HINH_ANH" }
}

internal fun labOrderStatus(order: LabOrderWithResult): String = when {
    order.orderStatus == "DA_HUY" -> "Đã hủy"
    order.result != null -> "Đã có kết quả"
    order.orderStatus == "CHO_KET_QUA" -> "Đang chờ kết quả"
    else -> "Chưa có kết quả"
}

internal fun labResultStatus(status: String): String? = when (status.trim()) {
    "BINH_THUONG" -> "Bình thường"
    "BAT_THUONG" -> "Bất thường"
    "DA_KET_THUC" -> "Đã kết thúc"
    "" -> null
    else -> status
}

internal fun loadLabResults(
    findPatientId: () -> Long?,
    loadOrders: (Long) -> List<LabOrderWithResult>,
    onError: (Exception) -> Unit
): UiState<List<LabOrderWithResult>> = try {
    val patientId = findPatientId()
    if (patientId == null) {
        UiState.Empty(
            title = "Chưa có hồ sơ bệnh nhân",
            message = "Không tìm thấy hồ sơ bệnh nhân gắn với tài khoản này.",
            actionLabel = "Tải lại"
        )
    } else {
        val orders = loadOrders(patientId)
        if (orders.isEmpty()) {
            UiState.Empty(
                title = "Chưa có kết quả cận lâm sàng",
                message = "Các phiếu xét nghiệm và chẩn đoán hình ảnh sẽ hiển thị tại đây khi có chỉ định.",
                actionLabel = "Tải lại"
            )
        } else {
            UiState.Success(orders)
        }
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    onError(e)
    val offline = e is ApiException.OfflineException
    UiState.Error(
        title = if (offline) "Không có kết nối" else "Không thể tải kết quả CLS",
        message = if (offline) "Kiểm tra kết nối mạng và thử lại." else "Vui lòng thử tải lại sau.",
        isOffline = offline
    )
}
