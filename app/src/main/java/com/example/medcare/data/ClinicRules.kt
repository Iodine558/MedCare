package com.example.medcare.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.UUID

/** Quy tắc nghiệp vụ dùng chung cho phía bệnh nhân và phía bác sĩ. Không phụ thuộc Android. */

/** Mã hiển thị ngắn, không trùng khi tạo nhiều bản ghi liên tiếp. */
fun newRecordCode(prefix: String): String =
    "$prefix-" + UUID.randomUUID().toString().replace("-", "").take(8).uppercase()

data class AppointmentMoment(
    val date: LocalDate,
    val start: LocalTime,
    val end: LocalTime
) {
    val dateIso: String get() = date.toString()
    val dateLabel: String get() = date.format(ClinicSchedule.DISPLAY_DATE)
    val timeRange: String get() = "${start.format(ClinicSchedule.HOUR_MINUTE)} - ${end.format(ClinicSchedule.HOUR_MINUTE)}"
}

data class SlotTemplate(val session: String, val start: LocalTime) {
    val end: LocalTime get() = start.plusMinutes(ClinicSchedule.SLOT_MINUTES)
    val timeRange: String
        get() = "${start.format(ClinicSchedule.HOUR_MINUTE)} - ${end.format(ClinicSchedule.HOUR_MINUTE)}"
}

object ClinicSchedule {
    const val SLOT_MINUTES = 30L
    const val SLOT_CAPACITY = 3
    const val DEFAULT_ROOM = "Phòng khám 204"
    const val EXAM_FEE_VND = 150_000
    const val AVERAGE_EXAM_MINUTES = 15

    /** Mỗi bác sĩ ngồi một phòng, nhờ vậy số thứ tự không lẫn giữa các bác sĩ. */
    fun roomFor(doctorId: Long): String = "Phòng khám ${203 + doctorId.coerceAtLeast(1L)}"

    val DISPLAY_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    val HOUR_MINUTE: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    private val momentPattern = Regex(
        """^(\d{4}-\d{2}-\d{2})(?:[T ](\d{2}:\d{2})(?::\d{2}(?:\.\d+)?)?(?:Z|[+-]\d{2}:?\d{2})?(?:\s*-\s*(\d{2}:\d{2}))?)?$"""
    )

    private val morning = listOf("08:00", "08:30", "09:00", "09:30", "10:00", "10:30")
    private val afternoon = listOf("13:30", "14:00", "14:30", "15:00", "15:30", "16:00")
    private val evening = listOf("17:30", "18:30", "19:30", "20:00", "20:30", "21:00")

    /** Hiểu cả hai kiểu đã từng được lưu: `2026-12-22T09:00:00` và `2026-12-22 09:00 - 09:30`. */
    fun parse(raw: String?): AppointmentMoment? {
        val match = momentPattern.matchEntire(raw?.trim().orEmpty()) ?: return null
        return try {
            val date = LocalDate.parse(match.groupValues[1])
            val start = match.groupValues[2].takeIf { it.isNotEmpty() }?.let(LocalTime::parse) ?: LocalTime.of(8, 0)
            val end = match.groupValues[3].takeIf { it.isNotEmpty() }?.let(LocalTime::parse)
                ?: start.plusMinutes(SLOT_MINUTES)
            AppointmentMoment(date, start, end)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun toStorageTime(dateIso: String, timeRange: String): String =
        "${dateIso}T${timeRange.substringBefore("-").trim()}:00"

    fun formatDateTime(raw: String?): String {
        if (raw.isNullOrBlank()) return "Chưa có"
        val moment = parse(raw) ?: return raw.replace('T', ' ')
        return "${moment.start.format(HOUR_MINUTE)}, ${moment.dateLabel}"
    }

    fun formatDate(raw: String?): String = parse(raw?.trim()?.take(10))?.dateLabel ?: raw.orEmpty()

    /** Khung giờ của ngày [date] còn có thể đặt tại thời điểm [now]; Chủ nhật chỉ khám buổi sáng. */
    fun openSlots(date: LocalDate, now: LocalDateTime): List<SlotTemplate> {
        val all = buildList {
            morning.mapTo(this) { SlotTemplate("Buổi sáng", LocalTime.parse(it)) }
            if (date.dayOfWeek != DayOfWeek.SUNDAY) {
                afternoon.mapTo(this) { SlotTemplate("Buổi chiều", LocalTime.parse(it)) }
                evening.mapTo(this) { SlotTemplate("Buổi tối", LocalTime.parse(it)) }
            }
        }
        return all.filter { LocalDateTime.of(date, it.start).isAfter(now) }
    }

    fun bookableDays(now: LocalDateTime, count: Int = 14): List<LocalDate> =
        generateSequence(now.toLocalDate()) { it.plusDays(1) }
            .filter { openSlots(it, now).isNotEmpty() }
            .take(count)
            .toList()

    fun weekdayLabel(date: LocalDate): String = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "Thứ 2"
        DayOfWeek.TUESDAY -> "Thứ 3"
        DayOfWeek.WEDNESDAY -> "Thứ 4"
        DayOfWeek.THURSDAY -> "Thứ 5"
        DayOfWeek.FRIDAY -> "Thứ 6"
        DayOfWeek.SATURDAY -> "Thứ 7"
        DayOfWeek.SUNDAY -> "CN"
    }
}

object AppointmentStatus {
    const val BOOKED = "DA_DAT"
    const val CONFIRMED = "DA_XAC_NHAN"
    const val WAITING = "CHO_KHAM"
    const val CHECKED_IN = "DA_CHECK_IN"
    const val IN_PROGRESS = "DANG_KHAM"
    const val COMPLETED = "HOAN_THANH"
    const val CANCELLED = "DA_HUY"

    val beforeCheckIn = setOf(BOOKED, CONFIRMED, WAITING)
    val inClinic = setOf(CHECKED_IN, IN_PROGRESS)
    val active = beforeCheckIn + inClinic

    fun label(status: String): String = when (status) {
        BOOKED -> "Đã đặt"
        CONFIRMED -> "Đã xác nhận"
        WAITING -> "Chờ khám"
        CHECKED_IN -> "Đã check-in"
        IN_PROGRESS -> "Đang khám"
        COMPLETED -> "Hoàn thành"
        CANCELLED -> "Đã hủy"
        "CHO_CHECK_IN" -> "Chờ check-in"
        "DANG_CHO_KHAM" -> "Đang chờ khám"
        else -> status
    }

    /** Lịch chưa check-in mà ngày khám đã qua. */
    fun isMissed(status: String, time: String?, today: LocalDate): Boolean {
        val date = ClinicSchedule.parse(time)?.date ?: return false
        return status in beforeCheckIn && date.isBefore(today)
    }

    fun displayLabel(status: String, time: String?, today: LocalDate): String =
        if (isMissed(status, time, today)) "Quá hạn" else label(status)

    fun canCheckIn(status: String, time: String?, today: LocalDate): Boolean =
        status in beforeCheckIn && ClinicSchedule.parse(time)?.date == today

    /** Bệnh nhân chỉ được tự hủy trước khi check-in và khi lịch chưa quá hạn. */
    fun canPatientCancel(status: String, time: String?, today: LocalDate): Boolean =
        status in beforeCheckIn && !isMissed(status, time, today)

    fun canAdvance(from: String?, to: String): Boolean = when (to) {
        CHECKED_IN -> from in beforeCheckIn
        IN_PROGRESS -> from == CHECKED_IN
        COMPLETED -> from == IN_PROGRESS
        CANCELLED -> from in active
        CONFIRMED -> from == BOOKED || from == WAITING
        else -> false
    }

    /** Các trạng thái bác sĩ được chọn tiếp theo; nhận cả mã gốc lẫn mã hiển thị của hàng đợi. */
    fun nextStatuses(current: String): List<String> {
        val from = when (current) {
            "CHO_CHECK_IN" -> CONFIRMED
            "DANG_CHO_KHAM" -> CHECKED_IN
            else -> current
        }
        return listOf(CHECKED_IN, IN_PROGRESS, COMPLETED, CANCELLED).filter { canAdvance(from, it) }
    }
}

object ClinicLabels {
    fun charge(status: String): String = when (status) {
        "DA_THANH_TOAN" -> "Đã thanh toán"
        "CHUA_THANH_TOAN" -> "Chưa thanh toán"
        "DA_HUY" -> "Đã hủy"
        else -> status
    }

    fun encounter(status: String): String = if (status == "DRAFT") "Bản nháp" else "Đã hoàn tất"

    fun orderType(type: String): String = when (type) {
        "XET_NGHIEM" -> "Xét nghiệm"
        "CHAN_DOAN_HINH_ANH" -> "Chẩn đoán hình ảnh"
        "THAM_DO_CHUC_NANG" -> "Thăm dò chức năng"
        else -> type
    }

    fun severity(value: String): String = when (value) {
        "Nang", "Cao" -> "Nặng"
        "TrungBinh", "Trung binh" -> "Trung bình"
        "Nhe" -> "Nhẹ"
        "Khong" -> "Không"
        else -> value
    }

    fun money(amount: Int): String = money(amount.toLong())

    fun money(amount: Long): String =
        amount.toString().reversed().chunked(3).joinToString(".").reversed() + " đ"
}

enum class SafetyLevel { CRITICAL, CAUTION }

data class SafetyAlert(val level: SafetyLevel, val title: String, val message: String)

/**
 * Kiểm tra an toàn khi kê đơn: dị ứng cùng nhóm, khả năng dị ứng chéo và trùng hoạt chất.
 * Chỉ nhắc bác sĩ kiểm tra lại, không thay thế quyết định chuyên môn.
 */
object MedicationSafety {
    private val penicillins = listOf(
        "penicillin", "amoxicillin", "amoxicilin", "ampicillin", "ampicilin", "oxacillin",
        "cloxacillin", "piperacillin", "augmentin"
    )
    private val cephalosporins = listOf(
        "cefuroxim", "cefixim", "cephalexin", "cefalexin", "ceftriaxon", "cefaclor", "cefdinir",
        "cefpodoxim", "cefotaxim", "cephalosporin", "zinnat"
    )
    private val nsaids = listOf(
        "aspirin", "acetylsalicylic", "ibuprofen", "meloxicam", "diclofenac", "naproxen", "celecoxib",
        "piroxicam", "ketoprofen", "indomethacin", "etoricoxib", "nsaid"
    )
    private val paracetamols = listOf("paracetamol", "acetaminophen", "efferalgan", "panadol", "hapacol")
    private val protonPumpInhibitors = listOf("esomeprazol", "omeprazol", "pantoprazol", "lansoprazol", "rabeprazol")

    private fun List<String>.matches(text: String) = any { text.contains(it) }

    private fun describe(name: String, ingredient: String?) = "$name ${ingredient.orEmpty()}".lowercase()

    fun allergyAlerts(name: String, ingredient: String?, allergies: List<Allergy>): List<SafetyAlert> {
        val drug = describe(name, ingredient)
        if (drug.isBlank()) return emptyList()
        return allergies.mapNotNull { allergy ->
            val substance = allergy.substance.trim().lowercase()
            if (substance.isEmpty()) return@mapNotNull null
            val reaction = allergy.reaction?.takeIf { it.isNotBlank() }?.let { " (biểu hiện: $it)" }.orEmpty()
            when {
                drug.contains(substance) || substance.contains(name.trim().lowercase()) ->
                    critical("Bệnh nhân đã xác nhận dị ứng với ${allergy.substance}$reaction.")
                penicillins.matches(substance) && penicillins.matches(drug) ->
                    critical("$name cùng nhóm penicillin với ${allergy.substance} mà bệnh nhân dị ứng$reaction.")
                cephalosporins.matches(substance) && cephalosporins.matches(drug) ->
                    critical("$name cùng nhóm cephalosporin với ${allergy.substance} mà bệnh nhân dị ứng$reaction.")
                penicillins.matches(substance) && cephalosporins.matches(drug) ||
                    cephalosporins.matches(substance) && penicillins.matches(drug) ->
                    caution("$name có thể gây dị ứng chéo với ${allergy.substance}$reaction. Cân nhắc nhóm thuốc khác nếu phản ứng trước đây nặng.")
                nsaids.matches(substance) && nsaids.matches(drug) ->
                    caution("$name thuộc nhóm NSAID, có thể gây phản ứng chéo ở người dị ứng ${allergy.substance}$reaction.")
                paracetamols.matches(substance) && paracetamols.matches(drug) ->
                    critical("$name có cùng hoạt chất với ${allergy.substance} mà bệnh nhân dị ứng$reaction.")
                else -> null
            }
        }
    }

    /** [currentMedicines] là tên (kèm hoạt chất nếu biết) của các thuốc khác đang có trong đơn. */
    fun duplicateAlerts(name: String, ingredient: String?, currentMedicines: List<String>): List<SafetyAlert> {
        val drug = describe(name, ingredient)
        if (drug.isBlank()) return emptyList()
        val cleanIngredient = ingredient?.trim()?.lowercase()?.takeIf { it.length > 3 }
        return currentMedicines.mapNotNull { other ->
            val current = other.lowercase()
            val message = when {
                paracetamols.matches(drug) && paracetamols.matches(current) ->
                    "Đơn đã có thuốc chứa paracetamol. Kiểm tra tổng liều trong ngày để tránh độc gan."
                nsaids.matches(drug) && nsaids.matches(current) ->
                    "Đơn đã có thuốc nhóm NSAID. Dùng hai NSAID cùng lúc làm tăng nguy cơ loét và chảy máu tiêu hóa."
                protonPumpInhibitors.matches(drug) && protonPumpInhibitors.matches(current) ->
                    "Đơn đã có thuốc ức chế bơm proton cùng nhóm."
                penicillins.matches(drug) && penicillins.matches(current) ->
                    "Đơn đã có kháng sinh nhóm penicillin."
                cleanIngredient != null && current.contains(cleanIngredient) ||
                    current.contains(name.trim().lowercase()) ->
                    "Thuốc này đã có trong đơn."
                else -> null
            }
            message?.let { SafetyAlert(SafetyLevel.CAUTION, "TRÙNG NHÓM THUỐC", it) }
        }.distinct()
    }

    private fun critical(message: String) = SafetyAlert(SafetyLevel.CRITICAL, "CẢNH BÁO DỊ ỨNG", message)
    private fun caution(message: String) = SafetyAlert(SafetyLevel.CAUTION, "NGUY CƠ DỊ ỨNG CHÉO", message)
}

enum class VitalLevel { NORMAL, WATCH, ALERT }

data class VitalAssessment(val name: String, val value: String, val note: String, val level: VitalLevel)

/** Phân loại sinh hiệu người lớn lúc nghỉ, để gợi ý chú ý chứ không chẩn đoán. */
object VitalSigns {
    fun assess(vitals: Vitals): List<VitalAssessment> = buildList {
        val sys = vitals.bpSystolic
        val dia = vitals.bpDiastolic
        if (sys != null && dia != null) {
            val (note, level) = when {
                sys >= 180 || dia >= 120 -> "Rất cao, cần đánh giá ngay" to VitalLevel.ALERT
                sys >= 140 || dia >= 90 -> "Cao" to VitalLevel.ALERT
                sys >= 130 || dia >= 85 -> "Bình thường cao" to VitalLevel.WATCH
                sys < 90 || dia < 60 -> "Thấp" to VitalLevel.WATCH
                else -> "Bình thường" to VitalLevel.NORMAL
            }
            add(VitalAssessment("Huyết áp", "$sys/$dia mmHg", note, level))
        }
        vitals.pulse?.let {
            val (note, level) = when {
                it > 120 || it < 45 -> (if (it > 120) "Rất nhanh" else "Rất chậm") to VitalLevel.ALERT
                it > 100 -> "Nhanh" to VitalLevel.WATCH
                it < 60 -> "Chậm" to VitalLevel.WATCH
                else -> "Bình thường" to VitalLevel.NORMAL
            }
            add(VitalAssessment("Mạch", "$it lần/phút", note, level))
        }
        vitals.temperature?.let {
            val (note, level) = when {
                it >= 39.0 -> "Sốt cao" to VitalLevel.ALERT
                it >= 38.0 -> "Sốt" to VitalLevel.WATCH
                it > 37.5 -> "Hơi cao" to VitalLevel.WATCH
                it < 35.0 -> "Hạ thân nhiệt" to VitalLevel.ALERT
                else -> "Bình thường" to VitalLevel.NORMAL
            }
            add(VitalAssessment("Nhiệt độ", "${number(it)} °C", note, level))
        }
        vitals.spo2?.let {
            val (note, level) = when {
                it < 90 -> "Thấp nguy hiểm" to VitalLevel.ALERT
                it < 95 -> "Thấp hơn bình thường" to VitalLevel.WATCH
                else -> "Bình thường" to VitalLevel.NORMAL
            }
            add(VitalAssessment("SpO₂", "$it%", note, level))
        }
        vitals.bloodGlucose?.let {
            val (note, level) = when {
                it < 3.9 -> "Hạ đường huyết" to VitalLevel.ALERT
                it >= 11.1 -> "Cao" to VitalLevel.ALERT
                it >= 7.8 -> "Cần đối chiếu thời điểm ăn" to VitalLevel.WATCH
                else -> "Trong ngưỡng đo ngẫu nhiên" to VitalLevel.NORMAL
            }
            add(VitalAssessment("Đường huyết", "${number(it)} mmol/L", note, level))
        }
        bmi(vitals)?.let {
            val (note, level) = when {
                it < 18.5 -> "Thiếu cân" to VitalLevel.WATCH
                it < 23.0 -> "Bình thường" to VitalLevel.NORMAL
                it < 25.0 -> "Thừa cân" to VitalLevel.WATCH
                else -> "Béo phì" to VitalLevel.WATCH
            }
            add(VitalAssessment("BMI", number(it), "$note (ngưỡng người châu Á)", level))
        }
    }

    fun bmi(vitals: Vitals): Double? {
        val weight = vitals.weight ?: return null
        val metres = (vitals.height ?: return null) / 100.0
        if (weight <= 0 || metres <= 0) return null
        return Math.round(weight / (metres * metres) * 10) / 10.0
    }

    fun number(value: Double): String =
        if (value == Math.floor(value)) value.toLong().toString() else value.toString()
}

enum class LabFlag(val label: String) { LOW("Thấp"), NORMAL("Bình thường"), HIGH("Cao") }

object LabReference {
    private val range = Regex("""^(\d+(?:[.,]\d+)?)\s*[-–]\s*(\d+(?:[.,]\d+)?)$""")
    private val upper = Regex("""^(?:<|<=|≤)\s*(\d+(?:[.,]\d+)?)$""")
    private val lower = Regex("""^(?:>|>=|≥)\s*(\d+(?:[.,]\d+)?)$""")

    /** Trả về null khi kết quả dạng chữ hoặc không có khoảng tham chiếu đọc được. */
    fun evaluate(value: String?, referenceRange: String?): LabFlag? {
        val number = parseNumber(value) ?: return null
        val reference = referenceRange?.trim().orEmpty()
        range.matchEntire(reference)?.let {
            val low = parseNumber(it.groupValues[1]) ?: return null
            val high = parseNumber(it.groupValues[2]) ?: return null
            return when {
                number < low -> LabFlag.LOW
                number > high -> LabFlag.HIGH
                else -> LabFlag.NORMAL
            }
        }
        upper.matchEntire(reference)?.let {
            val high = parseNumber(it.groupValues[1]) ?: return null
            return if (number > high || number == high && !reference.contains('=') && !reference.contains('≤')) LabFlag.HIGH else LabFlag.NORMAL
        }
        lower.matchEntire(reference)?.let {
            val low = parseNumber(it.groupValues[1]) ?: return null
            return if (number < low || number == low && !reference.contains('=') && !reference.contains('≥')) LabFlag.LOW else LabFlag.NORMAL
        }
        return null
    }

    private fun parseNumber(value: String?): Double? = value?.trim()?.replace(',', '.')?.toDoubleOrNull()
}

/** Mẫu chỉ định thường dùng; khoảng tham chiếu chỉ điền sẵn, bác sĩ sửa được theo phòng xét nghiệm. */
data class LabTemplate(
    val name: String,
    val type: String,
    val unit: String? = null,
    val referenceRange: String? = null
)

val COMMON_LAB_TEMPLATES = listOf(
    LabTemplate("Hemoglobin (Hb)", "XET_NGHIEM", "g/dL", "12-16"),
    LabTemplate("Glucose máu lúc đói", "XET_NGHIEM", "mmol/L", "3.9-5.5"),
    LabTemplate("HbA1c", "XET_NGHIEM", "%", "< 5.7"),
    LabTemplate("Cholesterol toàn phần", "XET_NGHIEM", "mmol/L", "< 5.2"),
    LabTemplate("Men gan ALT", "XET_NGHIEM", "U/L", "< 40"),
    LabTemplate("X-quang ngực thẳng", "CHAN_DOAN_HINH_ANH"),
    LabTemplate("Siêu âm ổ bụng tổng quát", "CHAN_DOAN_HINH_ANH")
)

object ProfileValidation {
    fun dateError(value: String, label: String, allowFuture: Boolean, today: LocalDate): String? {
        val text = value.trim()
        if (text.isEmpty()) return null
        val date = parseFlexibleDate(text) ?: return "$label phải có dạng ngày/tháng/năm, ví dụ 18/04/1995."
        if (!allowFuture && date.isAfter(today)) return "$label không thể ở tương lai."
        if (date.year < 1900) return "$label không hợp lệ."
        return null
    }

    /** Nhận cả `18/04/1995` lẫn `1995-04-18`; trả về ISO để lưu. */
    fun toIsoDate(value: String): String? = parseFlexibleDate(value.trim())?.toString()

    /** Bắt lỗi gõ nhầm số vào ô tên; để trống thì nút lưu đã tự khóa. */
    fun nameError(value: String): String? {
        val text = value.trim()
        if (text.isEmpty()) return null
        if (text.length > 100) return "Họ và tên không được vượt quá 100 ký tự."
        return if (text.none(Char::isDigit) && text.count(Char::isLetter) >= 2) null
        else "Họ và tên chỉ gồm chữ, ít nhất 2 chữ cái."
    }

    fun requiredNameError(value: String, label: String = "Họ và tên"): String? {
        val text = value.trim()
        if (text.isEmpty()) return "$label không được để trống."
        if (text.length > 100) return "$label không được vượt quá 100 ký tự."
        return if (text.none(Char::isDigit) && text.count(Char::isLetter) >= 2) null
        else "$label chỉ gồm chữ, ít nhất 2 chữ cái."
    }

    fun usernameError(value: String): String? {
        val text = value.trim()
        if (text.isEmpty()) return null
        return if (Regex("""^[A-Za-z0-9._-]{3,50}$""").matches(text)) null
        else "Tên đăng nhập gồm 3–50 ký tự chữ, số, dấu chấm, gạch dưới hoặc gạch ngang, không khoảng trắng."
    }

    fun identifierError(value: String): String? {
        val text = value.trim()
        if (text.isEmpty()) return null
        return if (Regex("""^[A-Za-z0-9._-]{3,40}$""").matches(text)) null
        else "Mã định danh gồm 3–40 ký tự chữ, số, dấu chấm, gạch dưới hoặc gạch ngang, không khoảng trắng."
    }

    fun recordCodeError(value: String, label: String = "Mã hồ sơ"): String? {
        val text = value.trim()
        if (text.isEmpty()) return null
        return if (Regex("""^[A-Za-z0-9._-]{2,40}$""").matches(text)) null
        else "$label gồm 2–40 ký tự chữ, số, dấu chấm, gạch dưới hoặc gạch ngang, không khoảng trắng."
    }

    fun specialtyError(value: String): String? {
        val text = value.trim()
        if (text.isEmpty()) return null
        if (text.length > 80) return "Chuyên khoa không được vượt quá 80 ký tự."
        return if (text.count(Char::isLetter) >= 2) null
        else "Chuyên khoa phải có ít nhất 2 chữ cái."
    }

    fun passwordError(value: String): String? {
        if (value.isEmpty()) return null
        if (value.length < 8) return "Mật khẩu phải có ít nhất 8 ký tự."
        if (value.length > 128) return "Mật khẩu không được vượt quá 128 ký tự."
        return null
    }

    fun genderError(value: String): String? {
        val text = value.trim()
        if (text.isEmpty()) return null
        return if (text in setOf("Nam", "Nữ", "Khác")) null
        else "Giới tính chỉ nhận Nam, Nữ hoặc Khác."
    }

    fun validateAccountProvision(
        displayName: String,
        username: String,
        identifier: String,
        password: String,
        roleCode: String,
        profileCode: String? = null,
        specialty: String? = null
    ): String? {
        requiredNameError(displayName)?.let { return it }
        val cleanUsername = username.trim()
        if (cleanUsername.isEmpty()) return "Tên đăng nhập không được để trống."
        usernameError(cleanUsername)?.let { return it }
        val cleanIdentifier = identifier.trim()
        if (cleanIdentifier.isEmpty()) return "Mã định danh không được để trống."
        identifierError(cleanIdentifier)?.let { return it }
        if (password.isEmpty()) return "Mật khẩu không được để trống."
        passwordError(password)?.let { return it }

        val cleanProfileCode = profileCode?.trim().orEmpty()
        val codeLabel = if (roleCode == "DOCTOR") "Mã hành nghề" else "Mã hồ sơ"
        if (cleanProfileCode.isNotEmpty()) {
            recordCodeError(cleanProfileCode, codeLabel)?.let { return it }
        }
        if (roleCode == "DOCTOR") {
            if (cleanProfileCode.isEmpty()) return "Mã hành nghề không được để trống."
            val cleanSpecialty = specialty?.trim().orEmpty()
            if (cleanSpecialty.isEmpty()) return "Chuyên khoa không được để trống."
            specialtyError(cleanSpecialty)?.let { return it }
        }
        return null
    }

    fun validatePatientProfile(
        fullName: String,
        identityCard: String? = null,
        dateOfBirth: String? = null,
        gender: String? = null,
        phone: String? = null,
        medicalRecordCode: String? = null,
        address: String? = null,
        today: LocalDate = LocalDate.now()
    ): String? {
        requiredNameError(fullName, "Họ và tên bệnh nhân")?.let { return it }
        medicalRecordCode?.let { recordCodeError(it, "Mã hồ sơ")?.let { err -> return err } }
        identityCard?.let { identityCardError(it)?.let { err -> return err } }
        dateOfBirth?.let { dateError(it, "Ngày sinh", allowFuture = false, today = today)?.let { err -> return err } }
        gender?.let { genderError(it)?.let { err -> return err } }
        phone?.let { phoneError(it)?.let { err -> return err } }
        address?.trim()?.takeIf { it.length > 300 }?.let { return "Địa chỉ không được vượt quá 300 ký tự." }
        return null
    }

    fun phoneError(value: String): String? {
        val text = value.trim().replace(" ", "").replace("-", "")
        if (text.isEmpty()) return null
        return if (Regex("""^(0\d{9}|\+84\d{9})$""").matches(text)) null
        else "Số điện thoại gồm 10 số bắt đầu bằng 0, hoặc dạng +84."
    }

    fun identityCardError(value: String): String? {
        val text = value.trim()
        return if (text.isEmpty() || Regex("""^(\d{9}|\d{12})$""").matches(text)) null
        else "CCCD gồm 12 chữ số (CMND cũ gồm 9 chữ số)."
    }

    /** Thẻ cũ 15 ký tự (2 chữ + 13 số) hoặc mã số BHXH 10 số. */
    fun insuranceCardError(value: String): String? {
        val text = value.trim().uppercase().replace(" ", "").replace("-", "")
        return if (Regex("""^([A-Z]{2}\d{13}|\d{10})$""").matches(text)) null
        else "Số thẻ BHYT gồm 2 chữ và 13 số, hoặc mã số BHXH 10 số."
    }

    private fun parseFlexibleDate(text: String): LocalDate? {
        Regex("""^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})$""").matchEntire(text)?.let {
            val (day, month, year) = it.destructured
            return runCatching { LocalDate.of(year.toInt(), month.toInt(), day.toInt()) }.getOrNull()
        }
        return runCatching { LocalDate.parse(text) }.getOrNull()
    }
}

object InsuranceBenefit {
    /** Ký tự thứ 3 trên thẻ 15 ký tự là mã mức hưởng khi khám đúng tuyến. */
    fun coveragePercent(cardNumber: String): Int {
        val card = cardNumber.trim().uppercase().replace(" ", "").replace("-", "")
        if (card.length != 15) return 80
        return when (card[2]) {
            '1', '2', '5' -> 100
            '3' -> 95
            else -> 80
        }
    }
}

object SymptomGuide {
    private val emergencySigns = listOf(
        "đau ngực", "đau thắt ngực", "khó thở dữ dội", "không thở được", "co giật", "yếu nửa người", "liệt nửa người",
        "méo miệng", "nói khó", "ngất", "hôn mê", "nôn ra máu", "chảy máu không cầm", "tím tái", "sưng lưỡi"
    )
    private val specialtyHints = listOf(
        "tim mạch" to listOf("hồi hộp", "đánh trống ngực", "huyết áp", "tim đập", "phù chân", "đau ngực"),
        "nhi" to listOf("trẻ", "em bé", "bé ", "con tôi", "sơ sinh"),
        "hô hấp" to listOf("ho ", "ho,", "khó thở", "khò khè", "đờm"),
        "tai mũi họng" to listOf("đau họng", "ù tai", "nghẹt mũi", "sổ mũi", "viêm xoang"),
        "da liễu" to listOf("phát ban", "ngứa", "mụn", "nổi mẩn"),
        "tiêu hóa" to listOf("đau bụng", "tiêu chảy", "ợ chua", "buồn nôn", "táo bón"),
        "thần kinh" to listOf("đau đầu", "chóng mặt", "mất ngủ", "tê tay")
    )

    /** Bỏ dấu tiếng Việt: "Đau ngực" thành "Dau nguc". */
    private fun unaccent(text: String): String =
        java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").replace('đ', 'd').replace('Đ', 'D')

    /** Người dùng gõ không dấu thì cụm từ cần tìm cũng phải bỏ dấu. */
    internal fun sameAccent(text: String, phrase: String): String =
        if (text.all { it.code < 128 }) unaccent(phrase) else phrase

    private fun has(text: String, phrase: String): Boolean {
        val pattern = "(?<!\\p{L})(?<!không )(?<!không bị )(?<!không có )${Regex.escape(phrase.trim(' ', ','))}(?!\\p{L})"
        return Regex(sameAccent(text, pattern)).containsMatchIn(text)
    }

    /** Người dùng có nhắc tới triệu chứng này và không phủ định nó ngay trước đó. */
    fun mentions(text: String, phrase: String): Boolean = has(text.lowercase(), phrase)

    fun emergencySign(symptoms: String): String? = symptoms.lowercase().let { text -> emergencySigns.firstOrNull { has(text, it) } }

    /** Chỉ gợi ý chuyên khoa đang có bác sĩ; không khớp thì không gợi ý. */
    fun suggestSpecialty(symptoms: String, available: List<String>): String? {
        val text = symptoms.lowercase()
        return specialtyHints.firstNotNullOfOrNull { (name, words) ->
            if (words.any { has(text, it) }) available.firstOrNull { it.lowercase().contains(name) } else null
        }
    }
}
