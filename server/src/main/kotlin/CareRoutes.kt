package com.example

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.contentLength
import io.ktor.server.request.contentType
import io.ktor.server.request.receive
import io.ktor.server.request.receiveStream
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Timestamp
import java.time.LocalDate
import java.time.LocalDateTime

@Serializable
data class QueueSpotDto(
    val number: Int,
    val status: String,
    @SerialName("is_mine") val isMine: Boolean,
    @SerialName("is_absent") val isAbsent: Boolean
)

@Serializable
data class QueueDto(
    @SerialName("room_name") val roomName: String,
    @SerialName("absent_until") val absentUntil: Long?,
    val spots: List<QueueSpotDto>
)

@Serializable
data class ReviewRequest(
    val rating: Int,
    val reasons: List<String> = emptyList(),
    val comment: String = "",
    @SerialName("is_complaint") val isComplaint: Boolean = false,
    @SerialName("media_ids") val mediaIds: List<Long> = emptyList()
)

@Serializable
data class ReviewDecisionRequest(val status: String, @SerialName("reject_reason") val rejectReason: String? = null)

@Serializable
data class MediaDto(val id: Long, val mime: String)

@Serializable
data class ReviewDto(
    val id: Long,
    @SerialName("appointment_id") val appointmentId: Long,
    @SerialName("appointment_code") val appointmentCode: String,
    @SerialName("doctor_id") val doctorId: Long,
    @SerialName("doctor_name") val doctorName: String,
    @SerialName("patient_name") val patientName: String,
    val rating: Int,
    val reasons: List<String>,
    val comment: String?,
    @SerialName("is_complaint") val isComplaint: Boolean,
    val status: String,
    @SerialName("reject_reason") val rejectReason: String?,
    @SerialName("created_at") val createdAt: String,
    val media: List<MediaDto>
)

@Serializable
data class DoctorRatingDto(@SerialName("doctor_id") val doctorId: Long, val average: Double, val count: Int)

internal fun fail(status: HttpStatusCode, message: String): Nothing = throw ApiFailure(status, message)

internal fun <T> Connection.select(sql: String, vararg args: Any?, map: (ResultSet) -> T): List<T> =
    prepareStatement(sql).use { statement ->
        statement.bind(args)
        statement.executeQuery().use { rows -> buildList { while (rows.next()) add(map(rows)) } }
    }

internal fun Connection.execute(sql: String, vararg args: Any?): Int =
    prepareStatement(sql).use { it.bind(args); it.executeUpdate() }

private fun PreparedStatement.bind(args: Array<out Any?>) = args.forEachIndexed { index, value ->
    when (value) {
        is LocalDateTime -> setTimestamp(index + 1, Timestamp.valueOf(value))
        is LocalDate -> setDate(index + 1, java.sql.Date.valueOf(value))
        else -> setObject(index + 1, value)
    }
}

internal fun Connection.audit(accountId: Long?, action: String, entity: String, id: Any?, details: String) {
    prepareStatement(
        "INSERT INTO dbo.audit_logs(account_id, action, entity_type, entity_id, details, created_at) VALUES (?, ?, ?, ?, ?, ?)"
    ).use {
        if (accountId == null) it.setNull(1, java.sql.Types.BIGINT) else it.setLong(1, accountId)
        it.setString(2, action); it.setString(3, entity); it.setString(4, id?.toString())
        it.setString(5, details); it.setTimestamp(6, Timestamp.valueOf(clinicNow())); it.executeUpdate()
    }
}

private fun ApplicationCall.id(name: String): Long =
    parameters[name]?.toLongOrNull()?.takeIf { it > 0 } ?: fail(HttpStatusCode.BadRequest, "Mã không hợp lệ.")

internal fun Connection.requireDoctor(accountId: Long): Long =
    doctorIdForAccount(this, accountId) ?: fail(HttpStatusCode.Forbidden, "Tài khoản chưa có hồ sơ bác sĩ.")

/** Số thứ tự tăng riêng cho từng bác sĩ trong từng ngày. Gọi sau khi đã khóa hàng đợi. */
internal fun Connection.nextQueueNumber(doctorId: Long, day: LocalDate): Int = select(
    "SELECT COALESCE(MAX(queue_number), 100) + 1 FROM dbo.appointments WHERE doctor_id = ? AND appointment_time >= ? AND appointment_time < ?",
    doctorId, day.atStartOfDay(), day.plusDays(1).atStartOfDay()
) { it.getInt(1) }.first()

/** Lượt vắng quá giờ thì lùi hai người. Chạy trong giao dịch, mỗi lần đọc hoặc đổi hàng đợi. */
internal fun Connection.settleAbsences(nowMillis: Long = System.currentTimeMillis()) {
    val overdue = "absent_until IS NOT NULL AND absent_until <= ? AND status = 'DA_CHECK_IN'"
    if (select("SELECT id FROM dbo.appointments WHERE $overdue", nowMillis) { it.getLong(1) }.isEmpty()) return
    lockCheckInQueue()
    select("SELECT id, doctor_id, appointment_time FROM dbo.appointments WHERE $overdue ORDER BY absent_until", nowMillis) {
        Triple(it.getLong(1), it.getLong(2), it.getTimestamp(3).toLocalDateTime().toLocalDate())
    }.forEach { (id, doctorId, day) ->
        val waiting = select(
            """
            SELECT id, queue_number, COALESCE(queue_order, queue_number) FROM dbo.appointments
            WHERE doctor_id = ? AND appointment_time >= ? AND appointment_time < ?
              AND status = 'DA_CHECK_IN' AND queue_number IS NOT NULL
            """.trimIndent(), doctorId, day.atStartOfDay(), day.plusDays(1).atStartOfDay()
        ) { CareRules.Slot(it.getLong(1), it.getInt(2), it.getDouble(3)) }
        val order = CareRules.pushBack(waiting, id)
        if (order == null) execute("UPDATE dbo.appointments SET absent_until = NULL WHERE id = ?", id)
        else execute("UPDATE dbo.appointments SET absent_until = NULL, queue_order = ?, skip_count = skip_count + 1 WHERE id = ?", order, id)
    }
}

/** Lưu phiếu khám. Hoàn tất thì đóng lượt khám, chốt giờ kê đơn và tạo viện phí trong cùng giao dịch. */
internal fun Connection.saveEncounter(
    patientId: Long, accountId: Long, request: EncounterRequest, complete: Boolean, notifications: NotificationService
): EncounterDto {
    val doctorId = requireDoctor(accountId)
    val diagnosis = request.diagnosis?.trim().orEmpty()
    if (complete && diagnosis.isEmpty()) fail(HttpStatusCode.BadRequest, "Cần nhập chẩn đoán trước khi hoàn tất khám.")
    if (diagnosis.length > 2000 || (request.notes?.length ?: 0) > 5000 || (request.symptoms?.length ?: 0) > 5000) {
        fail(HttpStatusCode.BadRequest, "Nội dung phiếu khám quá dài.")
    }
    request.appointmentId?.let { visit ->
        select(
            "SELECT 1 FROM dbo.appointments WHERE id = ? AND patient_id = ? AND doctor_id = ? AND status <> 'DA_HUY'",
            visit, patientId, doctorId
        ) { true }.firstOrNull() ?: fail(HttpStatusCode.NotFound, "Lịch khám không thuộc bệnh nhân hoặc bác sĩ này.")
    }
    val found = select(
        "SELECT id, status, appointment_id FROM dbo.encounters WHERE ${if (request.encounterId != null) "id" else "appointment_id"} = ? AND patient_id = ? AND doctor_id = ?",
        request.encounterId ?: request.appointmentId ?: -1L, patientId, doctorId
    ) { Triple(it.getLong(1), it.getString(2), it.optionalLong("appointment_id")) }.firstOrNull()
    if (request.encounterId != null && found == null) fail(HttpStatusCode.NotFound, "Không tìm thấy phiếu khám của bạn.")
    val wasCompleted = found?.second == "COMPLETED"
    val status = if (complete || wasCompleted) "COMPLETED" else "DRAFT"
    val now = clinicNow()
    val visitId = found?.third ?: request.appointmentId?.takeIf { visit ->
        select("SELECT 1 FROM dbo.encounters WHERE appointment_id = ? AND id <> ?", visit, found?.first ?: -1L) { true }.isEmpty()
    }
    fun String?.clean() = this?.trim()?.ifEmpty { null }
    val id = found?.first ?: generatedId(
        """
        INSERT INTO dbo.encounters(encounter_code, patient_id, doctor_id, encounter_time, status, encounter_type)
        VALUES (?, ?, ?, ?, 'DRAFT', ?)
        """.trimIndent()
    ) {
        it.setString(1, newCode("ENC")); it.setLong(2, patientId); it.setLong(3, doctorId)
        it.setTimestamp(4, Timestamp.valueOf(now)); it.setString(5, request.encounterType.name)
    }
    prepareStatement(
        """
        UPDATE dbo.encounters SET diagnosis = ?, notes = ?, symptoms = ?, vital_signs = COALESCE(?, vital_signs),
            status = ?, encounter_type = ?, updated_at = ?, completed_at = COALESCE(completed_at, ?), appointment_id = ?
        WHERE id = ?
        """.trimIndent()
    ).use {
        it.setString(1, diagnosis.ifEmpty { null }); it.setString(2, request.notes.clean())
        it.setString(3, request.symptoms.clean()); it.setString(4, request.vitalSigns.clean())
        it.setString(5, status); it.setString(6, request.encounterType.name); it.setTimestamp(7, Timestamp.valueOf(now))
        it.setTimestamp(8, if (status == "COMPLETED") Timestamp.valueOf(now) else null)
        if (visitId == null) it.setNull(9, java.sql.Types.BIGINT) else it.setLong(9, visitId)
        it.setLong(10, id); it.executeUpdate()
    }
    if (complete) {
        if (visitId != null) execute(
            "UPDATE dbo.appointments SET status = 'HOAN_THANH', absent_until = NULL WHERE id = ? AND status IN ('DA_CHECK_IN', 'DANG_KHAM')",
            visitId
        )
        execute(
            "UPDATE dbo.prescriptions SET prescribed_at = COALESCE(prescribed_at, ?), start_date = COALESCE(start_date, ?) WHERE encounter_id = ?",
            now, now.toLocalDate(), id
        )
        syncCharges(id)
        if (!wasCompleted) notifications.enqueueConsultationResult(this, patientId, id)
    }
    audit(accountId, if (complete) "COMPLETE_ENCOUNTER" else "SAVE_ENCOUNTER_DRAFT", "ENCOUNTER", id, "Phiếu khám BN #$patientId")
    return select("SELECT * FROM dbo.encounters WHERE id = ?", id) { it.encounter() }.first()
}

/** Phiếu khám đang mở để gắn đơn thuốc; chưa có thì tạo bản nháp của đúng bác sĩ này. */
internal fun Connection.openEncounter(
    patientId: Long, accountId: Long, appointmentId: Long?, notifications: NotificationService
): Long {
    val doctorId = requireDoctor(accountId)
    val mine = select(
        "SELECT * FROM dbo.encounters WHERE patient_id = ? AND doctor_id = ? ORDER BY encounter_time DESC, id DESC", patientId, doctorId
    ) { it.encounter() }
    val today = clinicNow().toLocalDate().toString()
    return (mine.firstOrNull { appointmentId != null && it.appointmentId == appointmentId }
        ?: mine.firstOrNull { it.status == "DRAFT" && (it.appointmentId == null || appointmentId == null) }
        ?: mine.firstOrNull { appointmentId == null && it.time.startsWith(today) }
        ?: saveEncounter(patientId, accountId, EncounterRequest(appointmentId = appointmentId), complete = false, notifications)).id
}

/** Viện phí của phiếu đã hoàn tất. Mã khoản cố định nên gọi lại không bị nhân đôi. */
internal fun Connection.syncCharges(encounterId: Long) {
    data class Visit(val patientId: Long, val day: LocalDate, val appointmentId: Long?, val useInsurance: Boolean)
    val visit = select(
        """
        SELECT e.patient_id, e.encounter_time, e.appointment_id, COALESCE(a.use_insurance, 0) AS use_insurance
        FROM dbo.encounters e LEFT JOIN dbo.appointments a ON a.id = e.appointment_id
        WHERE e.id = ? AND e.status = 'COMPLETED'
        """.trimIndent(), encounterId
    ) {
        Visit(it.getLong(1), it.getTimestamp(2).toLocalDateTime().toLocalDate(), it.optionalLong("appointment_id"), it.getInt("use_insurance") == 1)
    }.firstOrNull() ?: return
    val coverage = if (!visit.useInsurance) 0 else select(
        "SELECT card_number, valid_from, valid_until FROM dbo.health_insurance WHERE patient_id = ?", visit.patientId
    ) {
        CareRules.coveragePercent(it.getString(1), it.getDate(2)?.toLocalDate(), it.getDate(3)?.toLocalDate(), visit.day)
    }.firstOrNull() ?: 0
    fun add(code: String, description: String, amount: Int) {
        if (select("SELECT 1 FROM dbo.charges WHERE charge_code = ?", code) { true }.isNotEmpty()) return
        execute(
            """
            INSERT INTO dbo.charges(charge_code, encounter_id, patient_id, description, amount_minor, insurance_minor, status, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            code, encounterId, visit.patientId, description, amount, (amount.toLong() * coverage / 100).toInt(), CareRules.UNPAID, clinicNow()
        )
    }
    if (visit.appointmentId != null) add("CH-E$encounterId", "Tiền khám", CareRules.EXAM_FEE_VND)
    select("SELECT id, order_type, description FROM dbo.orders WHERE encounter_id = ? AND status <> 'DA_HUY'", encounterId) {
        Triple(it.getLong(1), it.getString(2), it.getString(3))
    }.forEach { (id, type, name) -> add("CH-O$id", name, CareRules.orderPrice(type, name)) }
}

private const val ELIGIBLE = """p.account_id = ? AND a.status = 'HOAN_THANH' AND a.checked_in_at IS NOT NULL
    AND NOT EXISTS (SELECT 1 FROM dbo.doctor_reviews r WHERE r.appointment_id = a.id)"""

private fun Connection.reviews(where: String, vararg args: Any?): List<ReviewDto> {
    val attachments = select(
        """
        SELECT m.review_id, f.id, f.mime FROM dbo.review_media m JOIN dbo.media_files f ON f.id = m.media_id
        JOIN dbo.doctor_reviews r ON r.id = m.review_id JOIN dbo.patients p ON p.id = r.patient_id WHERE $where ORDER BY f.id
        """.trimIndent(), *args
    ) { it.getLong(1) to MediaDto(it.getLong(2), it.getString(3)) }.groupBy({ it.first }, { it.second })
    return select(
        """
        SELECT r.*, a.appointment_code, d.full_name AS doctor_name, p.full_name AS patient_name
        FROM dbo.doctor_reviews r JOIN dbo.appointments a ON a.id = r.appointment_id
        JOIN dbo.doctors d ON d.id = r.doctor_id JOIN dbo.patients p ON p.id = r.patient_id
        WHERE $where ORDER BY r.id DESC
        """.trimIndent(), *args
    ) {
        ReviewDto(
            id = it.getLong("id"), appointmentId = it.getLong("appointment_id"), appointmentCode = it.getString("appointment_code"),
            doctorId = it.getLong("doctor_id"), doctorName = it.getString("doctor_name"), patientName = it.getString("patient_name"),
            rating = it.getInt("rating"), reasons = it.optionalString("reasons")?.split("|").orEmpty(),
            comment = it.optionalString("comment"), isComplaint = it.getInt("is_complaint") == 1, status = it.getString("status"),
            rejectReason = it.optionalString("reject_reason"), createdAt = it.isoDateTime("created_at").orEmpty(),
            media = attachments[it.getLong("id")].orEmpty()
        )
    }
}

internal fun Route.careRoutes(database: Database, notifications: NotificationService) {
    put("/appointments/{appointmentId}/absent") {
        if (!call.requireRole("DOCTOR")) return@put
        val id = call.id("appointmentId")
        val until = System.currentTimeMillis() + CareRules.ABSENT_MINUTES * 60_000L
        val room = database.transaction { c ->
            c.lockCheckInQueue()
            val updated = c.execute(
                """
                UPDATE dbo.appointments SET status = 'DA_CHECK_IN', absent_until = ?
                WHERE id = ? AND doctor_id = ? AND status IN ('DA_CHECK_IN', 'DANG_KHAM') AND absent_until IS NULL
                """.trimIndent(), until, id, c.requireDoctor(call.accountId())
            )
            if (updated != 1) fail(HttpStatusCode.Conflict, "Lượt khám vừa đổi trạng thái. Vui lòng tải lại hàng đợi.")
            c.audit(call.accountId(), "MARK_ABSENT", "APPOINTMENT", id, "Báo vắng mặt")
            c.select("SELECT room_name FROM dbo.appointments WHERE id = ?", id) { it.getString(1) }.first()
        }
        notifications.sendQueueAbsence(id, until, room ?: "phòng khám")
        call.respond(mapOf("data" to mapOf("absent_until" to until)))
    }

    put("/appointments/{appointmentId}/returned") {
        if (!call.requireRole("PATIENT")) return@put
        val id = call.id("appointmentId")
        val updated = database.transaction { c ->
            c.settleAbsences()
            c.execute(
                """
                UPDATE dbo.appointments SET absent_until = NULL WHERE id = ? AND status = 'DA_CHECK_IN' AND absent_until IS NOT NULL
                  AND patient_id IN (SELECT id FROM dbo.patients WHERE account_id = ?)
                """.trimIndent(), id, call.accountId()
            )
        }
        if (updated != 1) fail(HttpStatusCode.Conflict, "Đã quá giờ quay lại, lượt của bạn vừa được lùi xuống.")
        call.respond(mapOf("data" to mapOf("returned" to true)))
    }

    get("/appointments/{appointmentId}/queue") {
        if (!call.requireRole("PATIENT")) return@get
        val id = call.id("appointmentId")
        val queue = database.transaction { c ->
            c.settleAbsences()
            val mine = c.select(
                """
                SELECT $APPOINTMENT_COLUMNS_A FROM dbo.appointments a JOIN dbo.patients p ON p.id = a.patient_id
                WHERE a.id = ? AND p.account_id = ?
                """.trimIndent(), id, call.accountId()
            ) { it.appointment() }.firstOrNull() ?: fail(HttpStatusCode.NotFound, "Không tìm thấy lịch khám.")
            val day = LocalDateTime.parse(mine.time).toLocalDate()
            // Không trả tên hay mã của bệnh nhân khác.
            val spots = c.select(
                """
                SELECT id, queue_number, status, absent_until FROM dbo.appointments
                WHERE doctor_id = ? AND appointment_time >= ? AND appointment_time < ? AND queue_number IS NOT NULL
                  AND status IN ('DA_CHECK_IN', 'DANG_KHAM', 'HOAN_THANH')
                ORDER BY CASE status WHEN 'HOAN_THANH' THEN 0 WHEN 'DANG_KHAM' THEN 1 ELSE 2 END,
                         COALESCE(queue_order, queue_number), queue_number
                """.trimIndent(), mine.doctorId, day.atStartOfDay(), day.plusDays(1).atStartOfDay()
            ) { QueueSpotDto(it.getInt(2), it.getString(3), it.getLong(1) == id, it.optionalLong("absent_until") != null) }
            QueueDto(mine.roomName ?: "Phòng khám 204", mine.absentUntil, spots)
        }
        call.respond(mapOf("data" to queue))
    }

    post("/media") {
        if (!call.requireRole("PATIENT", "DOCTOR")) return@post
        val mime = call.request.contentType().withoutParameters().toString().lowercase()
        val limit = MediaCheck.limit(mime) ?: fail(HttpStatusCode.UnsupportedMediaType, "Chỉ nhận ảnh JPG, PNG, WEBP hoặc video MP4, 3GP.")
        if ((call.request.contentLength() ?: 0) > limit) fail(HttpStatusCode.PayloadTooLarge, "Tệp vượt quá dung lượng cho phép.")
        val id = withContext(Dispatchers.IO) {
            val bytes = call.receiveStream().use { it.readNBytes(limit + 1) }
            MediaCheck.error(mime, bytes)?.let { fail(HttpStatusCode.BadRequest, it) }
            database.transaction { c ->
                // Tệp tải lên rồi bỏ dở quá một ngày thì dọn, tránh đầy cơ sở dữ liệu.
                c.execute(
                    """
                    DELETE FROM dbo.media_files WHERE owner_account_id = ? AND created_at < ?
                      AND NOT EXISTS (SELECT 1 FROM dbo.review_media m WHERE m.media_id = dbo.media_files.id)
                      AND NOT EXISTS (SELECT 1 FROM dbo.results r WHERE r.image_ref = CONCAT('media:', dbo.media_files.id))
                    """.trimIndent(), call.accountId(), clinicNow().minusDays(1)
                )
                c.generatedId("INSERT INTO dbo.media_files(owner_account_id, mime, content, created_at) VALUES (?, ?, ?, ?)") {
                    it.setLong(1, call.accountId()); it.setString(2, mime); it.setBytes(3, bytes)
                    it.setTimestamp(4, Timestamp.valueOf(clinicNow()))
                }
            }
        }
        call.respond(HttpStatusCode.Created, mapOf("data" to MediaDto(id, mime)))
    }

    get("/media/{mediaId}") {
        if (!call.requireRole("PATIENT", "DOCTOR", "ADMIN")) return@get
        val id = call.id("mediaId")
        val role = call.role()
        val file = withContext(Dispatchers.IO) {
            database.query { c ->
                c.select(
                    """
                    SELECT f.mime, f.content FROM dbo.media_files f WHERE f.id = ? AND (
                        f.owner_account_id = ?
                        OR EXISTS (SELECT 1 FROM dbo.review_media m JOIN dbo.doctor_reviews r ON r.id = m.review_id
                                   WHERE m.media_id = f.id AND (r.status = 'APPROVED' OR ? = 'ADMIN'))
                        OR EXISTS (SELECT 1 FROM dbo.results x JOIN dbo.patients p ON p.id = x.patient_id
                                   WHERE x.image_ref = CONCAT('media:', f.id) AND (p.account_id = ? OR ? IN ('DOCTOR', 'ADMIN'))))
                    """.trimIndent(), id, call.accountId(), role, call.accountId(), role
                ) { it.getString(1) to it.getBytes(2) }.firstOrNull()
            }
        } ?: fail(HttpStatusCode.NotFound, "Không tìm thấy tệp.")
        call.response.header("X-Content-Type-Options", "nosniff")
        call.response.header(HttpHeaders.CacheControl, "private, no-store")
        call.respondBytes(file.second, ContentType.parse(file.first))
    }

    post("/appointments/{appointmentId}/review") {
        if (!call.requireRole("PATIENT")) return@post
        val id = call.id("appointmentId")
        val request = call.receive<ReviewRequest>()
        val reasons = request.reasons.filter { it in CareRules.lowRatingReasons }.distinct()
        val comment = request.comment.trim()
        val mediaIds = request.mediaIds.distinct()
        CareRules.reviewError(request.rating, reasons, comment, mediaIds.size)?.let { fail(HttpStatusCode.BadRequest, it) }
        val status = if (request.rating <= 2 || request.isComplaint) "PENDING" else "APPROVED"
        val reviewId = try {
            database.transaction { c ->
                val visit = c.select(
                    "SELECT a.patient_id, a.doctor_id FROM dbo.appointments a JOIN dbo.patients p ON p.id = a.patient_id WHERE $ELIGIBLE AND a.id = ?",
                    call.accountId(), id
                ) { it.getLong(1) to it.getLong(2) }.firstOrNull()
                    ?: fail(HttpStatusCode.Conflict, "Chỉ đánh giá được lịch đã check-in và khám xong, mỗi lịch một lần.")
                val newId = c.generatedId(
                    """
                    INSERT INTO dbo.doctor_reviews
                        (appointment_id, patient_id, doctor_id, rating, reasons, comment, is_complaint, status, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent()
                ) {
                    it.setLong(1, id); it.setLong(2, visit.first); it.setLong(3, visit.second); it.setInt(4, request.rating)
                    it.setString(5, reasons.joinToString("|").ifEmpty { null }); it.setString(6, comment.ifEmpty { null })
                    it.setInt(7, if (request.isComplaint) 1 else 0); it.setString(8, status)
                    it.setTimestamp(9, Timestamp.valueOf(clinicNow()))
                }
                mediaIds.forEach { mediaId ->
                    c.select("SELECT 1 FROM dbo.media_files WHERE id = ? AND owner_account_id = ?", mediaId, call.accountId()) { true }
                        .firstOrNull() ?: fail(HttpStatusCode.BadRequest, "Tệp đính kèm không hợp lệ. Hãy chọn lại.")
                    c.execute("INSERT INTO dbo.review_media(review_id, media_id) VALUES (?, ?)", newId, mediaId)
                }
                c.audit(call.accountId(), "SUBMIT_REVIEW", "REVIEW", newId, "Đánh giá ${request.rating} sao")
                newId
            }
        } catch (error: SQLException) {
            if (error.sqlState?.startsWith("23") == true) fail(HttpStatusCode.Conflict, "Lịch khám này đã được đánh giá.")
            throw error
        }
        call.respond(HttpStatusCode.Created, mapOf("data" to mapOf("id" to reviewId)))
    }

    get("/reviews/eligible") {
        if (!call.requireRole("PATIENT")) return@get
        val ids = database.query { c ->
            c.select("SELECT a.id FROM dbo.appointments a JOIN dbo.patients p ON p.id = a.patient_id WHERE $ELIGIBLE", call.accountId()) {
                it.getLong(1)
            }
        }
        call.respond(mapOf("items" to ids))
    }

    get("/reviews/mine") {
        if (!call.requireRole("PATIENT")) return@get
        call.respond(mapOf("items" to database.query { it.reviews("p.account_id = ?", call.accountId()) }))
    }

    get("/doctors/ratings") {
        val ratings = database.query { c ->
            c.select(
                "SELECT doctor_id, AVG(CAST(rating AS FLOAT)), COUNT(*) FROM dbo.doctor_reviews WHERE status = 'APPROVED' GROUP BY doctor_id"
            ) { DoctorRatingDto(it.getLong(1), it.getDouble(2), it.getInt(3)) }
        }
        call.respond(mapOf("items" to ratings))
    }

    get("/doctors/{doctorId}/reviews") {
        val id = call.id("doctorId")
        val items = database.query { it.reviews("r.status = 'APPROVED' AND r.doctor_id = ?", id) }
            .map { it.copy(patientName = CareRules.shortName(it.patientName)) }
        call.respond(mapOf("items" to items))
    }

    get("/admin/reviews") {
        if (!call.requireRole("ADMIN")) return@get
        val status = call.request.queryParameters["status"]?.uppercase() ?: "PENDING"
        call.respond(mapOf("items" to database.query { it.reviews("r.status = ?", status) }))
    }

    put("/admin/reviews/{reviewId}") {
        if (!call.requireRole("ADMIN")) return@put
        val id = call.id("reviewId")
        val request = call.receive<ReviewDecisionRequest>()
        val reason = request.rejectReason?.trim().orEmpty()
        if (request.status !in setOf("APPROVED", "REJECTED")) fail(HttpStatusCode.BadRequest, "Trạng thái duyệt không hợp lệ.")
        if (request.status == "REJECTED" && reason.length !in 1..500) fail(HttpStatusCode.BadRequest, "Hãy nhập lý do từ chối, tối đa 500 ký tự.")
        database.transaction { c ->
            val updated = c.prepareStatement(
                """
                UPDATE dbo.doctor_reviews SET status = ?, reject_reason = ?, moderated_by = ?, moderated_at = ?
                WHERE id = ? AND status = 'PENDING'
                """.trimIndent()
            ).use {
                it.setString(1, request.status); it.setString(2, reason.takeIf { request.status == "REJECTED" })
                it.setLong(3, call.accountId()); it.setTimestamp(4, Timestamp.valueOf(clinicNow())); it.setLong(5, id)
                it.executeUpdate()
            }
            if (updated != 1) fail(HttpStatusCode.Conflict, "Đánh giá này đã được xử lý trước đó.")
            c.audit(call.accountId(), "MODERATE_REVIEW", "REVIEW", id, if (request.status == "APPROVED") "Duyệt" else "Từ chối: $reason")
        }
        call.respond(mapOf("data" to mapOf("status" to request.status)))
    }

    get("/admin/charges") {
        if (!call.requireRole("ADMIN")) return@get
        val items = database.query { c ->
            c.select(
                "SELECT c.*, p.full_name AS patient_name FROM dbo.charges c JOIN dbo.patients p ON p.id = c.patient_id ORDER BY c.id DESC"
            ) { it.charge() }
        }
        call.respond(mapOf("items" to items))
    }

    put("/admin/charges/{chargeId}/pay") {
        if (!call.requireRole("ADMIN")) return@put
        val id = call.id("chargeId")
        database.transaction { c ->
            val updated = c.execute(
                "UPDATE dbo.charges SET status = ?, paid_at = ? WHERE id = ? AND status = ?", CareRules.PAID, clinicNow(), id, CareRules.UNPAID
            )
            if (updated != 1) fail(HttpStatusCode.Conflict, "Khoản này vừa được xử lý. Hãy tải lại.")
            c.audit(call.accountId(), "CONFIRM_PAYMENT", "CHARGE", id, "Xác nhận đã thu")
        }
        call.respond(mapOf("data" to mapOf("paid" to true)))
    }
}
