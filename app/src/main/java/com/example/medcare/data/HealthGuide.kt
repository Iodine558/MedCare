package com.example.medcare.data

/** Trả lời theo kịch bản khi không có máy chủ AI; không chẩn đoán, không tư vấn liều thuốc. */
object HealthGuide {
    private const val PREFIX = "Trả lời theo hướng dẫn có sẵn trong ứng dụng:\n"

    private val answers = listOf(
        listOf("chuẩn bị", "mang theo", "trước khi khám") to
            "Mang giấy tờ tùy thân, thẻ BHYT, đơn thuốc và kết quả cũ. Ghi lại triệu chứng bắt đầu từ khi nào. Nếu có thể phải xét nghiệm máu, hỏi trước phòng khám có cần nhịn ăn không.",
        listOf("hủy lịch", "đổi lịch", "dời lịch") to
            "Mở tab Lịch khám, chọn lịch chưa check-in rồi bấm Hủy lịch. Muốn đổi giờ, hãy hủy rồi đặt khung giờ mới.",
        listOf("đặt lịch", "đặt khám") to
            "Mở tab Đặt khám, chọn bác sĩ, ngày và khung giờ còn chỗ, nhập triệu chứng rồi xác nhận. Đến ngày khám, mở mã QR của lịch để check-in và nhận số.",
        listOf("kết quả", "xét nghiệm") to
            "Kết quả hiện trong tab Kết quả CLS ngay khi bác sĩ trả. Mục cao hoặc thấp hơn khoảng tham chiếu được đánh dấu, nhưng cần bác sĩ giải thích.",
        listOf("bhyt", "bảo hiểm") to
            "Thêm thẻ trong Cá nhân, mục Bảo hiểm y tế. Khi đặt khám, bật Dùng BHYT để xem mức chi trả ước tính. Mức thật do quầy viện phí xác nhận.",
        listOf("liều", "uống thuốc", "quên thuốc", "thuốc") to
            "Uống đúng đơn trong mục Đơn thuốc và bật nhắc giờ uống. Không tự đổi liều hay ngừng thuốc. Có phát ban, khó thở, sưng mặt sau khi uống thì ngừng thuốc và gọi 115.",
        listOf("khi nào cần", "khi nào nên", "đi khám") to
            "Nên đi khám khi triệu chứng nặng lên, kéo dài nhiều ngày hoặc tái đi tái lại. Gọi 115 ngay nếu đau ngực, khó thở nhiều, yếu nửa người, co giật, ngất hoặc chảy máu không cầm."
    )

    fun reply(question: String, specialties: List<String>): String {
        val text = question.lowercase()
        SymptomGuide.emergencySign(text)?.let {
            return "Bạn vừa nhắc tới \"$it\". Đây có thể là dấu hiệu cấp cứu. Gọi 115 hoặc tới khoa cấp cứu gần nhất ngay, đừng chờ lịch hẹn."
        }
        answers.firstOrNull { (keys, _) -> keys.any(text::contains) }?.let { return PREFIX + it.second }
        SymptomGuide.suggestSpecialty(text, specialties)?.let {
            return PREFIX + "Với triệu chứng này, bạn có thể đặt khám chuyên khoa $it. Bác sĩ sẽ hỏi bệnh và khám trước khi kết luận."
        }
        return PREFIX + "Mình chưa có câu trả lời cho câu này. Bạn có thể hỏi về đặt lịch, hủy lịch, chuẩn bị trước khi khám, BHYT, kết quả hoặc thuốc. Cần gặp người thật, gọi 1900 8866."
    }
}

/** Giải thích ngắn chỉ số thường gặp cho bệnh nhân. */
object LabGuide {
    private val notes = listOf(
        listOf("hba1c") to "HbA1c phản ánh đường huyết trung bình khoảng 2 đến 3 tháng gần đây.",
        listOf("glucose", "đường huyết") to "Glucose là lượng đường trong máu lúc lấy mẫu, thay đổi theo bữa ăn.",
        listOf("công thức máu", "cbc", "huyết học") to "Công thức máu đếm hồng cầu, bạch cầu và tiểu cầu, giúp tìm dấu hiệu thiếu máu hoặc nhiễm trùng.",
        listOf("creatinin") to "Creatinin giúp đánh giá chức năng lọc của thận.",
        listOf("alt", "ast", "men gan") to "AST và ALT là men gan, có thể tăng khi tế bào gan bị tổn thương.",
        listOf("ldl", "hdl", "cholesterol", "triglycerid", "mỡ máu", "lipid") to "Mỡ máu giúp ước tính nguy cơ bệnh tim mạch.",
        listOf("crp") to "CRP tăng khi cơ thể có phản ứng viêm.",
        listOf("tsh") to "TSH giúp đánh giá hoạt động của tuyến giáp.",
        listOf("acid uric", "axit uric") to "Acid uric cao kéo dài có liên quan tới bệnh gút.",
        listOf("nước tiểu") to "Tổng phân tích nước tiểu giúp tìm dấu hiệu bệnh thận, nhiễm trùng tiểu hoặc đường niệu."
    )

    fun explain(description: String): String? {
        val text = description.lowercase()
        return notes.firstOrNull { (keys, _) ->
            keys.any { Regex("(?<!\\p{L})${Regex.escape(it)}(?!\\p{L})").containsMatchIn(text) }
        }?.second
    }
}
