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

class BookingCheckInRepository(private val context: Context) {

    private val database = MedCareDatabase.getInstance(context.applicationContext)
    private val baseUrl: String by lazy {
        runCatching {
            val clazz = Class.forName("com.example.medcare.BuildConfig")
            val field = clazz.getField("MEDCARE_API_BASE_URL")
            (field.get(null) as? String)?.trim()?.trimEnd('/').orEmpty()
        }.getOrDefault("")
    }

    init {
        ensureExtendedColumns()
    }

    private fun ensureExtendedColumns() {
        val db = database.writableDatabase
        val existingCols = mutableSetOf<String>()
        db.rawQuery("PRAGMA table_info(appointments)", null).use { c ->
            while (c.moveToNext()) {
                existingCols.add(c.getString(c.getColumnIndexOrThrow("name")))
            }
        }
        if ("queue_number" !in existingCols) {
            runCatching { db.execSQL("ALTER TABLE appointments ADD COLUMN queue_number INTEGER") }
        }
        if ("room_name" !in existingCols) {
            runCatching { db.execSQL("ALTER TABLE appointments ADD COLUMN room_name TEXT DEFAULT 'Phòng khám 204'") }
        }
        if ("checked_in_at" !in existingCols) {
            runCatching { db.execSQL("ALTER TABLE appointments ADD COLUMN checked_in_at TEXT") }
        }
    }

    fun canViewPatientRecord(requestingAccountId: Long, targetPatientId: Long): Boolean {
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
        simulateNetworkError: Boolean = false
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
        val db = database.writableDatabase

        // Kiểm tra chống đặt trùng khung giờ / lượt khám cho cùng bệnh nhân
        db.rawQuery(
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

        val code = "APT-${System.currentTimeMillis().toString().takeLast(6)}"
        val reasonText = buildString {
            append("[$specialty] ")
            append(symptoms.trim().ifEmpty { "Khám theo lịch hẹn trực tuyến" })
        }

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
    fun getPatientBookings(patientId: Long, requestingAccountId: Long? = null): List<PatientBookingItem> {
        if (requestingAccountId != null && !canViewPatientRecord(requestingAccountId, patientId)) {
            return emptyList()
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
              AND a.status != 'DA_HUY'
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

                val aheadCount = if (qNum != null) countAheadInQueue(qNum) else 0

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
        val db = database.writableDatabase

        // Kiểm tra nếu đã check-in rồi thì trả về luôn số thứ tự cũ (chống tạo lượt khám trùng)
        val existing = getPatientBookings(patientId).firstOrNull { it.appointmentId == appointmentId }
            ?: return BookingActionResult.Error("Không tìm thấy lịch khám hợp lệ để check-in.")

        if (existing.status == "DA_HUY") {
            return BookingActionResult.Error("Lịch khám đã bị hủy, không thể check-in.")
        }
        if (existing.queueNumber != null && existing.status in setOf("DA_CHECK_IN", "DANG_KHAM", "HOAN_THANH")) {
            return BookingActionResult.Success(
                data = existing,
                message = "Lịch khám ${existing.appointmentCode} đã check-in trước đó (STT #${existing.queueNumber})."
            )
        }

        val nextQueueNum = getNextQueueNumber()
        val nowStr = SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.getDefault()).format(Date())

        db.update(
            "appointments",
            ContentValues().apply {
                put("status", "DA_CHECK_IN")
                put("queue_number", nextQueueNum)
                put("checked_in_at", nowStr)
            },
            "id = ?",
            arrayOf(appointmentId.toString())
        )

        val updated = getPatientBookings(patientId).first { it.appointmentId == appointmentId }
        return BookingActionResult.Success(
            data = updated,
            message = "Check-in QR thành công! Số thứ tự của bạn là #$nextQueueNum tại ${updated.roomName}."
        )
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
        if (requestingAccountId != null && !canViewPatientRecord(requestingAccountId, -1L)) {
            // Nếu là tài khoản PATIENT thì không được xem hàng đợi toàn phòng khám
            val db = database.readableDatabase
            val isPatient = db.rawQuery(
                "SELECT r.code FROM accounts a JOIN roles r ON r.id = a.role_id WHERE a.id = ?",
                arrayOf(requestingAccountId.toString())
            ).use { c -> c.moveToFirst() && c.getString(0) == "PATIENT" }
            if (isPatient) return emptyList()
        }

        val list = mutableListOf<QueueEntry>()
        database.readableDatabase.rawQuery(
            """
            SELECT a.id, a.appointment_code, a.queue_number, a.appointment_time, a.status,
                   a.checked_in_at, COALESCE(a.room_name, 'Phòng khám 204') AS room_name,
                   p.full_name, p.medical_record_code,
                   COALESCE(d.specialty, 'Nội Hô hấp') AS specialty
            FROM appointments a
            JOIN patients p ON p.id = a.patient_id
            LEFT JOIN doctors d ON d.id = a.doctor_id
            WHERE a.status IN ('DA_XAC_NHAN', 'CHO_KHAM', 'DA_CHECK_IN', 'DANG_KHAM')
            ORDER BY CASE WHEN a.queue_number IS NULL THEN 1 ELSE 0 END,
                     a.queue_number ASC,
                     a.id ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val qNum = if (c.isNull(2)) 100 + list.size + 1 else c.getInt(2)
                val rawTime = c.getString(3)
                val timeRange = rawTime.split(" ").getOrElse(1) { rawTime }
                list.add(
                    QueueEntry(
                        appointmentId = c.getLong(0),
                        appointmentCode = c.getString(1),
                        queueNumber = qNum,
                        patientName = c.getString(7),
                        medicalRecordCode = c.getString(8),
                        specialty = c.getString(9),
                        roomName = c.getString(6),
                        timeRange = timeRange,
                        status = c.getString(4),
                        checkedInAt = c.getString(5)
                    )
                )
            }
        }
        return list
    }

    /**
     * Nhân viên / Bác sĩ gọi bệnh nhân tiếp theo hoặc hoàn tất lượt khám trong hàng đợi KAN-17.
     */
    fun advanceQueueStatus(appointmentId: Long, nextStatus: String): Boolean {
        val values = ContentValues().apply {
            put("status", nextStatus)
            if (nextStatus == "DA_CHECK_IN" || nextStatus == "DANG_KHAM") {
                put("checked_in_at", SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()))
            }
        }
        return database.writableDatabase.update(
            "appointments",
            values,
            "id = ?",
            arrayOf(appointmentId.toString())
        ) > 0
    }

    private fun getNextQueueNumber(): Int {
        database.readableDatabase.rawQuery(
            "SELECT COALESCE(MAX(queue_number), 100) FROM appointments",
            null
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) + 1 else 101
        }
    }

    private fun countAheadInQueue(myQueueNumber: Int): Int {
        database.readableDatabase.rawQuery(
            """
            SELECT COUNT(*)
            FROM appointments
            WHERE status IN ('DA_CHECK_IN', 'DANG_KHAM')
              AND queue_number IS NOT NULL
              AND queue_number < ?
            """.trimIndent(),
            arrayOf(myQueueNumber.toString())
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    private fun buildQrPayload(appointmentCode: String, patientId: Long): String =
        "MEDCARE-QR|APT:$appointmentCode|PID:$patientId|KAN17"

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
}