package com.example.medcare.data

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val latitude: Double, val longitude: Double)

data class CareFacility(
    val name: String,
    val address: String,
    val point: GeoPoint,
    val specialties: Set<String>
)

data class NearbyFacility(val facility: CareFacility, val kilometers: Double)

/** Danh bạ bệnh viện công lớn. Tọa độ gần đúng, chỉ dùng để xếp thứ tự; chỉ đường luôn theo tên và địa chỉ. */
object FacilityDirectory {
    const val GENERAL = "Đa khoa"
    val specialties = listOf(GENERAL, "Tim mạch", "Hô hấp", "Nhi khoa", "Tai mũi họng", "Da liễu", "Tiêu hóa", "Thần kinh")

    private val allSpecialties = specialties.toSet()
    private val adultGeneral = allSpecialties - "Nhi khoa"

    private val facilities = listOf(
        CareFacility("Bệnh viện Chợ Rẫy", "201B Nguyễn Chí Thanh, Quận 5, TP.HCM", GeoPoint(10.7579, 106.6594), adultGeneral),
        CareFacility("Bệnh viện Đại học Y Dược TP.HCM", "215 Hồng Bàng, Quận 5, TP.HCM", GeoPoint(10.7554, 106.6647), allSpecialties),
        CareFacility("Bệnh viện Nhân dân 115", "527 Sư Vạn Hạnh, Quận 10, TP.HCM", GeoPoint(10.7744, 106.6670), adultGeneral),
        CareFacility("Bệnh viện Nhân dân Gia Định", "1 Nơ Trang Long, Bình Thạnh, TP.HCM", GeoPoint(10.8034, 106.6942), adultGeneral),
        CareFacility("Bệnh viện Thống Nhất", "1 Lý Thường Kiệt, Tân Bình, TP.HCM", GeoPoint(10.7918, 106.6536), adultGeneral),
        CareFacility("Viện Tim TP.HCM", "4 Dương Quang Trung, Quận 10, TP.HCM", GeoPoint(10.7737, 106.6660), setOf("Tim mạch")),
        CareFacility("Bệnh viện Phạm Ngọc Thạch", "120 Hồng Bàng, Quận 5, TP.HCM", GeoPoint(10.7562, 106.6655), setOf("Hô hấp")),
        CareFacility("Bệnh viện Nhi Đồng 1", "341 Sư Vạn Hạnh, Quận 10, TP.HCM", GeoPoint(10.7688, 106.6702), setOf("Nhi khoa")),
        CareFacility("Bệnh viện Tai Mũi Họng TP.HCM", "155B Trần Quốc Thảo, Quận 3, TP.HCM", GeoPoint(10.7855, 106.6836), setOf("Tai mũi họng")),
        CareFacility("Bệnh viện Da Liễu TP.HCM", "2 Nguyễn Thông, Quận 3, TP.HCM", GeoPoint(10.7766, 106.6862), setOf("Da liễu")),
        CareFacility("Bệnh viện Bạch Mai", "78 Giải Phóng, Đống Đa, Hà Nội", GeoPoint(21.0003, 105.8412), allSpecialties),
        CareFacility("Bệnh viện Hữu nghị Việt Đức", "40 Tràng Thi, Hoàn Kiếm, Hà Nội", GeoPoint(21.0283, 105.8470), setOf(GENERAL, "Tiêu hóa", "Thần kinh", "Tim mạch")),
        CareFacility("Bệnh viện Đại học Y Hà Nội", "1 Tôn Thất Tùng, Đống Đa, Hà Nội", GeoPoint(21.0031, 105.8306), allSpecialties),
        CareFacility("Bệnh viện Tim Hà Nội", "92 Trần Hưng Đạo, Hoàn Kiếm, Hà Nội", GeoPoint(21.0235, 105.8430), setOf("Tim mạch")),
        CareFacility("Bệnh viện Phổi Trung ương", "463 Hoàng Hoa Thám, Ba Đình, Hà Nội", GeoPoint(21.0424, 105.8130), setOf("Hô hấp")),
        CareFacility("Bệnh viện Nhi Trung ương", "18/879 La Thành, Đống Đa, Hà Nội", GeoPoint(21.0256, 105.8081), setOf("Nhi khoa")),
        CareFacility("Bệnh viện Tai Mũi Họng Trung ương", "78 Giải Phóng, Đống Đa, Hà Nội", GeoPoint(21.0010, 105.8400), setOf("Tai mũi họng")),
        CareFacility("Bệnh viện Da liễu Trung ương", "15A Phương Mai, Đống Đa, Hà Nội", GeoPoint(21.0035, 105.8389), setOf("Da liễu")),
        CareFacility("Bệnh viện Đà Nẵng", "124 Hải Phòng, Hải Châu, Đà Nẵng", GeoPoint(16.0727, 108.2157), adultGeneral),
        CareFacility("Bệnh viện Trung ương Huế", "16 Lê Lợi, Huế", GeoPoint(16.4626, 107.5877), allSpecialties),
        CareFacility("Bệnh viện Đa khoa Trung ương Cần Thơ", "315 Nguyễn Văn Linh, Ninh Kiều, Cần Thơ", GeoPoint(10.0288, 105.7553), adultGeneral)
    )

    /** Dùng khi máy không tra được địa chỉ người dùng nhập. */
    private val places = listOf(
        listOf("thủ đức") to GeoPoint(10.8494, 106.7537),
        listOf("bình thạnh") to GeoPoint(10.8106, 106.7091),
        listOf("tân bình", "tân phú") to GeoPoint(10.8015, 106.6526),
        listOf("gò vấp") to GeoPoint(10.8387, 106.6653),
        listOf("quận 7", "nhà bè") to GeoPoint(10.7340, 106.7216),
        listOf("bình chánh", "bình tân") to GeoPoint(10.7652, 106.6039),
        listOf("hồ chí minh", "hcm", "sài gòn", "quận 1", "quận 3") to GeoPoint(10.7769, 106.7009),
        listOf("cầu giấy") to GeoPoint(21.0362, 105.7906),
        listOf("hà đông") to GeoPoint(20.9714, 105.7788),
        listOf("long biên", "gia lâm") to GeoPoint(21.0364, 105.8938),
        listOf("hà nội") to GeoPoint(21.0285, 105.8542),
        listOf("đà nẵng") to GeoPoint(16.0544, 108.2022),
        listOf("huế") to GeoPoint(16.4637, 107.5909),
        listOf("cần thơ") to GeoPoint(10.0452, 105.7469),
        listOf("biên hòa", "đồng nai") to GeoPoint(10.9574, 106.8427),
        listOf("bình dương", "thủ dầu một") to GeoPoint(10.9804, 106.6519),
        listOf("vũng tàu") to GeoPoint(10.3460, 107.0843),
        listOf("nha trang", "khánh hòa") to GeoPoint(12.2388, 109.1967),
        listOf("hải phòng") to GeoPoint(20.8449, 106.6881)
    )

    fun findPlace(text: String): GeoPoint? {
        val query = text.lowercase()
        return places.firstOrNull { (names, _) ->
            names.any { Regex("(?<![\\p{L}\\d])${Regex.escape(it)}(?![\\p{L}\\d])").containsMatchIn(query) }
        }?.second
    }

    fun distanceKm(from: GeoPoint, to: GeoPoint): Double {
        val dLat = Math.toRadians(to.latitude - from.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(from.latitude)) * cos(Math.toRadians(to.latitude)) * sin(dLon / 2).pow(2)
        return 2 * 6371.0 * asin(sqrt(a))
    }

    /** Khớp tên chuyên khoa tự do như "Nội tổng quát" về nhóm trong danh bạ. */
    fun normalizeSpecialty(name: String?): String {
        val text = name.orEmpty().lowercase()
        return specialties.firstOrNull { text.contains(it.lowercase().substringBefore(" khoa")) } ?: GENERAL
    }

    fun nearest(from: GeoPoint, specialty: String, limit: Int = 5): List<NearbyFacility> =
        facilities.filter { specialty in it.specialties }
            .map { NearbyFacility(it, distanceKm(from, it.point)) }
            .sortedBy { it.kilometers }
            .take(limit)
}
