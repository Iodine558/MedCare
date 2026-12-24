package com.example.medcare.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

sealed interface ReviewResult {
    data class Success(val message: String) : ReviewResult
    data class Error(val message: String) : ReviewResult
}

/** Đánh giá bác sĩ: chỉ người đã khám xong và đã check-in, mỗi lịch một lần, đánh giá thấp phải qua duyệt. */
class ReviewRepository(
    context: Context,
    private val repository: MedCareRepository,
    private val database: MedCareDatabase = MedCareDatabase.getInstance(context.applicationContext)
) {
    val media = MediaVault(context) { repository.remoteClient }

    /** Lịch của bệnh nhân này đủ điều kiện đánh giá: đã hoàn thành, đã check-in và chưa đánh giá. */
    fun reviewableAppointmentIds(accountId: Long): Set<Long> {
        repository.remoteClient?.let { client ->
            val items = runBlocking { client.fetchJsonArray("/reviews/eligible") }
            return (0 until items.length()).map { items.getLong(it) }.toSet()
        }
        return buildSet {
            database.readableDatabase.rawQuery(
                "SELECT a.id FROM appointments a WHERE $ELIGIBLE", arrayOf(accountId.toString())
            ).use { while (it.moveToNext()) add(it.getLong(0)) }
        }
    }

    fun submit(
        accountId: Long,
        appointmentId: Long,
        rating: Int,
        reasons: List<String>,
        comment: String,
        isComplaint: Boolean,
        attachments: List<ReviewMedia>
    ): ReviewResult {
        val cleanReasons = reasons.filter { it in ReviewRules.LOW_RATING_REASONS }.distinct()
        ReviewRules.submitError(rating, cleanReasons, comment.trim(), attachments.size)?.let { return ReviewResult.Error(it) }
        val status = ReviewRules.initialStatus(rating, isComplaint)
        val done = ReviewResult.Success(
            if (status == ReviewStatus.APPROVED) "Cảm ơn bạn đã đánh giá."
            else "Đã gửi. Đánh giá sẽ hiển thị sau khi quản trị viên duyệt."
        )
        repository.remoteClient?.let { client ->
            return try {
                val body = JSONObject()
                    .put("rating", rating).put("reasons", JSONArray(cleanReasons)).put("comment", comment.trim())
                    .put("is_complaint", isComplaint)
                    .put("media_ids", JSONArray(attachments.map { it.ref.removePrefix(MediaVault.REMOTE).toLong() }))
                runBlocking { client.postJsonObject("/appointments/$appointmentId/review", body) }
                done
            } catch (error: ApiException) {
                ReviewResult.Error(error.message ?: "Không gửi được đánh giá.")
            }
        }
        attachments.firstNotNullOfOrNull { media.errorFor(it) }?.let { return ReviewResult.Error(it) }
        val db = database.writableDatabase
        val visit = db.rawQuery(
            "SELECT a.patient_id, a.doctor_id, a.appointment_code FROM appointments a WHERE $ELIGIBLE AND a.id = ?",
            arrayOf(accountId.toString(), appointmentId.toString())
        ).use { if (it.moveToFirst()) Triple(it.getLong(0), it.getLong(1), it.getString(2)) else null }
            ?: return ReviewResult.Error("Chỉ đánh giá được lịch đã check-in và khám xong, mỗi lịch một lần.")
        db.beginTransaction()
        try {
            val id = db.insertOrThrow(
                "doctor_reviews", null,
                ContentValues().apply {
                    put("appointment_id", appointmentId)
                    put("patient_id", visit.first)
                    put("doctor_id", visit.second)
                    put("rating", rating)
                    put("reasons", cleanReasons.joinToString("|").ifEmpty { null })
                    put("comment", comment.trim().ifEmpty { null })
                    put("is_complaint", if (isComplaint) 1 else 0)
                    put("status", status.code)
                    put("created_at", now())
                }
            )
            attachments.forEach {
                db.insertOrThrow(
                    "review_media", null,
                    ContentValues().apply {
                        put("review_id", id)
                        put("media_ref", it.ref)
                        put("mime", it.mime)
                    }
                )
            }
            repository.audit(accountId, "SUBMIT_REVIEW", "REVIEW", id.toString(), "Đánh giá $rating sao cho lịch ${visit.third}")
            db.setTransactionSuccessful()
        } catch (_: SQLiteConstraintException) {
            return ReviewResult.Error("Lịch khám này đã được đánh giá.")
        } finally {
            db.endTransaction()
        }
        return done
    }

    /** Đánh giá của chính bệnh nhân, kể cả đang chờ duyệt hoặc bị từ chối. */
    fun getMine(accountId: Long): List<DoctorReview> =
        remoteList("/reviews/mine") ?: query("p.account_id = ?", accountId.toString())

    /** Phần công khai của bác sĩ: chỉ đánh giá đã duyệt, tên bệnh nhân được rút gọn. */
    fun getApproved(doctorId: Long): List<DoctorReview> =
        remoteList("/doctors/$doctorId/reviews")
            ?: query("r.status = 'APPROVED' AND r.doctor_id = ?", doctorId.toString())
                .map { it.copy(patientName = shortName(it.patientName)) }

    fun getForAdmin(accountId: Long, status: ReviewStatus): List<DoctorReview> {
        remoteList("/admin/reviews?status=${status.code}")?.let { return it }
        if (!repository.hasPermission(accountId, Permission.MANAGE_ACCOUNTS)) return emptyList()
        return query("r.status = ?", status.code)
    }

    /** Điểm trung bình chỉ tính đánh giá đã duyệt. */
    fun ratings(): Map<Long, RatingSummary> {
        repository.remoteClient?.let { client ->
            val items = runBlocking { client.fetchJsonArray("/doctors/ratings") }
            return (0 until items.length()).map { items.getJSONObject(it) }
                .associate { it.getLong("doctor_id") to RatingSummary(it.getDouble("average"), it.getInt("count")) }
        }
        return buildMap {
            database.readableDatabase.rawQuery(
                "SELECT doctor_id, AVG(rating), COUNT(*) FROM doctor_reviews WHERE status = 'APPROVED' GROUP BY doctor_id", null
            ).use { while (it.moveToNext()) put(it.getLong(0), RatingSummary(it.getDouble(1), it.getInt(2))) }
        }
    }

    fun moderate(accountId: Long, reviewId: Long, approve: Boolean, rejectReason: String = ""): ReviewResult {
        val reason = rejectReason.trim()
        if (!approve && reason.isEmpty()) return ReviewResult.Error("Hãy nhập lý do từ chối.")
        if (reason.length > 500) return ReviewResult.Error("Lý do tối đa 500 ký tự.")
        val status = if (approve) ReviewStatus.APPROVED else ReviewStatus.REJECTED
        val done = ReviewResult.Success(if (approve) "Đã duyệt đánh giá." else "Đã từ chối đánh giá.")
        repository.remoteClient?.let { client ->
            return try {
                val body = JSONObject().put("status", status.code).put("reject_reason", reason.ifEmpty { null } ?: JSONObject.NULL)
                runBlocking { client.putJsonObject("/admin/reviews/$reviewId", body) }
                done
            } catch (error: ApiException) {
                ReviewResult.Error(error.message ?: "Không cập nhật được đánh giá.")
            }
        }
        if (!repository.hasPermission(accountId, Permission.MANAGE_ACCOUNTS)) return ReviewResult.Error("Chỉ quản trị viên được duyệt đánh giá.")
        val updated = database.writableDatabase.update(
            "doctor_reviews",
            ContentValues().apply {
                put("status", status.code)
                put("reject_reason", reason.takeIf { !approve })
                put("moderated_at", now())
            },
            "id = ? AND status = 'PENDING'", arrayOf(reviewId.toString())
        )
        if (updated != 1) return ReviewResult.Error("Đánh giá này đã được xử lý trước đó.")
        repository.audit(accountId, "MODERATE_REVIEW", "REVIEW", reviewId.toString(), if (approve) "Duyệt" else "Từ chối: $reason")
        val patientId = database.readableDatabase.rawQuery(
            "SELECT patient_id FROM doctor_reviews WHERE id = ?", arrayOf(reviewId.toString())
        ).use { it.moveToFirst(); it.getLong(0) }
        repository.notifyPatientAbout(
            patientId, accountId,
            if (approve) "Đánh giá của bạn đã được duyệt" else "Đánh giá của bạn không được duyệt",
            if (approve) "Cảm ơn bạn. Đánh giá đã hiển thị ở trang bác sĩ." else "Lý do: $reason",
            NotificationType.REVIEW
        )
        return done
    }

    private fun remoteList(path: String): List<DoctorReview>? = repository.remoteClient?.let { client ->
        val items = runBlocking { client.fetchJsonArray(path) }
        (0 until items.length()).map { items.getJSONObject(it).toReview() }
    }

    private fun JSONObject.toReview() = DoctorReview(
        id = getLong("id"),
        appointmentId = getLong("appointment_id"),
        appointmentCode = optString("appointment_code"),
        doctorId = getLong("doctor_id"),
        doctorName = optString("doctor_name"),
        patientName = optString("patient_name"),
        rating = getInt("rating"),
        reasons = optJSONArray("reasons")?.let { list -> (0 until list.length()).map(list::getString) }.orEmpty(),
        comment = if (isNull("comment")) null else optString("comment").ifBlank { null },
        isComplaint = optBoolean("is_complaint"),
        status = ReviewStatus.fromCode(optString("status")),
        rejectReason = if (isNull("reject_reason")) null else optString("reject_reason").ifBlank { null },
        createdAt = optString("created_at"),
        media = optJSONArray("media")?.let { list ->
            (0 until list.length()).map { index ->
                list.getJSONObject(index).let { ReviewMedia("${MediaVault.REMOTE}${it.getLong("id")}", it.getString("mime")) }
            }
        }.orEmpty()
    )

    private fun query(where: String, argument: String): List<DoctorReview> {
        val db = database.readableDatabase
        val attachments = mutableMapOf<Long, MutableList<ReviewMedia>>()
        db.rawQuery("SELECT review_id, media_ref, mime FROM review_media ORDER BY id", null).use {
            while (it.moveToNext()) attachments.getOrPut(it.getLong(0)) { mutableListOf() } += ReviewMedia(it.getString(1), it.getString(2))
        }
        val list = mutableListOf<DoctorReview>()
        db.rawQuery(
            """
            SELECT r.id, r.appointment_id, a.appointment_code, r.doctor_id, d.full_name, p.full_name, r.rating,
                   r.reasons, r.comment, r.is_complaint, r.status, r.reject_reason, r.created_at
            FROM doctor_reviews r
            JOIN appointments a ON a.id = r.appointment_id
            JOIN doctors d ON d.id = r.doctor_id
            JOIN patients p ON p.id = r.patient_id
            WHERE $where ORDER BY r.id DESC
            """.trimIndent(), arrayOf(argument)
        ).use {
            while (it.moveToNext()) {
                list += DoctorReview(
                    id = it.getLong(0), appointmentId = it.getLong(1), appointmentCode = it.getString(2),
                    doctorId = it.getLong(3), doctorName = it.getString(4), patientName = it.getString(5),
                    rating = it.getInt(6), reasons = it.getString(7)?.split("|").orEmpty(), comment = it.getString(8),
                    isComplaint = it.getInt(9) == 1, status = ReviewStatus.fromCode(it.getString(10)),
                    rejectReason = it.getString(11), createdAt = it.getString(12),
                    media = attachments[it.getLong(0)].orEmpty()
                )
            }
        }
        return list
    }

    private fun now() = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString()

    companion object {
        private const val ELIGIBLE = """a.patient_id IN (SELECT id FROM patients WHERE account_id = ?)
            AND a.status = 'HOAN_THANH' AND a.checked_in_at IS NOT NULL
            AND NOT EXISTS (SELECT 1 FROM doctor_reviews r WHERE r.appointment_id = a.id)"""

        /** "Nguyễn Minh An" thành "An N." để người đọc không nhận ra danh tính đầy đủ. */
        fun shortName(name: String): String {
            val words = name.trim().split(Regex("\\s+"))
            return if (words.size < 2) name else "${words.last()} ${words.first().first()}."
        }
    }
}
