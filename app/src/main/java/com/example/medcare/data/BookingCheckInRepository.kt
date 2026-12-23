package com.example.medcare.data

import android.content.ContentValues
import android.content.Context
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

data class BookingSlot(
    val slotId: String,
    val sessionLabel: String, // "Buổi sáng" / "Buổi chiều" / "Buổi tối"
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
    val roomName: String,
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
    val doctorId: Long,
    val doctorName: String,
    val specialty: String,
    val dateIso: String,
    val timeRange: String,
    val reason: String,
    val status: String,
    val queueNumber: Int?,
    val aheadCount: Int,
    val roomName: String,
    val qrPayload: String
) {
    val date: LocalDate? get() = ClinicSchedule.parse(dateIso)?.date
    val dateLabel: String get() = ClinicSchedule.formatDate(dateIso)
    val statusLabel: String get() = AppointmentStatus.displayLabel(status, dateIso, LocalDate.now())
    val isMissed: Boolean get() = AppointmentStatus.isMissed(status, dateIso, LocalDate.now())
    val isUpcoming: Boolean get() = status in AppointmentStatus.active && !isMissed
    val canCheckIn: Boolean get() = AppointmentStatus.canCheckIn(status, dateIso, LocalDate.now())
    val canCancel: Boolean get() = AppointmentStatus.canPatientCancel(status, dateIso, LocalDate.now())
    val estimatedWaitMinutes: Int get() = aheadCount * ClinicSchedule.AVERAGE_EXAM_MINUTES
}

data class QueueEntry(
    val appointmentId: Long,
    val patientId: Long,
    val appointmentCode: String,
    val queueNumber: Int?,
    val patientName: String,
    val medicalRecordCode: String,
    val specialty: String,
    val roomName: String,
    val dateIso: String,
    val timeRange: String,
    val status: String, // "CHO_CHECK_IN", "DANG_CHO_KHAM", "DANG_KHAM", "HOAN_THANH"
    val checkedInAt: String?,
    val reason: String? = null
) {
    val isToday: Boolean get() = dateIso == LocalDate.now().toString()
}

sealed class BookingActionResult<out T> {
    data class Success<T>(val data: T, val message: String) : BookingActionResult<T>()
    data class Error(val message: String, val isNetworkError: Boolean = false) : BookingActionResult<Nothing>()
}

class BookingCheckInRepository(
    context: Context,
    private val database: MedCareDatabase = MedCareDatabase.getInstance(context.applicationContext),
    appointmentRepository: MedCareRepository? = null
) {
    private val repository = appointmentRepository ?: MedCareRepository(database)
    private val isRemote: Boolean get() = repository.isRemoteApiEnabled

    fun canViewPatientRecord(requestingAccountId: Long, targetPatientId: Long): Boolean =
        isRemote || repository.getPatientForRequest(requestingAccountId, targetPatientId) != null

    /** Chỉ những bác sĩ có thật và tài khoản còn hoạt động; admin cấp thêm bác sĩ là hiện ngay ở đây. */
    fun getBookableDoctors(): List<DoctorBookingOption> {
        val doctors = if (isRemote) {
            repository.getDoctorsList()
        } else {
            val activeIds = buildSet {
                database.readableDatabase.rawQuery(
                    "SELECT d.id FROM doctors d JOIN accounts a ON a.id = d.account_id WHERE a.active = 1", null
                ).use { while (it.moveToNext()) add(it.getLong(0)) }
            }
            repository.getDoctorsList().filter { it.id in activeIds }
        }
        return doctors.map {
            DoctorBookingOption(
                doctorId = it.id,
                fullName = it.fullName,
                specialty = it.specialty?.takeIf(String::isNotBlank) ?: "Đa khoa",
                roomName = ClinicSchedule.roomFor(it.id),
                baseFeeMinor = ClinicSchedule.EXAM_FEE_VND
            )
        }
    }

    /** Khung giờ còn đặt được theo bác sĩ và ngày; không trả về giờ đã qua. */
    fun fetchAvailableSlots(
        doctorId: Long,
        dateIso: String,
        now: LocalDateTime = LocalDateTime.now()
    ): BookingActionResult<List<BookingSlot>> = guardNetwork("Không thể tải khung giờ khám.") {
        val date = ClinicSchedule.parse(dateIso)?.date
            ?: return@guardNetwork BookingActionResult.Error("Ngày khám không hợp lệ.")
        repository.fetchRemoteSlots(doctorId, dateIso)?.let { remote ->
            val future = remote.filter { slot ->
                val start = ClinicSchedule.parse("$dateIso ${slot.timeRange}")?.start
                start == null || LocalDateTime.of(date, start).isAfter(now)
            }
            return@guardNetwork BookingActionResult.Success(future, "Đã cập nhật khung giờ.")
        }
        val booked = bookedCountByStart(doctorId, dateIso)
        val slots = ClinicSchedule.openSlots(date, now).map { template ->
            BookingSlot(
                slotId = "${doctorId}_${dateIso}_${template.start}",
                sessionLabel = template.session,
                timeRange = template.timeRange,
                remainingCapacity = (ClinicSchedule.SLOT_CAPACITY - (booked[template.start] ?: 0)).coerceAtLeast(0),
                maxCapacity = ClinicSchedule.SLOT_CAPACITY
            )
        }
        BookingActionResult.Success(slots, "Đã cập nhật khung giờ.")
    }

    /** Tạm tính BHYT; chỉ giảm trừ khi hồ sơ đã lưu thẻ còn hạn. */
    fun fetchBhytEstimate(
        patientId: Long,
        requestingAccountId: Long,
        useInsurance: Boolean,
        baseFeeMinor: Int
    ): BhytEstimate {
        fun selfPay(notice: String) = BhytEstimate(baseFeeMinor, 0, baseFeeMinor, 0, false, notice)
        if (!useInsurance) return selfPay("Khám dịch vụ, không áp dụng BHYT. Thanh toán tại quầy.")
        try {
            repository.fetchRemoteInsuranceEstimate(patientId, 2, baseFeeMinor)?.let { return it }
        } catch (_: ApiException) {
            return selfPay("Chưa tra được quyền lợi BHYT. Mang thẻ tới quầy để được đối chiếu.")
        }
        val card = repository.getPatientHealthInsurance(patientId, requestingAccountId)
            ?: return selfPay("Hồ sơ chưa có thẻ BHYT. Thêm thẻ trong mục Cá nhân để được tạm tính.")
        val validUntil = ClinicSchedule.parse(card.validUntil)?.date
        if (validUntil != null && validUntil.isBefore(LocalDate.now())) {
            return selfPay("Thẻ BHYT đã hết hạn ngày ${validUntil.format(ClinicSchedule.DISPLAY_DATE)}. Cập nhật thẻ trước khi khám.")
        }
        val coverage = InsuranceBenefit.coveragePercent(card.cardNumber)
        val discount = baseFeeMinor * coverage / 100
        return BhytEstimate(
            baseFeeMinor, discount, baseFeeMinor - discount, coverage, false,
            "Tạm tính mức hưởng $coverage% khi khám đúng tuyến. Quầy sẽ xác nhận sau khi đối chiếu thẻ."
        )
    }

    /** Đặt lịch; kiểm tra lại giờ, trùng lịch và số chỗ ngay trong giao dịch để không vượt sức chứa. */
    fun bookAppointment(
        patientId: Long,
        requestingAccountId: Long,
        doctorId: Long,
        dateIso: String,
        timeRange: String,
        symptoms: String,
        now: LocalDateTime = LocalDateTime.now()
    ): BookingActionResult<PatientBookingItem> = guardNetwork("Không thể đặt lịch.") {
        if (!canViewPatientRecord(requestingAccountId, patientId)) {
            return@guardNetwork BookingActionResult.Error("Không có quyền đặt lịch trên hồ sơ bệnh nhân này.")
        }
        val moment = ClinicSchedule.parse("$dateIso $timeRange")
            ?: return@guardNetwork BookingActionResult.Error("Khung giờ không hợp lệ.")
        if (!LocalDateTime.of(moment.date, moment.start).isAfter(now)) {
            return@guardNetwork BookingActionResult.Error("Khung giờ này đã qua. Vui lòng chọn khung giờ khác.")
        }
        val reason = symptoms.trim().ifEmpty { "Khám theo lịch hẹn trực tuyến" }.take(500)
        val storageTime = ClinicSchedule.toStorageTime(dateIso, timeRange)
        val appointment = if (isRemote) {
            repository.createAppointment(requestingAccountId, doctorId, storageTime, reason, AppointmentStatus.CONFIRMED)
        } else {
            val db = database.writableDatabase
            db.beginTransaction()
            try {
                bookingConflict(patientId, doctorId, moment)?.let { return@guardNetwork BookingActionResult.Error(it) }
                repository.createAppointment(
                    requestingAccountId, doctorId, storageTime, reason, AppointmentStatus.CONFIRMED
                ).also { if (it != null) db.setTransactionSuccessful() }
            } finally {
                db.endTransaction()
            }
        } ?: return@guardNetwork BookingActionResult.Error("Không thể lưu lịch khám. Vui lòng thử lại.")

        val booked = getPatientBookings(patientId, requestingAccountId).firstOrNull { it.appointmentId == appointment.id }
            ?: return@guardNetwork BookingActionResult.Error("Đã gửi lịch khám nhưng chưa tải lại được. Kiểm tra trong mục Lịch hẹn.")
        BookingActionResult.Success(booked, "Đặt lịch thành công (${booked.appointmentCode}).")
    }

    /** Bác sĩ hẹn tái khám: tìm khung giờ trống đầu tiên từ ngày mong muốn. */
    fun scheduleFollowUp(
        requestingAccountId: Long,
        patientId: Long,
        afterDays: Int,
        note: String,
        now: LocalDateTime = LocalDateTime.now()
    ): BookingActionResult<AppointmentMoment> = guardNetwork("Không thể hẹn tái khám.") {
        if (isRemote) {
            return@guardNetwork BookingActionResult.Error("Máy chủ chưa hỗ trợ bác sĩ đặt lịch tái khám thay bệnh nhân.")
        }
        if (afterDays !in 1..180) return@guardNetwork BookingActionResult.Error("Thời gian tái khám không hợp lệ.")
        if (!repository.hasPermission(requestingAccountId, Permission.MANAGE_APPOINTMENTS) ||
            repository.getPatientForRequest(requestingAccountId, patientId) == null
        ) return@guardNetwork BookingActionResult.Error("Không có quyền hẹn tái khám cho bệnh nhân này.")
        val doctor = repository.getDoctorByAccountId(requestingAccountId)
            ?: return@guardNetwork BookingActionResult.Error("Không tìm thấy hồ sơ bác sĩ.")
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            val firstDay = now.toLocalDate().plusDays(afterDays.toLong())
            val moment = (0L..13L).asSequence()
                .map(firstDay::plusDays)
                .flatMap { day -> ClinicSchedule.openSlots(day, now).map { AppointmentMoment(day, it.start, it.end) } }
                .firstOrNull { bookingConflict(patientId, doctor.id, it) == null }
                ?: return@guardNetwork BookingActionResult.Error("Không còn khung giờ trống quanh ngày này.")
            val code = newRecordCode("APT")
            db.insertOrThrow(
                "appointments",
                null,
                ContentValues().apply {
                    put("appointment_code", code)
                    put("patient_id", patientId)
                    put("doctor_id", doctor.id)
                    put("appointment_time", ClinicSchedule.toStorageTime(moment.dateIso, moment.timeRange))
                    put("status", AppointmentStatus.CONFIRMED)
                    put("reason", note.trim().ifEmpty { "Tái khám theo hẹn của bác sĩ" }.take(500))
                    put("room_name", ClinicSchedule.roomFor(doctor.id))
                }
            )
            val timeText = "${moment.start.format(ClinicSchedule.HOUR_MINUTE)}, ${moment.dateLabel}"
            repository.audit(requestingAccountId, "SCHEDULE_FOLLOW_UP", "APPOINTMENT", code, "Hẹn tái khám BN #$patientId lúc $timeText")
            repository.notifyPatientAbout(
                patientId, requestingAccountId, "Lịch tái khám $timeText",
                "${doctor.fullName} hẹn bạn tái khám ($code). Nếu bận, hãy hủy và chọn giờ khác trong mục Lịch hẹn."
            )
            db.setTransactionSuccessful()
            BookingActionResult.Success(moment, "Đã hẹn tái khám lúc $timeText.")
        } finally {
            db.endTransaction()
        }
    }

    fun getPatientBookings(
        patientId: Long,
        requestingAccountId: Long? = null,
        includeCancelled: Boolean = false
    ): List<PatientBookingItem> {
        if (requestingAccountId != null && !canViewPatientRecord(requestingAccountId, patientId)) return emptyList()
        if (isRemote && requestingAccountId != null) {
            return repository.getAppointmentDetailsForPatient(patientId, requestingAccountId)
                .filter { includeCancelled || it.appointment.status != AppointmentStatus.CANCELLED }
                .map { details ->
                    val appointment = details.appointment
                    val moment = ClinicSchedule.parse(appointment.time)
                    PatientBookingItem(
                        appointmentId = appointment.id,
                        appointmentCode = appointment.code,
                        doctorId = appointment.doctorId,
                        doctorName = details.doctorName,
                        specialty = details.doctorSpecialty ?: "Đa khoa",
                        dateIso = moment?.dateIso ?: appointment.time,
                        timeRange = moment?.timeRange ?: "Chưa có giờ",
                        reason = appointment.reason ?: "Khám theo lịch hẹn",
                        status = appointment.status,
                        queueNumber = appointment.queueNumber,
                        aheadCount = 0,
                        roomName = appointment.roomName ?: ClinicSchedule.DEFAULT_ROOM,
                        qrPayload = if (AppointmentStatus.canPatientCancel(appointment.status, appointment.time, LocalDate.now())) {
                            "$QR_CODE_PREFIX${appointment.code}"
                        } else ""
                    )
                }
        }
        val list = mutableListOf<PatientBookingItem>()
        database.readableDatabase.rawQuery(
            """
            SELECT a.id, a.appointment_code, a.appointment_time, a.status, a.reason, a.queue_number,
                   COALESCE(a.room_name, ?) AS room_name, a.doctor_id, d.full_name, COALESCE(d.specialty, 'Đa khoa')
            FROM appointments a
            JOIN doctors d ON d.id = a.doctor_id
            WHERE a.patient_id = ? ${if (includeCancelled) "" else "AND a.status != 'DA_HUY'"}
            ORDER BY a.appointment_time DESC, a.id DESC
            """.trimIndent(),
            arrayOf(ClinicSchedule.DEFAULT_ROOM, patientId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val rawTime = c.getString(2)
                val moment = ClinicSchedule.parse(rawTime)
                val queueNumber = if (c.isNull(5)) null else c.getInt(5)
                val status = c.getString(3)
                val doctorId = c.getLong(7)
                val dateIso = moment?.dateIso ?: rawTime
                list += PatientBookingItem(
                    appointmentId = c.getLong(0),
                    appointmentCode = c.getString(1),
                    doctorId = doctorId,
                    doctorName = c.getString(8),
                    specialty = c.getString(9),
                    dateIso = dateIso,
                    timeRange = moment?.timeRange ?: "Chưa có giờ",
                    reason = c.getString(4) ?: "Khám theo lịch hẹn",
                    status = status,
                    queueNumber = queueNumber,
                    aheadCount = if (queueNumber != null && status == AppointmentStatus.CHECKED_IN) {
                        countAheadInQueue(queueNumber, dateIso, doctorId)
                    } else 0,
                    roomName = c.getString(6),
                    qrPayload = if (AppointmentStatus.canPatientCancel(status, rawTime, LocalDate.now())) {
                        buildQrPayload(c.getLong(0), moment)
                    } else ""
                )
            }
        }
        return list
    }

    /** Bệnh nhân tự check-in khi đã tới phòng khám. */
    fun checkInWithQr(
        appointmentId: Long,
        patientId: Long,
        requestingAccountId: Long
    ): BookingActionResult<PatientBookingItem> = guardNetwork("Không thể check-in.") {
        if (!canViewPatientRecord(requestingAccountId, patientId)) {
            return@guardNetwork BookingActionResult.Error("Không có quyền check-in hồ sơ này.")
        }
        checkIn(appointmentId, patientId, requestingAccountId)
    }

    /** Nhân viên quét QR của bệnh nhân. Mã chỉ chứa token hoặc mã lịch, không có thông tin bệnh án. */
    fun checkInWithQr(
        qrPayload: String,
        requestingAccountId: Long
    ): BookingActionResult<PatientBookingItem> = guardNetwork("Không thể check-in.") {
        if (!hasStaffAccess(requestingAccountId)) {
            return@guardNetwork BookingActionResult.Error("Chỉ nhân viên y tế được quét mã check-in.")
        }
        val payload = qrPayload.trim()
        if (isRemote) {
            val code = payload.removePrefix(QR_CODE_PREFIX).takeIf { it != payload && it.isNotBlank() }
                ?: return@guardNetwork BookingActionResult.Error("Mã QR không phải mã check-in MedCare.")
            val details = repository.getAppointmentsForDoctor(requestingAccountId)
                .firstOrNull { it.appointment.code == code }
                ?: return@guardNetwork BookingActionResult.Error("Lịch khám này không thuộc danh sách của bạn.")
            return@guardNetwork checkIn(details.appointment.id, details.appointment.patientId, requestingAccountId)
        }
        val token = payload.removePrefix(QR_TOKEN_PREFIX).takeIf { it != payload && it.isNotBlank() }
            ?: return@guardNetwork BookingActionResult.Error("Mã QR không phải mã check-in MedCare.")
        val found = database.readableDatabase.rawQuery(
            """
            SELECT id, patient_id FROM appointments
            WHERE checkin_qr_token = ? AND CAST(checkin_qr_expires_at AS INTEGER) >= ?
            """.trimIndent(),
            arrayOf(token, System.currentTimeMillis().toString())
        ).use { if (it.moveToFirst()) it.getLong(0) to it.getLong(1) else null }
            ?: return@guardNetwork BookingActionResult.Error("Mã QR không hợp lệ hoặc đã hết hạn.")
        checkIn(found.first, found.second, requestingAccountId)
    }

    private fun checkIn(
        appointmentId: Long,
        patientId: Long,
        requestingAccountId: Long
    ): BookingActionResult<PatientBookingItem> {
        val existing = getPatientBookings(patientId, requestingAccountId, includeCancelled = true)
            .firstOrNull { it.appointmentId == appointmentId }
            ?: return BookingActionResult.Error("Không tìm thấy lịch khám để check-in.")
        when {
            existing.status == AppointmentStatus.CANCELLED ->
                return BookingActionResult.Error("Lịch khám đã bị hủy, không thể check-in.")
            existing.status == AppointmentStatus.COMPLETED ->
                return BookingActionResult.Error("Lượt khám này đã hoàn thành.")
            existing.status in AppointmentStatus.inClinic -> return BookingActionResult.Success(
                existing,
                "Lịch ${existing.appointmentCode} đã check-in trước đó${existing.queueNumber?.let { " (số $it)" }.orEmpty()}."
            )
            existing.isMissed ->
                return BookingActionResult.Error("Lịch hẹn ngày ${existing.dateLabel} đã quá hạn. Vui lòng đặt lịch mới.")
            !existing.canCheckIn ->
                return BookingActionResult.Error("Chưa tới ngày khám. Bạn check-in được từ đầu ngày ${existing.dateLabel}.")
        }
        if (isRemote) {
            if (!repository.updateAppointmentStatus(requestingAccountId, appointmentId, AppointmentStatus.CHECKED_IN)) {
                return BookingActionResult.Error("Không thể check-in. Vui lòng thử lại.")
            }
        } else {
            val db = database.writableDatabase
            db.beginTransaction()
            try {
                val rows = db.update(
                    "appointments",
                    ContentValues().apply {
                        put("status", AppointmentStatus.CHECKED_IN)
                        put("queue_number", nextQueueNumber(existing.dateIso, existing.doctorId))
                        put("checked_in_at", LocalTime.now().format(ClinicSchedule.HOUR_MINUTE))
                    },
                    "id = ? AND patient_id = ? AND status IN ('DA_DAT', 'DA_XAC_NHAN', 'CHO_KHAM')",
                    arrayOf(appointmentId.toString(), patientId.toString())
                )
                if (rows != 1) return BookingActionResult.Error("Trạng thái lịch khám vừa thay đổi. Vui lòng tải lại.")
                repository.audit(requestingAccountId, "CHECK_IN", "APPOINTMENT", existing.appointmentCode, "Check-in lịch khám của BN #$patientId")
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        val updated = getPatientBookings(patientId, requestingAccountId).firstOrNull { it.appointmentId == appointmentId }
            ?: existing.copy(status = AppointmentStatus.CHECKED_IN)
        val number = updated.queueNumber?.let { "Số thứ tự $it, " }.orEmpty()
        if (repository.getRoleCode(requestingAccountId) == UserRole.PATIENT.code) {
            repository.notifyDoctorAbout(
                appointmentId, requestingAccountId, "Bệnh nhân đã check-in",
                "${number}lịch ${updated.timeRange} (${updated.appointmentCode}) đang chờ khám."
            )
        } else {
            repository.notifyPatientAbout(
                patientId, requestingAccountId, "Đã check-in thành công",
                "${number}${updated.roomName}. Vui lòng chờ bác sĩ gọi."
            )
        }
        return BookingActionResult.Success(updated, "Check-in thành công. ${number}${updated.roomName}.")
    }

    fun cancelByPatient(appointmentId: Long, requestingAccountId: Long): BookingActionResult<Unit> =
        guardNetwork("Không thể hủy lịch.") {
            if (repository.updateAppointmentStatus(requestingAccountId, appointmentId, AppointmentStatus.CANCELLED)) {
                BookingActionResult.Success(Unit, "Đã hủy lịch khám và trả lại khung giờ.")
            } else {
                BookingActionResult.Error("Không hủy được: lịch đã check-in, đã kết thúc hoặc đã quá hạn.")
            }
        }

    /** Hàng đợi hôm nay và lịch sắp tới của bác sĩ đang đăng nhập; quản trị viên xem được tất cả. */
    fun getClinicQueueForStaff(requestingAccountId: Long): List<QueueEntry> {
        if (!hasStaffAccess(requestingAccountId)) return emptyList()
        val today = LocalDate.now()
        val entries = if (isRemote) {
            val patients = repository.getPatientOverviewsForDoctor(requestingAccountId).associate { it.patient.id to it.patient }
            repository.getAppointmentsForDoctor(requestingAccountId).map { details ->
                val appointment = details.appointment
                val moment = ClinicSchedule.parse(appointment.time)
                QueueEntry(
                    appointmentId = appointment.id,
                    patientId = appointment.patientId,
                    appointmentCode = appointment.code,
                    queueNumber = appointment.queueNumber,
                    patientName = details.patientName.ifBlank { patients[appointment.patientId]?.fullName ?: "Bệnh nhân" },
                    medicalRecordCode = patients[appointment.patientId]?.medicalRecordCode.orEmpty(),
                    specialty = details.doctorSpecialty ?: "Đa khoa",
                    roomName = appointment.roomName ?: ClinicSchedule.DEFAULT_ROOM,
                    dateIso = moment?.dateIso ?: appointment.time,
                    timeRange = moment?.timeRange ?: "Chưa có giờ",
                    status = queueStatus(appointment.status),
                    checkedInAt = appointment.checkedInAt,
                    reason = appointment.reason
                )
            }
        } else {
            localQueue(repository.getDoctorByAccountId(requestingAccountId)?.id)
        }
        return entries
            .filter { entry ->
                val date = ClinicSchedule.parse(entry.dateIso)?.date ?: return@filter false
                entry.status != AppointmentStatus.CANCELLED && when {
                    date == today -> true
                    date.isAfter(today) -> entry.status != AppointmentStatus.COMPLETED
                    // Lượt đã check-in từ hôm trước vẫn hiện để bác sĩ đóng lại.
                    else -> entry.status == "DANG_CHO_KHAM" || entry.status == AppointmentStatus.IN_PROGRESS
                }
            }
            .sortedWith(
                compareBy<QueueEntry> { it.dateIso > today.toString() }
                    .thenBy { STATUS_ORDER.indexOf(it.status) }
                    .thenBy { it.queueNumber ?: Int.MAX_VALUE }
                    .thenBy { it.dateIso }
                    .thenBy { it.timeRange }
            )
    }

    private fun localQueue(doctorId: Long?): List<QueueEntry> {
        val list = mutableListOf<QueueEntry>()
        database.readableDatabase.rawQuery(
            """
            SELECT a.id, a.patient_id, a.appointment_code, a.queue_number, a.appointment_time, a.status,
                   a.checked_in_at, COALESCE(a.room_name, '${ClinicSchedule.DEFAULT_ROOM}'), p.full_name,
                   p.medical_record_code, COALESCE(d.specialty, 'Đa khoa'), a.reason
            FROM appointments a
            JOIN patients p ON p.id = a.patient_id
            JOIN doctors d ON d.id = a.doctor_id
            WHERE a.status != 'DA_HUY' ${if (doctorId != null) "AND a.doctor_id = ?" else ""}
            """.trimIndent(),
            doctorId?.let { arrayOf(it.toString()) }
        ).use { c ->
            while (c.moveToNext()) {
                val moment = ClinicSchedule.parse(c.getString(4))
                list += QueueEntry(
                    appointmentId = c.getLong(0),
                    patientId = c.getLong(1),
                    appointmentCode = c.getString(2),
                    queueNumber = if (c.isNull(3)) null else c.getInt(3),
                    patientName = c.getString(8),
                    medicalRecordCode = c.getString(9),
                    specialty = c.getString(10),
                    roomName = c.getString(7),
                    dateIso = moment?.dateIso ?: c.getString(4),
                    timeRange = moment?.timeRange ?: "Chưa có giờ",
                    status = queueStatus(c.getString(5)),
                    checkedInAt = c.getString(6),
                    reason = c.getString(11)
                )
            }
        }
        return list
    }

    fun advanceQueueStatus(
        requestingAccountId: Long,
        appointmentId: Long,
        nextStatus: String
    ): BookingActionResult<Unit> = guardNetwork("Không thể cập nhật hàng đợi.") {
        val entry = getClinicQueueForStaff(requestingAccountId).firstOrNull { it.appointmentId == appointmentId }
            ?: return@guardNetwork BookingActionResult.Error("Không tìm thấy lượt khám trong hàng đợi của bạn.")
        if (nextStatus == AppointmentStatus.CHECKED_IN) {
            return@guardNetwork when (val result = checkIn(appointmentId, entry.patientId, requestingAccountId)) {
                is BookingActionResult.Success -> BookingActionResult.Success(Unit, result.message)
                is BookingActionResult.Error -> result
            }
        }
        if (!repository.updateAppointmentStatus(requestingAccountId, appointmentId, nextStatus)) {
            return@guardNetwork BookingActionResult.Error("Lượt khám vừa đổi trạng thái. Vui lòng tải lại hàng đợi.")
        }
        val message = when (nextStatus) {
            AppointmentStatus.IN_PROGRESS -> "Đã gọi ${entry.patientName} vào khám."
            AppointmentStatus.COMPLETED -> "Đã hoàn thành lượt khám của ${entry.patientName}."
            AppointmentStatus.CANCELLED -> "Đã hủy lịch của ${entry.patientName}."
            else -> "Đã cập nhật hàng đợi."
        }
        BookingActionResult.Success(Unit, message)
    }

    /** Gọi người đã check-in có số nhỏ nhất. */
    fun callNextPatient(requestingAccountId: Long): BookingActionResult<QueueEntry> =
        guardNetwork("Không thể gọi bệnh nhân.") {
            val next = getClinicQueueForStaff(requestingAccountId)
                .filter { it.status == "DANG_CHO_KHAM" }
                .minWithOrNull(compareBy<QueueEntry> { it.dateIso }.thenBy { it.queueNumber ?: Int.MAX_VALUE })
                ?: return@guardNetwork BookingActionResult.Error("Không còn bệnh nhân nào đang chờ.")
            when (val result = advanceQueueStatus(requestingAccountId, next.appointmentId, AppointmentStatus.IN_PROGRESS)) {
                is BookingActionResult.Success -> BookingActionResult.Success(next, result.message)
                is BookingActionResult.Error -> result
            }
        }

    /** Nhắc bệnh nhân có lịch ngày mai; mỗi lịch chỉ nhắc một lần. Trả về số người được nhắc. */
    fun remindTomorrow(requestingAccountId: Long): BookingActionResult<Int> = guardNetwork("Không thể gửi nhắc lịch.") {
        if (isRemote) return@guardNetwork BookingActionResult.Error("Máy chủ chưa hỗ trợ gửi nhắc lịch từ ứng dụng.")
        val tomorrow = LocalDate.now().plusDays(1).toString()
        val targets = getClinicQueueForStaff(requestingAccountId)
            .filter { it.dateIso == tomorrow && it.status == "CHO_CHECK_IN" }
        var sent = 0
        targets.forEach { entry ->
            val title = "Nhắc lịch khám ${entry.appointmentCode}"
            val alreadySent = database.readableDatabase.rawQuery(
                "SELECT 1 FROM notifications WHERE type = ? AND title = ?", arrayOf(NotificationType.REMINDER, title)
            ).use { it.moveToFirst() }
            if (!alreadySent) {
                repository.notifyPatientAbout(
                    entry.patientId, requestingAccountId, title,
                    "Ngày mai ${entry.timeRange}, ${entry.roomName}. Mang theo giấy tờ tùy thân, thẻ BHYT và thuốc đang dùng.",
                    NotificationType.REMINDER
                )
                sent++
            }
        }
        BookingActionResult.Success(
            sent,
            when {
                targets.isEmpty() -> "Ngày mai chưa có lịch hẹn nào."
                sent == 0 -> "Tất cả lịch ngày mai đã được nhắc trước đó."
                else -> "Đã gửi nhắc lịch cho $sent lịch hẹn ngày mai."
            }
        )
    }

    private fun queueStatus(status: String): String = when (status) {
        in AppointmentStatus.beforeCheckIn -> "CHO_CHECK_IN"
        AppointmentStatus.CHECKED_IN -> "DANG_CHO_KHAM"
        else -> status
    }

    private fun hasStaffAccess(requestingAccountId: Long): Boolean =
        isRemote || repository.hasPermission(requestingAccountId, Permission.VIEW_PATIENT_RECORDS)

    private fun bookedCountByStart(doctorId: Long, dateIso: String): Map<LocalTime, Int> {
        val counts = mutableMapOf<LocalTime, Int>()
        database.readableDatabase.rawQuery(
            "SELECT appointment_time FROM appointments WHERE doctor_id = ? AND appointment_time LIKE ? AND status != 'DA_HUY'",
            arrayOf(doctorId.toString(), "$dateIso%")
        ).use { c ->
            while (c.moveToNext()) {
                ClinicSchedule.parse(c.getString(0))?.let { counts[it.start] = (counts[it.start] ?: 0) + 1 }
            }
        }
        return counts
    }

    private fun bookingConflict(patientId: Long, doctorId: Long, moment: AppointmentMoment): String? {
        database.readableDatabase.rawQuery(
            """
            SELECT appointment_code, appointment_time FROM appointments
            WHERE patient_id = ? AND appointment_time LIKE ? AND status NOT IN ('DA_HUY', 'HOAN_THANH')
            """.trimIndent(),
            arrayOf(patientId.toString(), "${moment.dateIso}%")
        ).use { c ->
            while (c.moveToNext()) {
                if (ClinicSchedule.parse(c.getString(1))?.start == moment.start) {
                    return "Bệnh nhân đã có lịch ${c.getString(0)} vào ${moment.timeRange} ngày ${moment.dateLabel}."
                }
            }
        }
        val used = bookedCountByStart(doctorId, moment.dateIso)[moment.start] ?: 0
        return if (used >= ClinicSchedule.SLOT_CAPACITY) "Khung giờ ${moment.timeRange} vừa hết chỗ. Vui lòng chọn giờ khác." else null
    }

    private fun nextQueueNumber(dateIso: String, doctorId: Long): Int =
        database.readableDatabase.rawQuery(
            "SELECT COALESCE(MAX(queue_number), 100) FROM appointments WHERE appointment_time LIKE ? AND doctor_id = ?",
            arrayOf("$dateIso%", doctorId.toString())
        ).use { if (it.moveToFirst()) it.getInt(0) + 1 else 101 }

    private fun countAheadInQueue(myQueueNumber: Int, dateIso: String, doctorId: Long): Int =
        database.readableDatabase.rawQuery(
            """
            SELECT COUNT(*) FROM appointments
            WHERE status IN ('DA_CHECK_IN', 'DANG_KHAM') AND queue_number < ? AND appointment_time LIKE ? AND doctor_id = ?
            """.trimIndent(),
            arrayOf(myQueueNumber.toString(), "$dateIso%", doctorId.toString())
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /** Token cũ còn hạn thì dùng lại để mã QR trên màn hình không đổi mỗi lần tải. */
    private fun buildQrPayload(appointmentId: Long, moment: AppointmentMoment?): String {
        val db = database.writableDatabase
        val current = db.rawQuery(
            "SELECT checkin_qr_token, checkin_qr_expires_at FROM appointments WHERE id = ?",
            arrayOf(appointmentId.toString())
        ).use { if (it.moveToFirst()) it.getString(0) to it.getString(1)?.toLongOrNull() else null }
        val expiresAt = (moment?.date ?: LocalDate.now()).plusDays(1)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val existingToken = current?.first
        if (!existingToken.isNullOrBlank() && current.second == expiresAt) return "$QR_TOKEN_PREFIX$existingToken"
        val token = UUID.randomUUID().toString().replace("-", "")
        db.update(
            "appointments",
            ContentValues().apply {
                put("checkin_qr_token", token)
                put("checkin_qr_expires_at", expiresAt.toString())
            },
            "id = ?",
            arrayOf(appointmentId.toString())
        )
        return "$QR_TOKEN_PREFIX$token"
    }

    private inline fun <T> guardNetwork(
        fallback: String,
        block: () -> BookingActionResult<T>
    ): BookingActionResult<T> = try {
        block()
    } catch (exception: ApiException) {
        BookingActionResult.Error(exception.message ?: fallback, exception is ApiException.OfflineException)
    } catch (exception: android.database.SQLException) {
        android.util.Log.e("BookingRepository", fallback, exception)
        BookingActionResult.Error("$fallback Vui lòng thử lại.")
    }

    private companion object {
        const val QR_TOKEN_PREFIX = "MEDCARE-QR|T:"
        const val QR_CODE_PREFIX = "MEDCARE-QR|C:"
        val STATUS_ORDER = listOf("DANG_KHAM", "DANG_CHO_KHAM", "CHO_CHECK_IN", "HOAN_THANH")
    }
}
