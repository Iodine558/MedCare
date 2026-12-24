package com.example.medcare

import com.example.medcare.data.BillingRules
import com.example.medcare.data.FacilityDirectory
import com.example.medcare.data.GeoPoint
import com.example.medcare.data.HealthGuide
import com.example.medcare.data.HealthInsurance
import com.example.medcare.data.HospitalMap
import com.example.medcare.data.MedicationPhase
import com.example.medcare.data.PrescriptionSchedule
import com.example.medcare.data.QueueRules
import com.example.medcare.data.QueueSlot
import com.example.medcare.data.RevenuePeriod
import com.example.medcare.data.RevenueReport
import com.example.medcare.data.RevenueRow
import com.example.medcare.data.ReviewRules
import com.example.medcare.data.ReviewStatus
import com.example.medcare.data.SymptomGuide
import com.example.medcare.data.XrayAdvisor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CareRulesTest {
    private val day = LocalDate.of(2026, 12, 24)

    @Test
    fun medicationCourseCountsBothFirstAndLastDay() {
        assertEquals(5, PrescriptionSchedule.parseDays("1 viên x 2 lần/ngày x 5 ngày (tổng 10 viên)"))
        assertNull(PrescriptionSchedule.parseDays("500mg khi cần"))
        assertEquals(day.plusDays(4), PrescriptionSchedule.endDate(day, 5))
        assertEquals(MedicationPhase.UPCOMING, PrescriptionSchedule.phase(day.plusDays(1), 5, day))
        assertEquals(MedicationPhase.ACTIVE, PrescriptionSchedule.phase(day.minusDays(4), 5, day))
        assertEquals(MedicationPhase.FINISHED, PrescriptionSchedule.phase(day.minusDays(5), 5, day))
        assertEquals(MedicationPhase.AS_NEEDED, PrescriptionSchedule.phase(day, null, day))
    }

    @Test
    fun xrayIsSuggestedForChestSymptomsOnly() {
        assertTrue(XrayAdvisor.isSuggested("Ho kéo dài, đau ngực"))
        assertFalse(XrayAdvisor.isSuggested("Đau bụng, không ho"))
        assertFalse(XrayAdvisor.isSuggested("Khám cho mẹ"))
        assertTrue(XrayAdvisor.isXray(XrayAdvisor.ORDER_NAME))
    }

    @Test
    fun absentPatientMovesBehindTwoPeople() {
        val line = (1..5).map { QueueSlot(it.toLong(), 100 + it, 100.0 + it) }
        fun orderAfter(id: Long) = line.map { if (it.appointmentId == id) it.copy(order = QueueRules.pushBack(line, id)!!) else it }
            .sortedBy { it.order }.map { it.appointmentId }
        assertEquals(listOf(2L, 3L, 1L, 4L, 5L), orderAfter(1))
        assertEquals(listOf(1L, 2L, 3L, 5L, 4L), orderAfter(4))
        assertNull(QueueRules.pushBack(line, 5))
        assertEquals(1L, QueueRules.remainingSeconds(1_001, 1_000))
        assertEquals(0L, QueueRules.remainingSeconds(1_000, 2_000))
    }

    @Test
    fun lowRatingNeedsReasonAndEvidence() {
        val reason = listOf(ReviewRules.LOW_RATING_REASONS.first())
        assertNull(ReviewRules.submitError(5, emptyList(), "", 0))
        assertNotNull(ReviewRules.submitError(2, emptyList(), "", 1))
        assertNotNull(ReviewRules.submitError(2, reason, "", 0))
        assertNull(ReviewRules.submitError(2, reason, "", 1))
        assertEquals(ReviewStatus.APPROVED, ReviewRules.initialStatus(3, false))
        assertEquals(ReviewStatus.PENDING, ReviewRules.initialStatus(2, false))
        assertEquals(ReviewStatus.PENDING, ReviewRules.initialStatus(5, true))
        assertNull(ReviewRules.mediaError("image/png", ReviewRules.MAX_IMAGE_BYTES, null))
        assertNotNull(ReviewRules.mediaError("image/png", ReviewRules.MAX_IMAGE_BYTES + 1, null))
        assertNotNull(ReviewRules.mediaError("video/mp4", 1_000, 31_000))
        assertNotNull(ReviewRules.mediaError("application/pdf", 1_000, null))
    }

    @Test
    fun insuranceSplitDependsOnCardAndVisitDay() {
        val card = HealthInsurance("DN4010123456789", "2026-01-01", "2026-12-31", null)
        assertEquals(80, BillingRules.coverage(true, card, day))
        assertEquals(0, BillingRules.coverage(false, card, day))
        assertEquals(0, BillingRules.coverage(true, null, day))
        assertEquals(0, BillingRules.coverage(true, card, LocalDate.of(2027, 1, 1)))
        val split = BillingRules.split(150_000, 80)
        assertEquals(120_000, split.insurance)
        assertEquals(30_000, split.patient)
    }

    @Test
    fun revenuePeriodsKeepEveryPaidAmountOnce() {
        val rows = (1..31).map { RevenueRow(LocalDate.of(2026, 12, it), 100, 50) } + RevenueRow(LocalDate.of(2026, 9, 30), 7, 0)
        val month = RevenueReport.buckets(RevenuePeriod.MONTH, day, rows)
        assertEquals(listOf("1-7", "8-14", "15-21", "22-28", "29-31"), month.map { it.label })
        assertEquals(31 * 150L, month.sumOf { it.total })
        assertEquals(listOf("T10", "T11", "T12"), RevenueReport.buckets(RevenuePeriod.QUARTER, day, rows).map { it.label })
        assertEquals(31 * 150L + 7, RevenueReport.buckets(RevenuePeriod.YEAR, day, rows).sumOf { it.total })
        assertEquals("Quý 4/2026", RevenueReport.title(RevenuePeriod.QUARTER, day))
        assertEquals("29", RevenueReport.buckets(RevenuePeriod.MONTH, LocalDate.of(2028, 2, 1), rows).last().label)
    }

    @Test
    fun everyHospitalPlaceIsReachableFromEveryGate() {
        for (start in HospitalMap.starts) for (place in HospitalMap.places - start) {
            val route = HospitalMap.route(start, place)
            assertEquals(place.pin, route.points.last())
            assertEquals("Tới ${place.name}", route.steps.last())
            assertTrue(route.points.all { it.x in 0f..HospitalMap.WIDTH && it.y in 0f..HospitalMap.HEIGHT })
        }
        assertEquals("cardio", HospitalMap.forSpecialty("Tim mạch").id)
        assertEquals("ent", HospitalMap.forSpecialty("Tai mũi họng").id)
        assertEquals("clinic", HospitalMap.forSpecialty("Nội tổng quát").id)
    }

    @Test
    fun nearestFacilitiesAreSortedAndMatchTheSpecialty() {
        val here = requireNotNull(FacilityDirectory.findPlace("Quận 1, TP.HCM"))
        val found = FacilityDirectory.nearest(here, "Tim mạch")
        assertTrue(found.isNotEmpty())
        assertEquals(found.sortedBy { it.kilometers }, found)
        assertNull(FacilityDirectory.findPlace("nơi nào đó"))
        assertEquals(1_137.0, FacilityDirectory.distanceKm(GeoPoint(21.0278, 105.8342), GeoPoint(10.7769, 106.7009)), 15.0)
    }

    @Test
    fun symptomsTypedWithoutAccentsAreStillUnderstood() {
        assertEquals("đau ngực", SymptomGuide.emergencySign("toi bi dau nguc"))
        assertNull(SymptomGuide.emergencySign("khong bi dau nguc"))
        assertTrue(XrayAdvisor.isSuggested("Ho co dom"))
        assertTrue(HealthGuide.reply("huy lich the nao", emptyList()).contains("Hủy lịch"))
        val story = listOf("toi bi ho", "co dom, 2 tuan roi")
        assertTrue(HealthGuide.reply(story, emptyList()).contains("kéo dài"))
    }

    @Test
    fun assistantAsksFirstThenExplainsAndAlwaysEscalatesEmergencies() {
        val first = HealthGuide.reply(listOf("Tôi bị ho 3 ngày"), listOf("Hô hấp"))
        assertTrue(first.contains("1. ") && first.contains("115"))
        val second = HealthGuide.reply(listOf("Tôi bị ho 3 ngày", "ho có đờm, sốt nhẹ"), listOf("Hô hấp"))
        assertTrue(second.contains("Nguyên nhân có thể gặp") && second.contains("Xử lý ban đầu"))
        assertTrue(second.contains("tham khảo"))
        assertTrue(HealthGuide.reply("tôi đau ngực và khó thở", emptyList()).contains("115"))
        assertEquals("Hô hấp", HealthGuide.specialtyFor(listOf("Tôi bị ho 3 ngày", "có đờm")))
    }
}
