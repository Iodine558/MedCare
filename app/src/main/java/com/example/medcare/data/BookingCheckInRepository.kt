package com.example.medcare.data

import android.content.ContentValues
import android.content.Context
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class BookingSlot(
    val slotId: String,
    val sessionLabel: String, // "Buổi sáng" / "Buổi chiều"
    val timeRange: String,
    val remainingCapacity: Int,
    val maxCapacity: Int
) {
    val isAvailable: Boolean get() = remainingCapacity > 0
    val statusText: String
        get() = if (remainingCapacity > 0) "Còn $remainingCapacity chỗ" else "Đã đầy"
}

data class DoctorBookingOption(
    val doctorId: Long,
    val fullName: String,
    val specialty: String,
    val experienceText: String,
    val ratingText: String,
    val badge: String,
    val supportsBhyt: Boolean,
    val baseFeeMinor: Int
)

data class BhytEstimate(
    val baseFeeMinor: Int,
    val discountMinor: Int,
    val finalFeeMinor: Int,
    val coveragePercent: Int,
    val isVerified: Boolean,
    val notice: String
)

data class PatientBookingItem(
    val appointmentId: Long,
    val appointmentCode: String,
    val doctorName: String,
    val specialty: String,
    val dateLabel: String,
    val timeRange: String,
    val reason: String,
    val status: String, // "DA_DAT", "DA_XAC_NHAN", "DA_CHECK_IN", "DANG_KHAM", "HOAN_THANH", "DA_HUY"
    val queueNumber: Int?,
    val aheadCount: Int,
    val roomName: String,
    val qrPayload: String
)

data class QueueEntry(
    val appointmentId: Long,
    val patientId: Long,
    val appointmentCode: String,
    val queueNumber: Int,
    val patientName: String,
    val medicalRecordCode: String,
    val specialty: String,
    val roomName: String,
    val timeRange: String,
    val status: String, // "CHO_CHECK_IN", "DANG_CHO_KHAM", "DANG_KHAM", "HOAN_THANH"
    val checkedInAt: String?
)

sealed class BookingActionResult<out T> {
    data class Success<T>(val data: T, val message: String) : BookingActionResult<T>()
    data class Error(val message: String, val isNetworkError: Boolean = false) : BookingActionResult<Nothing>()
}

class BookingCheckInRepository(
    private val context: Context,
    private val database: MedCareDatabase = MedCareDatabase.getInstance(context.applicationContext),
    private val appointmentRepository: MedCareRepository? = null
) {
    private val baseUrl: String by lazy {
        runCatching {
            val clazz = Class.forName("com.example.medcare.BuildConfig")
            val field = clazz.getField("MEDCARE_API_BASE_URL")
            (field.get(null) as? String)?.trim()?.trimEnd('/').orEmpty()
        }.getOrDefault("")
    }

    fun canViewPatientRecord(requestingAccountId: Long, targetPatientId: Long): Boolean {
        if (appointmentRepository?.isRemoteApiEnabled == true) {
            return appointmentRepository.getPatientForRequest(requestingAccountId, targetPatientId) != null
        }
        val db = database.readableDatabase
        db.rawQuery(
            """
            SELECT r.code
            FROM accounts a
            JOIN roles r ON r.id = a.role_id
            WHERE a.id = ? AND a.active = 1
            """.trimIndent(),
            arrayOf(requestingAccountId.toString())
        ).use { c ->
            if (!c.moveToFirst()) return false
            return when (c.getString(0)) {
                "DOCTOR", "ADMIN" -> true
                "PATIENT" -> {
                    db.rawQuery(
                        "SELECT id FROM patients WHERE account_id = ?",
                        arrayOf(requestingAccountId.toString())
                    ).use { pc -> pc.moveToFirst() && pc.getLong(0) == targetPatientId }
                }
                else -> false
            }
        }
    }

    fun getDoctorsForSpecialty(specialty: String): List<DoctorBookingOption> {
        if (appointmentRepository?.isRemoteApiEnabled == true) {
            return appointmentRepository.getDoctorsList().map { doctor ->
                DoctorBookingOption(
                    doctorId = doctor.id,
                    fullName = doctor.fullName,
                    specialty = doctor.specialty ?: specialty,
                    experienceText = "",
                    ratingText = "",
                    badge = "",
                    supportsBhyt = true,
                    baseFeeMinor = 150_000
                )
            }
        }
        val db = database.readableDatabase
        val dbDoctors = mutableListOf<DoctorBookingOption>()
        db.rawQuery(
            "SELECT id, full_name, specialty FROM doctors ORDER BY id ASC",
            null
        ).use { c ->
            var idx = 0
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val name = c.getString(1)
                val spec = c.getString(2) ?: specialty
                dbDoctors.add(
                    DoctorBookingOption(
                        doctorId = id,
                        fullName = name,
                        specialty = "$spec • ${15 - idx * 3} năm kinh nghiệm",
                        experienceText = "${15 - idx * 3} năm kinh nghiệm",
                        ratingText = if (idx == 0) "4.9 (348)" else "4.8 (210)",
                        badge = if (idx == 0) "Ưu tiên chọn" else "Khám đa khoa",
                        supportsBhyt = true,
                        baseFeeMinor = 150_000
                    )
                )
                idx++
            }
        }
        if (dbDoctors.isNotEmpty()) return dbDoctors
        return listOf(
            DoctorBookingOption(
                doctorId = 1L,
                fullName = "BS. CKI Nguyễn Văn Quang",
                specialty = "Khoa $specialty • 15 năm kinh nghiệm",
                experienceText = "15 năm kinh nghiệm",
                ratingText = "4.9 (348)",
                badge = "Ưu tiên chọn",
                supportsBhyt = true,
                baseFeeMinor = 150_000
            ),
            DoctorBookingOption(
                doctorId = 2L,
                fullName = "BS. Trần Minh Châu",
                specialty = "Khoa $specialty • 12 năm kinh nghiệm",
                experienceText = "12 năm kinh nghiệm",
                ratingText = "4.8 (210)",
                badge = "Khám đa khoa",
                supportsBhyt = true,
                baseFeeMinor = 150_000
            )
        )
    }

    /**
     * KAN-19: Lấy danh sách khung giờ trống theo bác sĩ & ngày.
     */
    suspend fun fetchAvailableSlots(
        doctorId: Long,
        dateIso: String,
        simulateNetworkError: Boolean = false
    ): BookingActionResult<List<BookingSlot>> {
        delay(220)
        if (simulateNetworkError) {
            return BookingActionResult.Error(
                message = "Không thể kết nối máy chủ lấy khung giờ trống (KAN-19). Vui lòng thử lại.",
                isNetworkError = true
            )
        }

        if (appointmentRepository?.isRemoteApiEnabled == true) {
            return try {
                BookingActionResult.Success(
                    appointmentRepository.getAvailableBookingSlots(doctorId, dateIso),
                    "Đã cập nhật khung giờ trống"
                )
            } catch (exception: ApiException) {
                BookingActionResult.Error(
                    exception.message ?: "Không thể tải khung giờ trống.",
                    exception is ApiException.OfflineException
                )
            }
        }

        val remoteSlots = tryFetchSlotsFromApi(doctorId, dateIso)
        if (remoteSlots != null) {
            return BookingActionResult.Success(remoteSlots, "Đã tải khung giờ trống từ máy chủ KAN-19")
        }

        val bookedCounts = mutableMapOf<String, Int>()
        database.readableDatabase.rawQuery(
            """
            SELECT appointment_time, COUNT(*)
            FROM appointments
            WHERE doctor_id = ?
              AND appointment_time LIKE ?
              AND status != 'DA_HUY'
            GROUP BY appointment_time
            """.trimIndent(),
            arrayOf(doctorId.toString(), "$dateIso%")
        ).use { c ->
            while (c.moveToNext()) {
                bookedCounts[c.getString(0)] = c.getInt(1)
            }
        }

        val templates = listOf(
            Triple("S1", "Buổi sáng", "08:00 - 08:30") to 2,
            Triple("S2", "Buổi sáng", "09:00 - 09:30") to 0, // Khung giờ đã đầy để kiểm thử
            Triple("S3", "Buổi sáng", "10:00 - 10:30") to 4,
            Triple("C1", "Buổi chiều", "14:00 - 14:30") to 5,
            Triple("C2", "Buổi chiều", "15:30 - 16:00") to 3
        )

        val slots = templates.map { (meta, maxCap) ->
            val key = "$dateIso ${meta.third}"
            val used = bookedCounts[key] ?: 0
            val remaining = (maxCap - used).coerceAtLeast(0)
            BookingSlot(
                slotId = "${doctorId}_${dateIso}_${meta.first}",
                sessionLabel = meta.second,
                timeRange = meta.third,
                remainingCapacity = remaining,
                maxCapacity = maxCap
            )
        }
        return BookingActionResult.Success(slots, "Đã cập nhật khung giờ trống")
    }

    /**
     * KAN-8: Tạm tính chi phí BHYT; luôn nêu rõ trạng thái chưa xác minh khi chưa đối soát cổng BHXH.
     */
    suspend fun fetchBhytEstimate(
        patientId: Long,
        examTypeIndex: Int, // 0: Theo Bác sĩ, 1: Chuyên khoa, 2: BHYT / Tái khám
        baseFeeMinor: Int,
        bhytVerified: Boolean = false
    ): BhytEstimate {
        delay(120)
        val remote = tryFetchBhytFromApi(patientId, examTypeIndex, baseFeeMinor)
        if (remote != null) return remote

        val appliesBhyt = examTypeIndex == 2
        val coverage = if (appliesBhyt) 80 else 0
        val discount = if (appliesBhyt) (baseFeeMinor * coverage) / 100 else 0
        val finalFee = (baseFeeMinor - discount).coerceAtLeast(0)

        val notice = when {
            !appliesBhyt -> "Hình thức khám dịch vụ theo yêu cầu (không áp dụng giảm trừ BHYT)."
            bhytVerified -> "Đã xác minh thẻ BHYT hợp lệ mức hưởng $coverage%."
            else -> "Tạm tính theo mức hưởng $coverage% (KAN-8) — Quyền lợi chính thức chỉ được xác nhận sau khi xuất trình và đối soát thẻ BHYT tại quầy."
        }

        return BhytEstimate(
            baseFeeMinor = baseFeeMinor,
            discountMinor = discount,
            finalFeeMinor = finalFee,
            coveragePercent = coverage,
            isVerified = bhytVerified,
            notice = notice
        )
    }

    /**
     * KAN-19: Xác nhận đặt lịch khám, chống đặt trùng khung giờ hoặc gửi lặp yêu cầu.
     */
    suspend fun bookAppointment(
        patientId: Long,
        requestingAccountId: Long?,
        doctorId: Long,
        specialty: String,
        dateIso: String,
        slot: BookingSlot,
        symptoms: String,
        simulateNetworkError: Boolean = false,
        selectedDoctorName: String? = null
    ): BookingActionResult<PatientBookingItem> {
        if (requestingAccountId != null && !canViewPatientRecord(requestingAccountId, patientId)) {
            return BookingActionResult.Error("Không có quyền đặt lịch trên hồ sơ bệnh nhân này.")
        }
        if (simulateNetworkError) {
            return BookingActionResult.Error(
                message = "Mất kết nối mạng khi xác nhận đặt lịch (KAN-19). Vui lòng thử lại.",
                isNetworkError = true
            )
        }
        if (!slot.isAvailable) {
            return BookingActionResult.Error("Khung giờ ${slot.timeRange} đã hết chỗ. Vui lòng chọn khung giờ khác.")
        }

        val fullTime = "$dateIso ${slot.timeRange}"
        val reasonText = buildString {
            append("[$specialty] ")
            append(symptoms.trim().ifEmpty { "Khám theo lịch hẹn trực tuyến" })
        }

        val bookingAccountId = requestingAccountId
            ?: return BookingActionResult.Error("Không xác định được tài khoản đặt lịch.")

        val db = database.writableDatabase

        // Kiểm tra chống đặt trùng khung giờ / lượt khám cho cùng bệnh nhân
        if (appointmentRepository?.isRemoteApiEnabled != true) db.rawQuery(
            """
            SELECT appointment_code
            FROM appointments
            WHERE patient_id = ?
              AND appointment_time = ?
              AND status != 'DA_HUY'
            """.trimIndent(),
            arrayOf(patientId.toString(), fullTime)
        ).use { c ->
            if (c.moveToFirst()) {
                val existingCode = c.getString(0)
                return BookingActionResult.Error(
                    "Bạn đã có lịch khám ($existingCode) trong khung giờ $fullTime. Hệ thống không cho phép đặt trùng."
                )
            }
        }

        appointmentRepository?.let { repository ->
            val appointment = try {
                repository.createAppointment(
                    requestingAccountId = bookingAccountId,
                    doctorId = doctorId,
                    appointmentTime = toApiAppointmentTime(dateIso, slot.timeRange),
                    reason = reasonText,
                    status = "DA_XAC_NHAN"
                )
            } catch (exception: ApiException) {
                return BookingActionResult.Error(
                    exception.message ?: "Không thể kết nối để lưu lịch khám.",
                    isNetworkError = exception is ApiException.OfflineException
                )
            } ?: return BookingActionResult.Error("Không thể lưu lịch khám. Vui lòng thử lại.")

            val doctorName = selectedDoctorName ?: getDoctorsForSpecialty(specialty)
                .firstOrNull { it.doctorId == doctorId }?.fullName
                ?: "BS. CKI Nguyễn Văn Quang"
            return BookingActionResult.Success(
                data = PatientBookingItem(
                    appointmentId = appointment.id,
                    appointmentCode = appointment.code,
                    doctorName = doctorName,
                    specialty = specialty,
                    dateLabel = dateIso,
                    timeRange = slot.timeRange,
                    reason = reasonText,
                    status = appointment.status,
                    queueNumber = null,
                    aheadCount = 0,
                    roomName = "Phòng khám 204",
                    qrPayload = buildQrPayload(appointment.code, patientId)
                ),
                message = "Đặt lịch thành công (${appointment.code}). Đã tạo mã QR check-in."
            )
        }

        val code = "APT-${System.currentTimeMillis().toString().takeLast(6)}"
        val insertedId = db.insert(
            "appointments",
            null,
            ContentValues().apply {
                put("appointment_code", code)
                put("patient_id", patientId)
                put("doctor_id", doctorId)
                put("appointment_time", fullTime)
                put("status", "DA_XAC_NHAN")
                put("reason", reasonText)
                put("room_name", "Phòng khám 204")
            }
        )

        if (insertedId <= 0L) {
            return BookingActionResult.Error("Không thể lưu lịch khám. Vui lòng thử lại.")
        }

        val doctorName = getDoctorsForSpecialty(specialty)
            .firstOrNull { it.doctorId == doctorId }?.fullName ?: "BS. CKI Nguyễn Văn Quang"

        return BookingActionResult.Success(
            data = PatientBookingItem(
                appointmentId = insertedId,
                appointmentCode = code,
                doctorName = doctorName,
                specialty = specialty,
                dateLabel = dateIso,
                timeRange = slot.timeRange,
                reason = reasonText,
                status = "DA_XAC_NHAN",
                queueNumber = null,
                aheadCount = 0,
                roomName = "Phòng khám 204",
                qrPayload = buildQrPayload(code, patientId)
            ),
            message = "Đặt lịch thành công ($code). Đã tạo mã QR check-in."
        )
    }

    /**
     * Lấy danh sách lịch khám hiện tại của bệnh nhân để hiển thị & check-in.
     */
    fun getPatientBookings(
        patientId: Long,
        requestingAccountId: Long? = null,
        includeCancelled: Boolean = false
    ): List<PatientBookingItem> {
        if (requestingAccountId != null && !canViewPatientRecord(requestingAccountId, patientId)) {
            return emptyList()
        }
        if (appointmentRepository?.isRemoteApiEnabled == true && requestingAccountId != null) {
            return appointmentRepository.getAppointmentDetailsForPatient(patientId, requestingAccountId)
                .asSequence()
                .filter { includeCancelled || it.appointment.status != "DA_HUY" }
                .map { details ->
                    val appointment = details.appointment
                    val normalizedTime = appointment.time.replace('T', ' ')
                    val dateLabel = normalizedTime.substringBefore(' ')
                    val startTime = normalizedTime.substringAfter(' ', "08:00").take(5)
                    PatientBookingItem(
                        appointmentId = appointment.id,
                        appointmentCode = appointment.code,
                        doctorName = details.doctorName,
                        specialty = details.doctorSpecialty ?: "Nội Hô hấp",
                        dateLabel = dateLabel,
                        timeRange = startTime,
                        reason = appointment.reason ?: "Khám theo lịch hẹn",
                        status = appointment.status,
                        queueNumber = null,
                        aheadCount = 0,
                        roomName = "Phòng khám 204",
                        qrPayload = buildQrPayload(appointment.code, patientId)
                    )
                }
                .toList()
        }
        val list = mutableListOf<PatientBookingItem>()
        database.readableDatabase.rawQuery(
            """
            SELECT a.id, a.appointment_code, a.appointment_time, a.status, a.reason,
                   a.queue_number, COALESCE(a.room_name, 'Phòng khám 204') AS room_name,
                   COALESCE(d.full_name, 'BS. CKI Nguyễn Văn Quang') AS doctor_name,
                   COALESCE(d.specialty, 'Nội Hô hấp') AS specialty
            FROM appointments a
            LEFT JOIN doctors d ON d.id = a.doctor_id
            WHERE a.patient_id = ?
              ${if (includeCancelled) "" else "AND a.status != 'DA_HUY'"}
            ORDER BY a.id DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val code = c.getString(1)
                val rawTime = c.getString(2)
                val status = c.getString(3)
                val reason = c.getString(4) ?: "Khám theo lịch hẹn"
                val qNum = if (c.isNull(5)) null else c.getInt(5)
                val room = c.getString(6)
                val docName = c.getString(7)
                val spec = c.getString(8)

                val parts = rawTime.split(" ", limit = 2)
                val dateLabel = parts.getOrElse(0) { rawTime }
                val timeRange = parts.getOrElse(1) { "08:00 - 08:30" }

                val aheadCount = if (qNum != null) countAheadInQueue(qNum, rawTime, room) else 0

                list.add(
                    PatientBookingItem(
                        appointmentId = id,
                        appointmentCode = code,
                        doctorName = docName,
                        specialty = spec,
                        dateLabel = dateLabel,
                        timeRange = timeRange,
                        reason = reason,
                        status = status,
                        queueNumber = qNum,
                        aheadCount = aheadCount,
                        roomName = room,
                        qrPayload = buildQrPayload(code, patientId)
                    )
                )
            }
        }
        return list
    }

    /**
     * KAN-17: Thực hiện QR check-in lấy số thứ tự hàng đợi; chống check-in lặp tạo lượt khám trùng.
     */
    suspend fun checkInWithQr(
        appointmentId: Long,
        patientId: Long,
        requestingAccountId: Long? = null
    ): BookingActionResult<PatientBookingItem> {
        if (requestingAccountId != null && !canViewPatientRecord(requestingAccountId, patientId)) {
            return BookingActionResult.Error("Không có quyền check-in hồ sơ này.")
        }
        delay(200)
        return checkInTransaction(
            appointmentId = appointmentId,
            patientId = patientId,
            validateQrToken = null
        )
    }

    /**
     * Check-in từ nội dung mã QR đã quét. Nội dung QR chỉ chứa token không kèm thông tin bệnh án.
     */
    suspend fun checkInWithQr(
        qrPayload: String,
        requestingAccountId: Long? = null
    ): BookingActionResult<PatientBookingItem> {
        val token = qrPayload.trim().removePrefix("MEDCARE-QR|T:")
            .takeIf { it != qrPayload.trim() }
            ?.takeIf { it.isNotBlank() }
            ?: return BookingActionResult.Error("Mã QR không hợp lệ.")

        val now = System.currentTimeMillis()
        val db = database.writableDatabase
        var appointmentId: Long? = null
        var patientId: Long? = null
        db.rawQuery(
            """
            SELECT id, patient_id
            FROM appointments
            WHERE checkin_qr_token = ?
              AND checkin_qr_expires_at IS NOT NULL
              AND CAST(checkin_qr_expires_at AS INTEGER) >= ?
            """.trimIndent(),
            arrayOf(token, now.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                appointmentId = c.getLong(0)
                patientId = c.getLong(1)
            }
        }
        val foundAppointmentId = appointmentId
            ?: return BookingActionResult.Error("Mã QR không hợp lệ hoặc đã hết hạn.")
        val foundPatientId = patientId
            ?: return BookingActionResult.Error("Mã QR không hợp lệ.")

        if (requestingAccountId != null &&
            !canViewPatientRecord(requestingAccountId, foundPatientId)
        ) {
            return BookingActionResult.Error("Không có quyền check-in hồ sơ này.")
        }

        return checkInTransaction(
            appointmentId = foundAppointmentId,
            patientId = foundPatientId,
            validateQrToken = token
        )
    }

    private fun checkInTransaction(
        appointmentId: Long,
        patientId: Long,
        validateQrToken: String?
    ): BookingActionResult<PatientBookingItem> {
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            val existing = getPatientBookings(patientId)
                .firstOrNull { it.appointmentId == appointmentId }
                ?: return BookingActionResult.Error("Không tìm thấy lịch khám hợp lệ để check-in.")

            if (validateQrToken != null) {
                db.rawQuery(
                    "SELECT checkin_qr_token FROM appointments WHERE id = ?",
                    arrayOf(appointmentId.toString())
                ).use { c ->
                    if (!c.moveToFirst() || c.getString(0) != validateQrToken) {
                        return BookingActionResult.Error("Mã QR không hợp lệ.")
                    }
                }
            }

            if (existing.status == "DA_HUY") {
                return BookingActionResult.Error("Lịch khám đã bị hủy, không thể check-in.")
            }
            if (existing.queueNumber != null &&
                existing.status in setOf("DA_CHECK_IN", "DANG_KHAM", "HOAN_THANH")
            ) {
                db.setTransactionSuccessful()
                return BookingActionResult.Success(
                    data = existing,
                    message = "Lịch khám ${existing.appointmentCode} đã check-in trước đó (STT #${existing.queueNumber})."
                )
            }
            if (existing.status !in setOf("DA_XAC_NHAN", "CHO_KHAM")) {
                return BookingActionResult.Error("Trạng thái lịch khám không cho phép check-in.")
            }

            val nextQueueNum = getNextQueueNumberForAppointment(appointmentId)
            val nowStr = SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.getDefault()).format(Date())
            val rows = db.update(
                "appointments",
                ContentValues().apply {
                    put("status", "DA_CHECK_IN")
                    put("queue_number", nextQueueNum)
                    put("checked_in_at", nowStr)
                },
                "id = ? AND patient_id = ? AND status IN ('DA_XAC_NHAN', 'CHO_KHAM')",
                arrayOf(appointmentId.toString(), patientId.toString())
            )
            if (rows != 1) {
                return BookingActionResult.Error("Lượt khám đã được check-in hoặc trạng thái đã thay đổi.")
            }

            db.setTransactionSuccessful()
            val updated = getPatientBookings(patientId).first { it.appointmentId == appointmentId }
            return BookingActionResult.Success(
                data = updated,
                message = "Check-in QR thành công! Số thứ tự của bạn là #$nextQueueNum tại ${updated.roomName}."
            )
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Xác nhận hoặc hủy lịch khám của bệnh nhân.
     */
    suspend fun updateAppointmentStatus(
        appointmentId: Long,
        patientId: Long,
        newStatus: String, // "DA_XAC_NHAN" hoặc "DA_HUY"
        requestingAccountId: Long? = null
    ): BookingActionResult<Unit> {
        if (requestingAccountId != null && !canViewPatientRecord(requestingAccountId, patientId)) {
            return BookingActionResult.Error("Không có quyền thao tác lịch khám này.")
        }
        delay(150)
        val rows = database.writableDatabase.update(
            "appointments",
            ContentValues().apply { put("status", newStatus) },
            "id = ? AND patient_id = ?",
            arrayOf(appointmentId.toString(), patientId.toString())
        )
        if (rows <= 0) {
            return BookingActionResult.Error("Không tìm thấy lịch khám cần cập nhật.")
        }
        val msg = if (newStatus == "DA_HUY") "Đã hủy lịch khám và giải phóng khung giờ." else "Đã xác nhận lịch khám."
        return BookingActionResult.Success(Unit, msg)
    }

    /**
     * KAN-17: Lấy danh sách hàng đợi check-in dành cho Bác sĩ / Nhân viên y tế.
     */
    fun getClinicQueueForStaff(requestingAccountId: Long? = null): List<QueueEntry> {
        if (requestingAccountId == null) return emptyList()
        if (appointmentRepository?.isRemoteApiEnabled == true) {
            return appointmentRepository.getAppointmentsForDoctor(requestingAccountId)
                .asSequence()
                .filter { it.appointment.status in setOf("DA_XAC_NHAN", "CHO_KHAM", "DA_CHECK_IN", "DANG_KHAM") }
                .mapIndexed { index, details ->
                    val appointment = details.appointment
                    val patient = appointmentRepository.getPatientForRequest(
                        requestingAccountId,
                        appointment.patientId
                    )
                    val queueStatus = when (appointment.status) {
                        "DA_XAC_NHAN", "CHO_KHAM" -> "CHO_CHECK_IN"
                        "DA_CHECK_IN" -> "DANG_CHO_KHAM"
                        else -> appointment.status
                    }
                    QueueEntry(
                        appointmentId = appointment.id,
                        patientId = appointment.patientId,
                        appointmentCode = appointment.code,
                        queueNumber = appointment.queueNumber ?: (index + 101),
                        patientName = details.patientName.ifBlank {
                            patient?.fullName ?: "Bệnh nhân"
                        },
                        medicalRecordCode = patient?.medicalRecordCode
                            ?: "MR-${appointment.patientId}",
                        specialty = details.doctorSpecialty ?: "Nội tổng quát",
                        roomName = appointment.roomName ?: "Phòng khám 204",
                        timeRange = appointment.time.replace('T', ' '),
                        status = queueStatus,
                        checkedInAt = appointment.checkedInAt
                    )
                }
                .toList()
        }
        if (!hasStaffAccess(requestingAccountId)) return emptyList()
        return getClinicQueueForStaff(requestingAccountId, null, null, null)
    }

    fun getClinicQueueForStaff(
        requestingAccountId: Long,
        dateIso: String?,
        roomName: String?,
        status: String?
    ): List<QueueEntry> {
        if (!hasStaffAccess(requestingAccountId)) return emptyList()
        val list = mutableListOf<QueueEntry>()
        val clauses = mutableListOf(
            "a.status IN ('DA_XAC_NHAN', 'CHO_KHAM', 'DA_CHECK_IN', 'DANG_KHAM')"
        )
        val args = mutableListOf<String>()
        val doctorId = database.readableDatabase.rawQuery(
            "SELECT id FROM doctors WHERE account_id = ?",
            arrayOf(requestingAccountId.toString())
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
        val isDoctor = database.readableDatabase.rawQuery(
            "SELECT 1 FROM accounts a JOIN roles r ON r.id = a.role_id WHERE a.id = ? AND r.code = 'DOCTOR'",
            arrayOf(requestingAccountId.toString())
        ).use { it.moveToFirst() }
        if (isDoctor && doctorId == null) return emptyList()
        if (doctorId != null) {
            clauses.add("a.doctor_id = ?")
            args.add(doctorId.toString())
        }
        dateIso?.takeIf { it.isNotBlank() }?.let {
            clauses.add("a.appointment_time LIKE ?")
            args.add("$it%")
        }
        roomName?.takeIf { it.isNotBlank() }?.let {
            clauses.add("COALESCE(a.room_name, 'Phòng khám 204') = ?")
            args.add(it)
        }
        status?.takeIf { it.isNotBlank() }?.let {
            clauses.add("a.status = ?")
            args.add(it)
        }
        database.readableDatabase.rawQuery(
            """
            SELECT a.id, a.patient_id, a.appointment_code, a.queue_number, a.appointment_time, a.status,
                   a.checked_in_at, COALESCE(a.room_name, 'Phòng khám 204') AS room_name,
                   p.full_name, p.medical_record_code,
                   COALESCE(d.specialty, 'Nội Hô hấp') AS specialty
            FROM appointments a
            JOIN patients p ON p.id = a.patient_id
            LEFT JOIN doctors d ON d.id = a.doctor_id
            WHERE ${clauses.joinToString(" AND ")}
            ORDER BY CASE WHEN a.queue_number IS NULL THEN 1 ELSE 0 END,
                     a.queue_number ASC,
                     a.id ASC
            """.trimIndent(),
            args.toTypedArray().takeIf { it.isNotEmpty() }
        ).use { c ->
            while (c.moveToNext()) {
                val qNum = if (c.isNull(3)) 100 + list.size + 1 else c.getInt(3)
                val rawTime = c.getString(4)
                val timeRange = rawTime.split(" ", limit = 2).getOrElse(1) { rawTime }
                val appointmentStatus = c.getString(5)
                val queueStatus = when (appointmentStatus) {
                    "DA_XAC_NHAN", "CHO_KHAM" -> "CHO_CHECK_IN"
                    "DA_CHECK_IN" -> "DANG_CHO_KHAM"
                    "DANG_KHAM" -> "DANG_KHAM"
                    else -> appointmentStatus
                }
                list.add(
                    QueueEntry(
                        appointmentId = c.getLong(0),
                        patientId = c.getLong(1),
                        appointmentCode = c.getString(2),
                        queueNumber = qNum,
                        patientName = c.getString(8),
                        medicalRecordCode = c.getString(9),
                        specialty = c.getString(10),
                        roomName = c.getString(7),
                        timeRange = timeRange,
                        status = queueStatus,
                        checkedInAt = c.getString(6)
                    )
                )
            }
        }
        return list
    }

    /**
     * Nhân viên / Bác sĩ gọi bệnh nhân tiếp theo hoặc hoàn tất lượt khám trong hàng đợi KAN-17.
     */
    fun advanceQueueStatus(
        requestingAccountId: Long,
        appointmentId: Long,
        nextStatus: String
    ): BookingActionResult<Unit> {
        if (appointmentRepository?.isRemoteApiEnabled != true && !hasStaffAccess(requestingAccountId)) {
            return BookingActionResult.Error("Không có quyền cập nhật hàng đợi.")
        }
        if (nextStatus !in setOf("DA_CHECK_IN", "DANG_KHAM", "HOAN_THANH", "DA_HUY")) {
            return BookingActionResult.Error("Trạng thái hàng đợi không hợp lệ.")
        }
        if (appointmentRepository?.isRemoteApiEnabled == true) {
            val appointment = appointmentRepository.getAppointmentsForDoctor(requestingAccountId)
                .firstOrNull { it.appointment.id == appointmentId }
                ?.appointment
                ?: return BookingActionResult.Error("Không tìm thấy lịch khám trong hàng đợi.")
            val allowed = when (nextStatus) {
                "DA_CHECK_IN" -> appointment.status in setOf("DA_XAC_NHAN", "CHO_KHAM")
                "DANG_KHAM" -> appointment.status == "DA_CHECK_IN"
                "HOAN_THANH" -> appointment.status == "DANG_KHAM"
                "DA_HUY" -> appointment.status in setOf(
                    "DA_XAC_NHAN",
                    "CHO_KHAM",
                    "DA_CHECK_IN",
                    "DANG_KHAM"
                )
                else -> false
            }
            if (!allowed) {
                return BookingActionResult.Error("Lịch khám đã thay đổi trạng thái. Vui lòng tải lại.")
            }
            return try {
                if (appointmentRepository.updateAppointmentStatus(
                        requestingAccountId,
                        appointmentId,
                        nextStatus
                    )
                ) {
                    BookingActionResult.Success(Unit, "Đã cập nhật hàng đợi.")
                } else {
                    BookingActionResult.Error("Không thể cập nhật hàng đợi.")
                }
            } catch (exception: ApiException) {
                BookingActionResult.Error(
                    exception.message ?: "Không thể cập nhật hàng đợi.",
                    exception is ApiException.OfflineException
                )
            }
        }
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            var currentStatus: String? = null
            db.rawQuery(
                "SELECT status FROM appointments WHERE id = ?",
                arrayOf(appointmentId.toString())
            ).use { c ->
                if (c.moveToFirst()) currentStatus = c.getString(0)
            }
            val allowed = when (nextStatus) {
                "DA_CHECK_IN" -> currentStatus in setOf("DA_XAC_NHAN", "CHO_KHAM")
                "DANG_KHAM" -> currentStatus == "DA_CHECK_IN"
                "HOAN_THANH" -> currentStatus == "DANG_KHAM"
                "DA_HUY" -> currentStatus in setOf("DA_XAC_NHAN", "CHO_KHAM", "DA_CHECK_IN", "DANG_KHAM")
                else -> false
            }
            if (!allowed) {
                return BookingActionResult.Error("Chuyển trạng thái không hợp lệ.")
            }

            val values = ContentValues().apply {
                put("status", nextStatus)
                if (nextStatus == "DA_CHECK_IN" || nextStatus == "DANG_KHAM") {
                    put("checked_in_at", SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()))
                }
                if (nextStatus == "DA_HUY") {
                    putNull("queue_number")
                }
            }
            val updatedRows = db.update(
                "appointments",
                values,
                "id = ?",
                arrayOf(appointmentId.toString())
            )
            if (updatedRows != 1) {
                return BookingActionResult.Error("Không tìm thấy lịch khám đang chờ.")
            }
            db.setTransactionSuccessful()
            return BookingActionResult.Success(Unit, "Đã cập nhật hàng đợi.")
        } finally {
            db.endTransaction()
        }
    }

    private fun hasStaffAccess(requestingAccountId: Long): Boolean {
        return database.readableDatabase.rawQuery(
            """
            SELECT 1
            FROM accounts a
            JOIN roles r ON r.id = a.role_id
            WHERE a.id = ? AND a.active = 1 AND r.code IN ('DOCTOR', 'ADMIN')
            """.trimIndent(),
            arrayOf(requestingAccountId.toString())
        ).use { it.moveToFirst() }
    }

    private fun getNextQueueNumber(): Int {
        database.readableDatabase.rawQuery(
            "SELECT COALESCE(MAX(queue_number), 100) FROM appointments",
            null
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) + 1 else 101
        }
    }

    private fun getNextQueueNumberForAppointment(appointmentId: Long): Int {
        val db = database.readableDatabase
        var appointmentTime = ""
        var roomName = "Phòng khám 204"
        db.rawQuery(
            "SELECT appointment_time, COALESCE(room_name, 'Phòng khám 204') FROM appointments WHERE id = ?",
            arrayOf(appointmentId.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                appointmentTime = c.getString(0)
                roomName = c.getString(1)
            }
        }
        val datePrefix = appointmentTime.substringBefore(' ')
        db.rawQuery(
            """
            SELECT COALESCE(MAX(queue_number), 100)
            FROM appointments
            WHERE appointment_time LIKE ?
              AND COALESCE(room_name, 'Phòng khám 204') = ?
              AND status IN ('DA_CHECK_IN', 'DANG_KHAM')
            """.trimIndent(),
            arrayOf("$datePrefix%", roomName)
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) + 1 else 101
        }
    }

    private fun countAheadInQueue(
        myQueueNumber: Int,
        appointmentTime: String,
        roomName: String
    ): Int {
        val datePrefix = appointmentTime.substringBefore(' ')
        database.readableDatabase.rawQuery(
            """
            SELECT COUNT(*)
            FROM appointments
            WHERE status IN ('DA_CHECK_IN', 'DANG_KHAM')
              AND queue_number IS NOT NULL
              AND queue_number < ?
              AND appointment_time LIKE ?
              AND COALESCE(room_name, 'Phòng khám 204') = ?
            """.trimIndent(),
            arrayOf(myQueueNumber.toString(), "$datePrefix%", roomName)
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    private fun buildQrPayload(appointmentCode: String, patientId: Long): String {
        val db = database.writableDatabase
        var appointmentId: Long = -1L
        var existingToken: String? = null
        var expiryMillis: Long? = null
        var appointmentTime: String? = null

        db.rawQuery(
            """
            SELECT id, checkin_qr_token, checkin_qr_expires_at, appointment_time
            FROM appointments
            WHERE appointment_code = ? AND patient_id = ?
            """.trimIndent(),
            arrayOf(appointmentCode, patientId.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                appointmentId = c.getLong(0)
                existingToken = c.getString(1)
                expiryMillis = if (c.isNull(2)) null else c.getString(2).toLongOrNull()
                appointmentTime = c.getString(3)
            }
        }

        val now = System.currentTimeMillis()
        val existingExpiry = expiryMillis
        val appointmentDateTime = appointmentTime
        val expiresAt = when {
            existingExpiry != null && existingExpiry > now -> existingExpiry
            appointmentDateTime != null -> calculateQrExpiry(appointmentDateTime)
            else -> now + 24L * 60L * 60L * 1000L
        }
        val token = existingToken?.takeIf { existingExpiry != null && existingExpiry > now }
            ?: UUID.randomUUID().toString().replace("-", "")

        if (appointmentId > 0L) {
            db.update(
                "appointments",
                ContentValues().apply {
                    put("checkin_qr_token", token)
                    put("checkin_qr_expires_at", expiresAt.toString())
                },
                "id = ?",
                arrayOf(appointmentId.toString())
            )
        }
        return "MEDCARE-QR|T:$token"
    }

    private fun calculateQrExpiry(appointmentTime: String): Long {
        return try {
            val dateTime = appointmentTime.substringBefore(" ")
            val timeRange = appointmentTime.substringAfter(" ", "")
            val endTime = timeRange.substringAfter("-", "").trim()
            val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            val parsed = format.parse("$dateTime $endTime")
            parsed?.time?.coerceAtLeast(System.currentTimeMillis())
                ?: (System.currentTimeMillis() + 24L * 60L * 60L * 1000L)
        } catch (_: Exception) {
            System.currentTimeMillis() + 24L * 60L * 60L * 1000L
        }
    }

    private fun tryFetchSlotsFromApi(doctorId: Long, dateIso: String): List<BookingSlot>? {
        if (baseUrl.isBlank()) return null
        return runCatching {
            val url = URL("$baseUrl/appointments/slots?doctor_id=$doctorId&date=$dateIso")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4000
            }
            if (conn.responseCode !in 200..299) return null
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            val json = JSONObject(body)
            val arr = json.optJSONArray("slots") ?: return null
            val result = mutableListOf<BookingSlot>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                result.add(
                    BookingSlot(
                        slotId = obj.optString("slot_id", "SLOT-$i"),
                        sessionLabel = obj.optString("session", "Buổi sáng"),
                        timeRange = obj.optString("time_range", "08:00 - 08:30"),
                        remainingCapacity = obj.optInt("remaining", 0),
                        maxCapacity = obj.optInt("capacity", 4)
                    )
                )
            }
            result.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun tryFetchBhytFromApi(patientId: Long, examTypeIndex: Int, baseFeeMinor: Int): BhytEstimate? {
        if (baseUrl.isBlank()) return null
        return runCatching {
            val url = URL("$baseUrl/insurance/estimate")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                doOutput = true
                connectTimeout = 4000
                readTimeout = 4000
            }
            val payload = JSONObject().apply {
                put("patient_id", patientId)
                put("exam_type", examTypeIndex)
                put("base_fee_minor", baseFeeMinor)
            }
            OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
            if (conn.responseCode !in 200..299) return null
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            val json = JSONObject(body)
            BhytEstimate(
                baseFeeMinor = json.optInt("base_fee_minor", baseFeeMinor),
                discountMinor = json.optInt("discount_minor", 0),
                finalFeeMinor = json.optInt("final_fee_minor", baseFeeMinor),
                coveragePercent = json.optInt("coverage_percent", 0),
                isVerified = json.optBoolean("verified", false),
                notice = json.optString("notice", "Tạm tính BHYT từ hệ thống KAN-8.")
            )
        }.getOrNull()
    }

    private fun toApiAppointmentTime(dateIso: String, timeRange: String): String {
        val startTime = timeRange.substringBefore("-").trim()
        return "${dateIso}T${startTime}:00"
    }
}