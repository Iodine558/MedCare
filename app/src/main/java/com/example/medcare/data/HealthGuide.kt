package com.example.medcare.data

/** Kịch bản hỏi bệnh cho một nhóm triệu chứng. */
private data class SymptomTopic(
    val name: String,
    val words: List<String>,
    val questions: List<String>,
    val causes: List<String>,
    val firstSteps: List<String>,
    val redFlags: String,
    val specialty: String
)

/**
 * Tư vấn theo kịch bản khi không có máy chủ AI: hỏi thêm triệu chứng, nêu nguyên nhân khả dĩ, xử lý ban đầu
 * và dấu hiệu cần cấp cứu. Chỉ để tham khảo, không kê đơn và không thay chẩn đoán.
 */
object HealthGuide {
    const val DISCLAIMER = "Thông tin chỉ để tham khảo, không thay chẩn đoán của bác sĩ. Hãy đến bệnh viện để được khám trực tiếp."
    private const val PREFIX = "Trả lời theo hướng dẫn có sẵn trong ứng dụng:\n"

    private val topics = listOf(
        SymptomTopic(
            "ho và khó chịu đường thở", listOf("ho", "đờm", "khò khè", "khó thở", "tức ngực"),
            listOf("Ho bao lâu rồi, ho khan hay có đờm? Đờm màu gì?", "Có sốt, khó thở, đau ngực hay ho ra máu không?", "Bạn có hút thuốc, hen suyễn hoặc tiếp xúc người bệnh lao không?"),
            listOf("Cảm lạnh, viêm họng", "Viêm phế quản", "Hen hoặc dị ứng", "Viêm phổi, nhất là khi sốt cao kèm khó thở"),
            listOf("Nghỉ ngơi, uống đủ nước ấm", "Tránh khói thuốc, bụi", "Đeo khẩu trang khi gần người khác"),
            "khó thở lúc nghỉ, tím môi, ho ra máu, đau ngực", "Hô hấp"
        ),
        SymptomTopic(
            "sốt", listOf("sốt", "ớn lạnh", "nóng sốt"),
            listOf("Sốt từ khi nào, cao nhất bao nhiêu độ?", "Có phát ban, đau đầu nhiều, đau bụng hay chảy máu chân răng không?", "Quanh bạn có ai bị sốt xuất huyết hoặc cúm không?"),
            listOf("Nhiễm siêu vi, cúm", "Sốt xuất huyết", "Nhiễm khuẩn hô hấp hoặc tiết niệu"),
            listOf("Uống nhiều nước hoặc oresol pha đúng tỉ lệ", "Mặc thoáng, lau người bằng nước ấm", "Đo nhiệt độ mỗi 4 giờ và ghi lại"),
            "sốt trên 39°C không giảm, li bì, co giật, chảy máu bất thường, đau bụng nhiều", "Đa khoa"
        ),
        SymptomTopic(
            "đau đầu, chóng mặt", listOf("đau đầu", "nhức đầu", "chóng mặt", "hoa mắt", "mất ngủ"),
            listOf("Đau từ khi nào, đau một bên hay cả đầu? Mức đau từ 1 đến 10?", "Có nôn, nhìn mờ, cứng cổ, tê yếu tay chân không?", "Bạn có tăng huyết áp, thiếu ngủ hoặc căng thẳng gần đây không?"),
            listOf("Đau đầu do căng thẳng, thiếu ngủ", "Đau nửa đầu", "Rối loạn tiền đình", "Tăng huyết áp"),
            listOf("Nằm nghỉ nơi yên tĩnh, ít ánh sáng", "Uống nước, ăn nhẹ nếu bỏ bữa", "Đo huyết áp nếu có máy"),
            "đau đầu dữ dội đột ngột, yếu liệt, méo miệng, nói khó, co giật", "Thần kinh"
        ),
        SymptomTopic(
            "đau bụng, tiêu hóa", listOf("đau bụng", "tiêu chảy", "buồn nôn", "nôn", "ợ chua", "táo bón", "đau dạ dày"),
            listOf("Đau ở vị trí nào, từ khi nào, liên tục hay từng cơn?", "Có sốt, nôn, tiêu chảy hoặc đi ngoài ra máu không?", "Trước đó bạn ăn uống gì lạ không? Có thể đang mang thai không?"),
            listOf("Rối loạn tiêu hóa, ngộ độc thực phẩm nhẹ", "Viêm dạ dày, trào ngược", "Viêm ruột thừa nếu đau dồn về bụng dưới bên phải"),
            listOf("Uống oresol từng ngụm nhỏ nếu nôn hoặc tiêu chảy", "Ăn cháo loãng, tránh dầu mỡ và rượu bia", "Không tự uống thuốc giảm đau khi chưa rõ nguyên nhân"),
            "đau bụng dữ dội, bụng cứng, nôn ra máu, phân đen, không uống được nước", "Tiêu hóa"
        ),
        SymptomTopic(
            "tai mũi họng", listOf("đau họng", "sổ mũi", "nghẹt mũi", "ù tai", "đau tai", "viêm xoang"),
            listOf("Bị từ khi nào, có sốt không?", "Có nuốt đau, khàn tiếng, chảy mủ tai hoặc nhức vùng mặt không?", "Bạn có tiền sử dị ứng thời tiết không?"),
            listOf("Viêm họng hoặc cảm do siêu vi", "Viêm mũi dị ứng", "Viêm xoang, viêm tai giữa"),
            listOf("Súc họng nước muối ấm", "Rửa mũi bằng nước muối sinh lý", "Uống nước ấm, tránh đồ lạnh"),
            "khó thở, không nuốt được nước bọt, sưng cổ nhanh, sốt cao kéo dài", "Tai mũi họng"
        ),
        SymptomTopic(
            "da và dị ứng", listOf("phát ban", "ngứa", "mụn", "nổi mẩn", "mề đay"),
            listOf("Nổi ở đâu, từ khi nào, có lan nhanh không?", "Gần đây có thuốc, thức ăn hoặc mỹ phẩm mới không?", "Có sưng môi, sưng mắt, khó thở hoặc sốt không?"),
            listOf("Viêm da tiếp xúc, dị ứng", "Mề đay", "Nhiễm nấm hoặc nhiễm siêu vi có phát ban"),
            listOf("Ngừng thứ mới dùng nghi gây dị ứng", "Chườm mát, không gãi", "Chụp lại vùng da để bác sĩ so sánh"),
            "sưng môi hoặc lưỡi, khó thở, choáng, da phồng rộp lan rộng", "Da liễu"
        ),
        SymptomTopic(
            "tim mạch", listOf("hồi hộp", "đánh trống ngực", "tim đập nhanh", "huyết áp", "phù chân"),
            listOf("Xảy ra khi nghỉ hay khi gắng sức, kéo dài bao lâu?", "Có đau ngực, khó thở, choáng hoặc ngất không?", "Bạn có đo huyết áp gần đây không, chỉ số bao nhiêu? Đang dùng thuốc gì?"),
            listOf("Lo âu, thiếu ngủ, dùng nhiều cà phê", "Tăng huyết áp", "Rối loạn nhịp tim"),
            listOf("Ngồi nghỉ, hít thở chậm", "Đo mạch và huyết áp rồi ghi lại", "Tránh cà phê, rượu, thuốc lá"),
            "đau thắt ngực, khó thở, vã mồ hôi, ngất", "Tim mạch"
        ),
        SymptomTopic(
            "cơ xương khớp", listOf("đau lưng", "đau khớp", "đau cổ", "đau vai", "đau gối", "tê tay"),
            listOf("Đau từ khi nào, có té ngã hoặc mang vác nặng không?", "Đau có lan xuống tay, chân hoặc kèm tê yếu không?", "Khớp có sưng, nóng, đỏ không?"),
            listOf("Căng cơ do tư thế hoặc vận động", "Thoái hóa, viêm khớp", "Chèn ép rễ thần kinh"),
            listOf("Nghỉ vận động nặng, không nằm bất động quá lâu", "Chườm lạnh 48 giờ đầu nếu mới chấn thương", "Giữ lưng thẳng khi ngồi"),
            "yếu liệt chân, mất kiểm soát tiểu tiện, đau sau tai nạn mạnh", "Đa khoa"
        )
    )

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
            "Thêm thẻ trong Cá nhân, mục Bảo hiểm y tế. Khi đặt khám, bật Dùng BHYT để được tính mức chi trả. Quầy viện phí sẽ đối chiếu thẻ."
    )
    private const val MEDICINE_ANSWER =
        "Uống đúng đơn trong mục Đơn thuốc và bật nhắc giờ uống. Không tự đổi liều hay ngừng thuốc. Có phát ban, khó thở, sưng mặt sau khi uống thì ngừng thuốc và gọi 115."
    private const val WHEN_ANSWER =
        "Nên đi khám khi triệu chứng nặng lên, kéo dài nhiều ngày hoặc tái đi tái lại. Gọi 115 ngay nếu đau ngực, khó thở nhiều, yếu nửa người, co giật, ngất hoặc chảy máu không cầm."

    private fun topicOf(text: String): SymptomTopic? = topics.firstOrNull { topic ->
        topic.words.any { SymptomGuide.mentions(text, it) }
    }

    /** [userMessages] là mọi câu người dùng đã nhắn, câu mới nhất ở cuối. */
    fun reply(userMessages: List<String>, specialties: List<String>): String {
        val text = userMessages.lastOrNull().orEmpty().lowercase()
        SymptomGuide.emergencySign(text)?.let {
            return "Bạn vừa nhắc tới \"$it\". Đây có thể là dấu hiệu cấp cứu. Gọi 115 hoặc tới khoa cấp cứu gần nhất ngay, đừng chờ lịch hẹn.\n\n" +
                "Trong lúc chờ: ngồi hoặc nằm tư thế dễ thở, nới lỏng quần áo, không tự lái xe và nhờ người ở bên cạnh.\n\n$DISCLAIMER"
        }
        answer(text)?.let { return PREFIX + it }
        openTopic(userMessages.dropLast(1))?.let { (topic, story) -> return analyse(topic, story + text, specialties) }
        topicOf(text)?.let { return ask(it) }
        if (contains(text, listOf("liều", "thuốc"))) return PREFIX + MEDICINE_ANSWER
        if (contains(text, listOf("khi nào cần", "khi nào nên", "đi khám"))) return PREFIX + WHEN_ANSWER
        return "Mình chưa có câu trả lời cho câu này. Hãy mô tả triệu chứng, ví dụ \"tôi bị ho 3 ngày\", mình sẽ hỏi thêm rồi gợi ý hướng xử lý. " +
            "Bạn cũng có thể hỏi về đặt lịch, BHYT, kết quả hoặc thuốc. Cần gặp người thật, gọi 1900 8866."
    }

    private fun contains(text: String, keys: List<String>) = keys.any { SymptomGuide.sameAccent(text, it) in text }

    private fun answer(text: String): String? = answers.firstOrNull { (keys, _) -> contains(text, keys) }?.second

    /** Chủ đề vừa được hỏi thêm mà người dùng chưa trả lời, kèm câu mô tả ban đầu. */
    private fun openTopic(messages: List<String>): Pair<SymptomTopic, List<String>>? {
        var open: Pair<SymptomTopic, List<String>>? = null
        messages.map(String::lowercase).forEach { message ->
            open = if (open != null || SymptomGuide.emergencySign(message) != null || answer(message) != null) null
            else topicOf(message)?.let { it to listOf(message) }
        }
        return open
    }

    fun reply(question: String, specialties: List<String>): String = reply(listOf(question), specialties)

    private fun ask(topic: SymptomTopic): String =
        "Mình hỏi thêm vài điều về ${topic.name} để tư vấn sát hơn:\n" +
            topic.questions.mapIndexed { index, question -> "${index + 1}. $question" }.joinToString("\n") +
            "\n\nBạn trả lời chung trong một tin nhắn cũng được. Nếu có ${topic.redFlags}, hãy gọi 115 ngay."

    private fun analyse(topic: SymptomTopic, story: List<String>, specialties: List<String>): String {
        val text = story.joinToString(". ")
        val warnings = buildList {
            if (SymptomGuide.mentions(text, "sốt") && topic.name != "sốt") add("có sốt")
            if (listOf("khó thở", "ra máu", "phân đen", "tê yếu").any { SymptomGuide.mentions(text, it) }) add("có dấu hiệu nặng")
            if (Regex("""(\d+)\s*(tuần|tháng|tuan|thang)""").containsMatchIn(text)) add("kéo dài")
        }
        val advice = when {
            "có dấu hiệu nặng" in warnings -> "Bạn nên đi khám trong hôm nay."
            warnings.isNotEmpty() -> "Vì ${warnings.joinToString(", ")}, bạn nên đi khám sớm trong 1-2 ngày."
            else -> "Theo dõi 2-3 ngày. Không đỡ hoặc nặng lên thì đi khám."
        }
        val booking = specialties.firstOrNull { it.contains(topic.specialty, ignoreCase = true) }
            ?.let { "MedCare có chuyên khoa $it, bạn đặt khám được ngay." }
            ?: "Chuyên khoa phù hợp: ${topic.specialty}. Bấm Bệnh viện gần tôi để tìm nơi khám."
        fun list(items: List<String>) = items.joinToString("\n") { "• $it" }
        return "Nguyên nhân có thể gặp:\n${list(topic.causes)}\n\nXử lý ban đầu:\n${list(topic.firstSteps)}\n\n" +
            "$advice $booking\n\nGọi 115 nếu có: ${topic.redFlags}.\n\n$DISCLAIMER"
    }

    /** Chuyên khoa hợp với câu chuyện đang kể, dùng để lọc bệnh viện gần nhất. */
    fun specialtyFor(userMessages: List<String>): String =
        userMessages.asReversed().firstNotNullOfOrNull { topicOf(it.lowercase())?.specialty } ?: FacilityDirectory.GENERAL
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
