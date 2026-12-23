package com.example.medcare.data

/** CSV mở được bằng Excel; có BOM để giữ dấu tiếng Việt. */
object AuditLogCsv {
    fun build(logs: List<AuditLogEntry>): String = buildString {
        append('\uFEFF')
        appendRow("Mã", "Thời gian", "Người thực hiện", "Hành động", "Đối tượng", "Mã đối tượng", "Chi tiết")
        logs.forEach {
            appendRow(
                it.id.toString(), it.createdAt.replace("T", " "), it.actorName ?: "Hệ thống", label(it.action),
                it.entityType, it.entityId.orEmpty(), it.details.orEmpty()
            )
        }
    }

    private fun StringBuilder.appendRow(vararg cells: String) {
        append(cells.joinToString(",") { cell ->
            // Chặn Excel chạy ô bắt đầu bằng ký tự công thức.
            val safe = if (cell.firstOrNull() in listOf('=', '+', '-', '@')) "'$cell" else cell
            "\"" + safe.replace("\"", "\"\"") + "\""
        })
        append("\r\n")
    }

    fun label(action: String): String = when (action) {
        "LOCK_ACCOUNT" -> "Khóa tài khoản"
        "UNLOCK_ACCOUNT" -> "Mở khóa tài khoản"
        "CREATE_ACCOUNT" -> "Cấp tài khoản"
        "CREATE_PRESCRIPTION" -> "Kê đơn thuốc"
        "UPDATE_PRESCRIPTION" -> "Sửa đơn thuốc"
        "DELETE_PRESCRIPTION" -> "Bỏ thuốc khỏi đơn"
        "CREATE_PATIENT" -> "Tạo hồ sơ"
        "UPDATE_PATIENT" -> "Sửa hồ sơ"
        "DELETE_PATIENT", "DELETE_PATIENT_CONFIRMED", "DELETE_PATIENT_RECORD" -> "Xóa hồ sơ"
        "MERGE_PATIENT", "MERGE_PATIENTS", "MERGE_PATIENT_RECORDS" -> "Gộp hồ sơ"
        "CREATE_APPOINTMENT", "BOOK_APPOINTMENT" -> "Đặt lịch khám"
        "UPDATE_APPOINTMENT", "UPDATE_APPOINTMENT_STATUS" -> "Đổi trạng thái lịch"
        "CHECK_IN" -> "Check-in"
        "RESET_SEED" -> "Tạo dữ liệu mẫu"
        "SCHEDULE_FOLLOW_UP" -> "Hẹn tái khám"
        "ADD_ENCOUNTER", "SAVE_ENCOUNTER_DRAFT" -> "Lưu phiếu khám"
        "COMPLETE_ENCOUNTER" -> "Hoàn tất khám"
        "CREATE_LAB_ORDER" -> "Chỉ định cận lâm sàng"
        "SAVE_LAB_RESULT" -> "Trả kết quả"
        "CANCEL_LAB_ORDER" -> "Hủy chỉ định"
        "SAVE_ALLERGY" -> "Cập nhật dị ứng"
        "REVOKE_SESSION" -> "Thu hồi phiên"
        "CANCEL_APPOINTMENT" -> "Hủy lịch khám"
        "RUN_BACKUP" -> "Sao lưu dữ liệu"
        "TEST_RESTORE" -> "Kiểm tra bản sao lưu"
        else -> action
    }
}
