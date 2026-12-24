package com.example.medcare.data

import kotlin.math.hypot

/** Tọa độ theo điểm ảnh của `res/drawable-nodpi/hospital_map.jpg`. */
data class MapPoint(val x: Float, val y: Float)

data class HospitalPlace(
    val id: String,
    val name: String,
    val floor: String,
    val building: String,
    val pin: MapPoint,
    internal val node: String,
    internal val keywords: List<String> = emptyList()
)

data class HospitalRoute(val points: List<MapPoint>, val steps: List<String>)

object HospitalMap {
    const val WIDTH = 1152f
    const val HEIGHT = 891f

    private val nodes = mapOf(
        "gate1" to MapPoint(45f, 712f), "gate2" to MapPoint(755f, 825f), "gate3" to MapPoint(1050f, 400f),
        "front" to MapPoint(240f, 725f), "road" to MapPoint(345f, 782f), "roadGate2" to MapPoint(755f, 782f),
        "parking" to MapPoint(490f, 800f), "roadParking" to MapPoint(490f, 782f),
        "main" to MapPoint(225f, 660f), "mainC" to MapPoint(262f, 622f), "mainB" to MapPoint(285f, 487f), "mainA" to MapPoint(285f, 385f),
        "aObs" to MapPoint(575f, 385f), "obs" to MapPoint(575f, 360f), "aEast" to MapPoint(738f, 385f),
        "bMid" to MapPoint(615f, 487f), "ent" to MapPoint(615f, 465f), "xray" to MapPoint(615f, 535f), "bEast" to MapPoint(745f, 487f),
        "cPharm" to MapPoint(505f, 624f), "pharm" to MapPoint(505f, 655f), "cEast" to MapPoint(640f, 626f), "admin" to MapPoint(745f, 645f),
        "north" to MapPoint(735f, 298f), "surgery" to MapPoint(800f, 305f),
        "infectEast" to MapPoint(742f, 440f), "infect" to MapPoint(800f, 447f),
        "cardioEast" to MapPoint(748f, 545f), "cardio" to MapPoint(800f, 548f)
    )

    private val edges = listOf(
        "gate1" to "front", "front" to "main", "front" to "road", "road" to "roadParking", "roadParking" to "roadGate2",
        "roadParking" to "parking", "roadGate2" to "gate2", "main" to "mainC", "mainC" to "mainB", "mainB" to "mainA",
        "mainA" to "aObs", "aObs" to "obs", "aObs" to "aEast", "mainB" to "bMid", "bMid" to "ent", "bMid" to "xray",
        "bMid" to "bEast", "mainC" to "cPharm", "cPharm" to "pharm", "cPharm" to "cEast", "cEast" to "admin",
        "north" to "surgery", "north" to "aEast", "aEast" to "infectEast", "infectEast" to "infect", "infectEast" to "bEast",
        "bEast" to "cardioEast", "cardioEast" to "cardio", "cardioEast" to "admin", "gate3" to "aEast"
    )

    /** Câu chỉ dẫn khi đi qua một điểm mốc; điểm không có tên được bỏ qua. */
    private val landmarks = mapOf(
        "front" to "Đi tới sân trước tòa khám bệnh, chỗ biển Cấp cứu",
        "roadGate2" to "Đi thẳng vào sân, rẽ theo đường nội bộ trước vườn hoa",
        "roadParking" to "Đi dọc đường nội bộ, ngang qua nhà giữ xe",
        "main" to "Vào sảnh tầng trệt tòa khám bệnh",
        "aObs" to "Theo hành lang có mái phía trên, sang dãy Khoa Sản",
        "bMid" to "Theo hành lang có mái ở giữa, đi về phía dãy X-quang và Tai Mũi Họng",
        "cPharm" to "Theo hành lang có mái phía dưới, đi về phía nhà thuốc",
        "bEast" to "Tới trục hành lang dọc phía đông",
        "aEast" to "Tới đầu hành lang phía trên, chỗ giao với trục dọc",
        "admin" to "Đi qua Khu hành chính"
    )

    val places = listOf(
        HospitalPlace("reception", "Quầy tiếp đón, thu ngân", "Tầng trệt", "Tòa khám bệnh", MapPoint(225f, 600f), "main", listOf("tiếp đón", "thu ngân", "viện phí", "bhyt")),
        HospitalPlace("clinic", "Khoa Khám bệnh", "Tầng trệt", "Tòa khám bệnh", MapPoint(230f, 530f), "main", listOf("nội tổng quát", "đa khoa", "khám bệnh")),
        HospitalPlace("cardio", "Khoa Tim mạch - Lão học", "Tầng 1", "Dãy Nội tổng hợp", MapPoint(860f, 535f), "cardio", listOf("tim")),
        HospitalPlace("ent", "Khoa Tai Mũi Họng (Liên chuyên khoa)", "Tầng 1", "Dãy Liên chuyên khoa - Nhi", MapPoint(560f, 440f), "ent", listOf("tai mũi họng", "mắt", "răng", "da liễu")),
        HospitalPlace("xray", "Phòng chụp X-quang", "Tầng trệt", "Dãy Xét nghiệm - Chẩn đoán hình ảnh", MapPoint(670f, 550f), "xray", listOf("x-quang", "chẩn đoán hình ảnh", "siêu âm")),
        HospitalPlace("lab", "Khoa Xét nghiệm", "Tầng trệt", "Dãy Xét nghiệm - Chẩn đoán hình ảnh", MapPoint(560f, 550f), "xray", listOf("xét nghiệm")),
        HospitalPlace("children", "Khoa Nhi", "Tầng 1", "Dãy Liên chuyên khoa - Nhi", MapPoint(670f, 440f), "ent", listOf("nhi")),
        HospitalPlace("pharmacy", "Nhà thuốc", "Tầng trệt", "Tòa Khoa Dược", MapPoint(505f, 650f), "pharm", listOf("nhà thuốc")),
        HospitalPlace("obstetrics", "Khoa Sản", "Tầng trệt, tầng 1 và 2", "Dãy Khoa Sản", MapPoint(575f, 335f), "obs", listOf("sản", "phụ khoa")),
        HospitalPlace("surgery", "Khoa Ngoại", "Tầng trệt", "Dãy Khoa Ngoại", MapPoint(840f, 303f), "surgery", listOf("ngoại")),
        HospitalPlace("infectious", "Khoa Truyền nhiễm", "Tầng trệt", "Dãy Truyền nhiễm", MapPoint(850f, 447f), "infect", listOf("truyền nhiễm")),
        HospitalPlace("emergency", "Cấp cứu", "Tầng trệt", "Tòa khám bệnh", MapPoint(225f, 680f), "front", listOf("cấp cứu")),
        HospitalPlace("admin", "Khu hành chính", "Tầng trệt", "Khu hành chính", MapPoint(745f, 638f), "admin"),
        HospitalPlace("parking", "Nhà giữ xe", "Tầng trệt", "Gần cổng số 2", MapPoint(490f, 822f), "parking")
    )

    val starts = listOf(
        HospitalPlace("gate1", "Cổng số 1", "", "", MapPoint(45f, 712f), "gate1"),
        HospitalPlace("gate2", "Cổng số 2", "", "", MapPoint(755f, 825f), "gate2"),
        HospitalPlace("gate3", "Cổng số 3", "", "", MapPoint(1050f, 400f), "gate3"),
        places.first()
    )

    fun place(id: String?): HospitalPlace? = places.firstOrNull { it.id == id }

    /** Khu khám của một chuyên khoa; chuyên khoa lạ được dẫn tới Khoa Khám bệnh. */
    fun forSpecialty(specialty: String?): HospitalPlace {
        val text = specialty.orEmpty().lowercase()
        return places.firstOrNull { place -> place.keywords.any(text::contains) } ?: requireNotNull(place("clinic"))
    }

    fun route(from: HospitalPlace, to: HospitalPlace): HospitalRoute {
        if (from.id == to.id) return HospitalRoute(listOf(to.pin), listOf("Bạn đang ở ngay ${to.name}"))
        val path = shortestPath(from.node, to.node)
        val points = listOf(from.pin) + path.map(nodes::getValue) + to.pin
        val steps = buildList {
            add("Xuất phát từ ${from.name}")
            path.drop(1).dropLast(1).mapNotNullTo(this) { landmarks[it] }
            add(
                when {
                    from.building.isNotEmpty() && from.building == to.building -> "Ở cùng ${to.building.lowercase()}, ${to.floor.lowercase()}"
                    to.floor.startsWith("Tầng 1") -> "Vào ${to.building}, lên tầng 1 bằng thang bộ hoặc thang máy"
                    else -> "Vào ${to.building}, ${to.floor.lowercase()}"
                }
            )
            add("Tới ${to.name}")
        }
        return HospitalRoute(points.filterIndexed { index, point -> index == 0 || point != points[index - 1] }, steps)
    }

    private fun shortestPath(start: String, end: String): List<String> {
        val distance = nodes.keys.associateWithTo(mutableMapOf()) { Float.MAX_VALUE }
        val previous = mutableMapOf<String, String>()
        val open = nodes.keys.toMutableSet()
        distance[start] = 0f
        while (open.isNotEmpty()) {
            val current = open.minBy(distance::getValue)
            if (current == end) break
            open -= current
            edges.mapNotNull { (a, b) -> if (a == current) b else if (b == current) a else null }.filter(open::contains).forEach { next ->
                val a = nodes.getValue(current)
                val b = nodes.getValue(next)
                val length = distance.getValue(current) + hypot(a.x - b.x, a.y - b.y)
                if (length < distance.getValue(next)) {
                    distance[next] = length
                    previous[next] = current
                }
            }
        }
        return generateSequence(end) { previous[it] }.toList().asReversed()
    }
}
