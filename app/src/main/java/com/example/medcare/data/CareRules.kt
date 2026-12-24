package com.example.medcare.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Quy tắc cho đơn thuốc, X-quang, hàng đợi, đánh giá và viện phí. Không phụ thuộc Android. */

enum class MedicationPhase(val label: String) {
    UPCOMING("Sắp uống"), ACTIVE("Đang dùng"), FINISHED("Đã xong"), AS_NEEDED("Dùng khi cần")
}

object PrescriptionSchedule {
    private val dayCount = Regex("""(\d{1,3})\s*ngày""", RegexOption.IGNORE_CASE)


    /** Đọc số ngày từ đơn cũ, ví dụ "1 viên x 2 lần/ngày x 5 ngày" cho ra 5. */
    fun parseDays(vararg texts: String?): Int? = texts.filterNotNull().firstNotNullOfOrNull { text ->
        dayCount.findAll(text)

            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .lastOrNull { it in 1..365 }
    }

    fun endDate(start: LocalDate, days: Int): LocalDate = start.plusDays(days - 1L)

    fun phase(start: LocalDate?, days: Int?, today: LocalDate): MedicationPhase = when {
        start != null && today.isBefore(start) -> MedicationPhase.UPCOMING
        days == null || start == null -> MedicationPhase.AS_NEEDED
        today.isAfter(endDate(start, days)) -> MedicationPhase.FINISHED
        else -> MedicationPhase.ACTIVE
    }

    /** Ngày uống thứ mấy, tính từ 1. */
    fun dayIndex(start: LocalDate, days: Int, today: LocalDate): Int =
        (ChronoUnit.DAYS.between(start, today).toInt() + 1).coerceIn(0, days)
}

/** Gợi ý chụp X-quang ngực theo lời khai. Bác sĩ luôn là người quyết định chỉ định. */
object XrayAdvisor {
    const val ORDER_NAME = "X-quang ngực thẳng"
    private val signs = listOf(
        "ho", "đau ngực", "tức ngực", "khó thở", "khò khè", "đờm", "ho ra máu", "viêm phổi", "lao phổi",
        "chấn thương ngực", "đau khi hít sâu"
    )

    fun matchedSigns(symptoms: String): List<String> {
        val text = symptoms.lowercase()
        return signs.filter { SymptomGuide.mentions(text, it) }
    }

    fun isSuggested(symptoms: String): Boolean = matchedSigns(symptoms).isNotEmpty()

    fun isXray(description: String): Boolean =
        description.lowercase().let { it.contains("x-quang") || it.contains("x quang") || it.contains("xquang") }
}

data class QueueSlot(val appointmentId: Long, val number: Int, val order: Double)

object QueueRules {
    const val ABSENT_MINUTES = 10
    const val PUSH_BACK_STEPS = 2

    /**
     * Vị trí mới khi lùi [steps] người. Số thứ tự in trên phiếu không đổi, chỉ đổi thứ tự gọi.
     * Trả về null khi phía sau không còn ai, tức là không cần lùi.
     */
    fun pushBack(waiting: List<QueueSlot>, appointmentId: Long, steps: Int = PUSH_BACK_STEPS): Double? {
        val sorted = waiting.sortedWith(compareBy<QueueSlot> { it.order }.thenBy { it.number })
        val index = sorted.indexOfFirst { it.appointmentId == appointmentId }
        if (index < 0 || index == sorted.lastIndex) return null
        val target = minOf(index + steps, sorted.lastIndex)
        val next = sorted.getOrNull(target + 1)
        return if (next == null) sorted[target].order + 1.0 else (sorted[target].order + next.order) / 2.0
    }

    fun remainingSeconds(absentUntilMillis: Long, nowMillis: Long): Long =
        ((absentUntilMillis - nowMillis + 999) / 1000).coerceAtLeast(0)
}

enum class ReviewStatus(val code: String, val label: String) {
    PENDING("PENDING", "Chờ duyệt"), APPROVED("APPROVED", "Đã duyệt"), REJECTED("REJECTED", "Bị từ chối");

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: PENDING
    }
}

object ReviewRules {
    const val MAX_IMAGE_BYTES = 5L * 1024 * 1024
    const val MAX_VIDEO_BYTES = 20L * 1024 * 1024
    const val MAX_VIDEO_MILLIS = 30_000L
    const val MAX_FILES = 5
    const val MAX_COMMENT = 1000
    val LOW_RATING_REASONS = listOf(
        "Thái độ chưa tốt", "Chờ quá lâu", "Tư vấn sơ sài", "Khám không kỹ", "Chi phí không rõ ràng", "Lý do khác"
    )
    private val imageTypes = mapOf("image/jpeg" to "jpg", "image/png" to "png", "image/webp" to "webp")
    private val videoTypes = mapOf("video/mp4" to "mp4", "video/3gpp" to "3gp")

    fun extension(mime: String): String? = imageTypes[mime.lowercase()] ?: videoTypes[mime.lowercase()]
    fun isVideo(mime: String): Boolean = mime.lowercase() in videoTypes

    fun mediaError(mime: String?, sizeBytes: Long, durationMillis: Long?): String? = when {
        mime == null || extension(mime) == null -> "Chỉ nhận ảnh JPG, PNG, WEBP hoặc video MP4, 3GP."
        sizeBytes <= 0 -> "Tệp trống hoặc không đọc được."
        !isVideo(mime) && sizeBytes > MAX_IMAGE_BYTES -> "Ảnh vượt quá 5 MB. Hãy chọn ảnh nhỏ hơn."
        isVideo(mime) && sizeBytes > MAX_VIDEO_BYTES -> "Video vượt quá 20 MB. Hãy cắt ngắn rồi thử lại."
        isVideo(mime) && durationMillis == null -> "Không đọc được thời lượng video."
        isVideo(mime) && durationMillis!! > MAX_VIDEO_MILLIS + 500 -> "Video dài quá 30 giây. Hãy cắt ngắn rồi thử lại."
        else -> null
    }

    fun needsEvidence(rating: Int): Boolean = rating in 1..2

    fun submitError(rating: Int, reasons: List<String>, comment: String, mediaCount: Int): String? = when {
        rating !in 1..5 -> "Hãy chọn số sao."
        comment.length > MAX_COMMENT -> "Nhận xét tối đa $MAX_COMMENT ký tự."
        mediaCount > MAX_FILES -> "Tối đa $MAX_FILES ảnh hoặc video."
        needsEvidence(rating) && reasons.none { it in LOW_RATING_REASONS } -> "Đánh giá 1-2 sao cần chọn ít nhất một lý do."
        needsEvidence(rating) && mediaCount == 0 -> "Đánh giá 1-2 sao cần ít nhất 1 ảnh hoặc video làm bằng chứng."
        else -> null
    }

    fun initialStatus(rating: Int, isComplaint: Boolean): ReviewStatus =
        if (needsEvidence(rating) || isComplaint) ReviewStatus.PENDING else ReviewStatus.APPROVED
}

data class ChargeSplit(val total: Int, val insurance: Int) {
    val patient: Int get() = total - insurance
}

object BillingRules {
    const val PAID = "DA_THANH_TOAN"
    const val UNPAID = "CHUA_THANH_TOAN"

    fun split(total: Int, coveragePercent: Int): ChargeSplit =
        ChargeSplit(total, (total.toLong() * coveragePercent.coerceIn(0, 100) / 100).toInt())

    /** Bảng giá theo danh mục dịch vụ mẫu của phòng khám. */
    fun orderPrice(orderType: String, description: String): Int = when {
        XrayAdvisor.isXray(description) -> 200_000
        description.contains("siêu âm", ignoreCase = true) -> 250_000
        orderType == "THAM_DO_CHUC_NANG" -> 100_000
        orderType == "CHAN_DOAN_HINH_ANH" -> 250_000
        else -> 150_000
    }

    /** Thẻ phải còn hạn vào ngày khám [visitDay]. */
    fun coverage(useInsurance: Boolean, card: HealthInsurance?, visitDay: LocalDate): Int {
        if (!useInsurance || card == null) return 0
        val from = ClinicSchedule.parse(card.validFrom)?.date
        val until = ClinicSchedule.parse(card.validUntil)?.date
        if (from != null && visitDay.isBefore(from) || until != null && visitDay.isAfter(until)) return 0
        return InsuranceBenefit.coveragePercent(card.cardNumber)
    }
}

enum class RevenuePeriod(val label: String) { MONTH("Tháng"), QUARTER("Quý"), YEAR("Năm") }

data class RevenueRow(val paidOn: LocalDate, val patientMinor: Long, val insuranceMinor: Long)

data class RevenueBucket(val label: String, val patientMinor: Long, val insuranceMinor: Long) {
    val total: Long get() = patientMinor + insuranceMinor
}

object RevenueReport {
    /** Khoảng thời gian của kỳ chứa [anchor], gồm cả ngày cuối. */
    fun range(period: RevenuePeriod, anchor: LocalDate): Pair<LocalDate, LocalDate> = when (period) {
        RevenuePeriod.MONTH -> anchor.withDayOfMonth(1).let { it to it.plusMonths(1).minusDays(1) }
        RevenuePeriod.QUARTER -> LocalDate.of(anchor.year, (anchor.monthValue - 1) / 3 * 3 + 1, 1)
            .let { it to it.plusMonths(3).minusDays(1) }
        RevenuePeriod.YEAR -> LocalDate.of(anchor.year, 1, 1) to LocalDate.of(anchor.year, 12, 31)
    }

    fun shift(period: RevenuePeriod, anchor: LocalDate, by: Long): LocalDate = when (period) {
        RevenuePeriod.MONTH -> anchor.plusMonths(by)
        RevenuePeriod.QUARTER -> anchor.plusMonths(3 * by)
        RevenuePeriod.YEAR -> anchor.plusYears(by)
    }

    fun title(period: RevenuePeriod, anchor: LocalDate): String = when (period) {
        RevenuePeriod.MONTH -> "Tháng ${anchor.monthValue}/${anchor.year}"
        RevenuePeriod.QUARTER -> "Quý ${(anchor.monthValue - 1) / 3 + 1}/${anchor.year}"
        RevenuePeriod.YEAR -> "Năm ${anchor.year}"
    }

    /** Tháng chia theo tuần, quý và năm chia theo tháng. */
    fun buckets(period: RevenuePeriod, anchor: LocalDate, rows: List<RevenueRow>): List<RevenueBucket> {
        val (from, until) = range(period, anchor)
        val inRange = rows.filter { !it.paidOn.isBefore(from) && !it.paidOn.isAfter(until) }
        fun bucket(label: String, items: List<RevenueRow>) =
            RevenueBucket(label, items.sumOf { it.patientMinor }, items.sumOf { it.insuranceMinor })
        if (period == RevenuePeriod.MONTH) {
            return (1..until.dayOfMonth step 7).map { first ->
                // Ngày 29-31 gộp thành cột cuối.
                val last = minOf(first + 6, until.dayOfMonth)
                bucket(if (first == last) "$first" else "$first-$last", inRange.filter { it.paidOn.dayOfMonth in first..last })
            }
        }
        return generateSequence(from) { it.plusMonths(1) }.takeWhile { !it.isAfter(until) }
            .map { month -> bucket("T${month.monthValue}", inRange.filter { it.paidOn.monthValue == month.monthValue }) }
            .toList()
    }
}
