package com.example

import java.time.LocalDate

/** Cùng quy tắc với CareRules.kt bên ứng dụng; máy chủ luôn kiểm tra lại, không tin dữ liệu gửi lên. */
object CareRules {
    const val ABSENT_MINUTES = 10
    const val PUSH_BACK_STEPS = 2
    const val EXAM_FEE_VND = 150_000
    const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
    const val MAX_VIDEO_BYTES = 20 * 1024 * 1024
    const val MAX_VIDEO_MILLIS = 30_500L
    const val MAX_REVIEW_FILES = 5
    const val PAID = "DA_THANH_TOAN"
    const val UNPAID = "CHUA_THANH_TOAN"
    val lowRatingReasons = setOf(
        "Thái độ chưa tốt", "Chờ quá lâu", "Tư vấn sơ sài", "Khám không kỹ", "Chi phí không rõ ràng", "Lý do khác"
    )

    data class Slot(val id: Long, val number: Int, val order: Double)

    /** Vị trí gọi mới khi lùi [PUSH_BACK_STEPS] người; null khi phía sau không còn ai. */
    fun pushBack(waiting: List<Slot>, id: Long): Double? {
        val sorted = waiting.sortedWith(compareBy<Slot> { it.order }.thenBy { it.number })
        val index = sorted.indexOfFirst { it.id == id }
        if (index < 0 || index == sorted.lastIndex) return null
        val target = minOf(index + PUSH_BACK_STEPS, sorted.lastIndex)
        val next = sorted.getOrNull(target + 1)
        return if (next == null) sorted[target].order + 1.0 else (sorted[target].order + next.order) / 2.0
    }

    fun reviewError(rating: Int, reasons: List<String>, comment: String, mediaCount: Int): String? = when {
        rating !in 1..5 -> "Hãy chọn số sao."
        comment.length > 1000 -> "Nhận xét tối đa 1000 ký tự."
        mediaCount > MAX_REVIEW_FILES -> "Tối đa $MAX_REVIEW_FILES ảnh hoặc video."
        rating <= 2 && reasons.isEmpty() -> "Đánh giá 1-2 sao cần chọn ít nhất một lý do."
        rating <= 2 && mediaCount == 0 -> "Đánh giá 1-2 sao cần ít nhất 1 ảnh hoặc video làm bằng chứng."
        else -> null
    }

    fun isXray(description: String) =
        description.lowercase().let { "x-quang" in it || "x quang" in it || "xquang" in it }

    fun orderPrice(orderType: String, description: String): Int = when {
        isXray(description) -> 200_000
        description.contains("siêu âm", ignoreCase = true) -> 250_000
        orderType == "THAM_DO_CHUC_NANG" -> 100_000
        orderType == "CHAN_DOAN_HINH_ANH" -> 250_000
        else -> 150_000
    }

    fun coveragePercent(cardNumber: String, from: LocalDate?, until: LocalDate?, visitDay: LocalDate): Int {
        if (from != null && visitDay.isBefore(from) || until != null && visitDay.isAfter(until)) return 0
        val card = cardNumber.uppercase().filter { it != ' ' && it != '-' }
        if (card.length != 15) return 80
        return when (card[2]) {
            '1', '2', '5' -> 100
            '3' -> 95
            else -> 80
        }
    }

    /** "Nguyễn Minh An" thành "An N." khi hiển thị công khai. */
    fun shortName(name: String): String {
        val words = name.trim().split(Regex("\\s+"))
        return if (words.size < 2) name else "${words.last()} ${words.first().first()}."
    }
}

/** Kiểm tra tệp theo nội dung thật, không theo tên hay Content-Type người gửi khai. */
object MediaCheck {
    private val images = setOf("image/jpeg", "image/png", "image/webp")
    private val videos = setOf("video/mp4", "video/3gpp")

    fun limit(mime: String): Int? = when (mime) {
        in images -> CareRules.MAX_IMAGE_BYTES
        in videos -> CareRules.MAX_VIDEO_BYTES
        else -> null
    }

    fun error(mime: String, bytes: ByteArray): String? {
        val limit = limit(mime) ?: return "Chỉ nhận ảnh JPG, PNG, WEBP hoặc video MP4, 3GP."
        if (bytes.size > limit) return if (mime in images) "Ảnh vượt quá 5 MB." else "Video vượt quá 20 MB."
        val matches = when (mime) {
            "image/jpeg" -> bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
            "image/png" -> bytes.size > 8 && bytes[0] == 0x89.toByte() && text(bytes, 1) == "PNG\r"
            "image/webp" -> bytes.size > 12 && text(bytes, 0) == "RIFF" && text(bytes, 8) == "WEBP"
            else -> bytes.size > 12 && text(bytes, 4) == "ftyp"
        }
        if (!matches) return "Nội dung tệp không đúng định dạng."
        if (mime in videos) {
            val millis = videoMillis(bytes) ?: return "Không đọc được thời lượng video."
            if (millis > CareRules.MAX_VIDEO_MILLIS) return "Video dài quá 30 giây."
        }
        return null
    }

    private fun text(bytes: ByteArray, at: Int) = String(bytes, at, 4, Charsets.ISO_8859_1)

    /** Đọc hộp moov/mvhd của MP4 và 3GP. */
    fun videoMillis(bytes: ByteArray): Long? = runCatching {
        val buffer = java.nio.ByteBuffer.wrap(bytes)
        fun find(name: String, from: Int, until: Int): IntRange? {
            var at = from
            while (at + 8 <= until) {
                var header = 8
                val size = when (val short = buffer.getInt(at).toLong() and 0xFFFFFFFFL) {
                    0L -> (until - at).toLong()
                    1L -> { header = 16; buffer.getLong(at + 8) }
                    else -> short
                }
                if (size < header || at + size > until) return null
                if (text(bytes, at + 4) == name) return at + header until (at + size).toInt()
                at += size.toInt()
            }
            return null
        }
        val moov = find("moov", 0, bytes.size) ?: return null
        val at = (find("mvhd", moov.first, moov.last + 1) ?: return null).first
        val long = bytes[at].toInt() == 1
        val scale = buffer.getInt(at + if (long) 20 else 12).toLong() and 0xFFFFFFFFL
        val duration = if (long) buffer.getLong(at + 24) else buffer.getInt(at + 16).toLong() and 0xFFFFFFFFL
        if (scale == 0L || duration <= 0L) null else Math.multiplyExact(duration, 1000L) / scale
    }.getOrNull()
}

/** Lỗi nghiệp vụ trả thẳng cho ứng dụng; ném trong giao dịch sẽ hoàn tác toàn bộ. */
class ApiFailure(val status: io.ktor.http.HttpStatusCode, override val message: String) : RuntimeException(message)

object ProfileCheck {
    fun requiredNameError(value: String, label: String = "Họ và tên"): String? {
        val text = value.trim()
        if (text.isEmpty()) return "$label không được để trống."
        if (text.length > 100) return "$label không được vượt quá 100 ký tự."
        return if (text.none(Char::isDigit) && text.count(Char::isLetter) >= 2) null
        else "$label chỉ gồm chữ, ít nhất 2 chữ cái."
    }

    fun usernameError(value: String): String? {
        val text = value.trim()
        if (text.isEmpty()) return "Tên đăng nhập không được để trống."
        return if (Regex("""^[A-Za-z0-9._-]{3,50}$""").matches(text)) null
        else "Tên đăng nhập gồm 3–50 ký tự chữ, số, dấu chấm, gạch dưới hoặc gạch ngang, không khoảng trắng."
    }

    fun identifierError(value: String): String? {
        val text = value.trim()
        if (text.isEmpty()) return "Mã định danh không được để trống."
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
        if (text.isEmpty()) return "Chuyên khoa không được để trống."
        if (text.length > 80) return "Chuyên khoa không được vượt quá 80 ký tự."
        return if (text.count(Char::isLetter) >= 2) null
        else "Chuyên khoa phải có ít nhất 2 chữ cái."
    }

    fun identityCardError(value: String?): String? {
        val text = value?.trim().orEmpty()
        return if (text.isEmpty() || Regex("""^(\d{9}|\d{12})$""").matches(text)) null
        else "CCCD gồm 12 chữ số (CMND cũ gồm 9 chữ số)."
    }

    fun phoneError(value: String?): String? {
        val text = value?.trim().orEmpty().replace(" ", "").replace("-", "")
        if (text.isEmpty()) return null
        return if (Regex("""^(0\d{9}|\+84\d{9})$""").matches(text)) null
        else "Số điện thoại gồm 10 số bắt đầu bằng 0, hoặc dạng +84."
    }

    fun genderError(value: String?): String? {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return null
        return if (text in setOf("Nam", "Nữ", "Khác")) null
        else "Giới tính chỉ nhận Nam, Nữ hoặc Khác."
    }

    fun dateOfBirthError(value: String?, today: LocalDate = LocalDate.now()): String? {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return null
        val date = runCatching { LocalDate.parse(text) }.getOrNull()
            ?: return "Ngày sinh phải theo định dạng YYYY-MM-DD."
        if (date.isAfter(today)) return "Ngày sinh không thể ở tương lai."
        if (date.year < 1900) return "Ngày sinh không hợp lệ."
        return null
    }
}
