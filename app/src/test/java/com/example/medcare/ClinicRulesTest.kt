package com.example.medcare

import com.example.medcare.data.Allergy
import com.example.medcare.data.AppointmentStatus
import com.example.medcare.data.AuditLogCsv
import com.example.medcare.data.AuditLogEntry
import com.example.medcare.data.HealthGuide
import com.example.medcare.data.InsuranceBenefit
import com.example.medcare.data.LabGuide
import com.example.medcare.data.SymptomGuide
import com.example.medcare.data.ClinicLabels
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.LabFlag
import com.example.medcare.data.LabReference
import com.example.medcare.data.MedicationSafety
import com.example.medcare.data.ProfileValidation
import com.example.medcare.data.SafetyLevel
import com.example.medcare.data.VitalLevel
import com.example.medcare.data.VitalSigns
import com.example.medcare.data.Vitals
import com.example.medcare.data.newRecordCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ClinicRulesTest {
    private val today = LocalDate.of(2026, 12, 22)

    @Test
    fun personNamesRejectDigitsButKeepVietnameseLetters() {
        assertNull(ProfileValidation.nameError("Nguyễn Thị Ánh"))
        assertNotNull(ProfileValidation.nameError("12"))
        assertNotNull(ProfileValidation.nameError("A"))
    }

    @Test
    fun insuranceCoverageFollowsTheThirdCharacter() {
        assertEquals(100, InsuranceBenefit.coveragePercent("TE1790000000001"))
        assertEquals(95, InsuranceBenefit.coveragePercent("HN3790000000001"))
        assertEquals(80, InsuranceBenefit.coveragePercent("gd4 79 0000000001"))
        assertEquals(80, InsuranceBenefit.coveragePercent("7900000001"))
    }

    @Test
    fun symptomGuideFlagsEmergenciesAndMatchesWholeWords() {
        val specialties = listOf("Nội tổng quát", "Tim mạch", "Nhi khoa")
        assertEquals("đau ngực", SymptomGuide.emergencySign("Tôi Đau Ngực từ sáng"))
        assertNull(SymptomGuide.emergencySign("đau đầu nhẹ"))
        assertEquals("Tim mạch", SymptomGuide.suggestSpecialty("hay hồi hộp", specialties))
        assertNull(SymptomGuide.suggestSpecialty("cho tôi khám tổng quát", specialties))
    }

    @Test
    fun healthGuideEscalatesBeforeAnsweringAndNeverInventsAnswers() {
        assertTrue(HealthGuide.reply("Đang uống thuốc thì bị co giật", emptyList()).contains("115"))
        assertTrue(HealthGuide.reply("Cách hủy lịch?", emptyList()).contains("Hủy lịch"))
        assertTrue(HealthGuide.reply("abc", emptyList()).contains("chưa có câu trả lời"))
        assertNotNull(LabGuide.explain("Glucose máu"))
        assertNull(LabGuide.explain("Chụp X-quang ngực"))
    }

    @Test
    fun auditCsvEscapesQuotesAndFormulas() {
        val csv = AuditLogCsv.build(
            listOf(AuditLogEntry(1L, 2L, "=cmd()", "LOCK_ACCOUNT", "ACCOUNT", "3", "Khóa \"thử\", xong", "2026-12-22T08:00:00"))
        )
        assertTrue(csv.contains("\"'=cmd()\""))
        assertTrue(csv.contains("\"Khóa \"\"thử\"\", xong\""))
        assertTrue(csv.contains("\"Khóa tài khoản\""))
    }

    @Test
    fun parsesEveryStoredAppointmentFormat() {
        listOf(
            "2026-12-22T09:00:00", "2026-12-22T09:00", "2026-12-22 09:00",
            "2026-12-22 09:00 - 09:30", "2026-12-22T09:00:00.000Z"
        ).forEach {
            val moment = requireNotNull(ClinicSchedule.parse(it)) { it }
            assertEquals("2026-12-22", moment.dateIso)
            assertEquals("09:00 - 09:30", moment.timeRange)
        }
        assertNull(ClinicSchedule.parse("hôm nay"))
        assertNull(ClinicSchedule.parse("2026-13-40T09:00"))
        assertEquals("2026-12-22T09:00:00", ClinicSchedule.toStorageTime("2026-12-22", "09:00 - 09:30"))
    }

    @Test
    fun bookableDaysNeverOfferPastTimes() {
        val lateEvening = LocalDateTime.of(2026, 12, 22, 21, 5)
        assertEquals(LocalDate.of(2026, 12, 23), ClinicSchedule.bookableDays(lateEvening).first())
        val noon = LocalDateTime.of(2026, 12, 22, 12, 0)
        assertEquals(today, ClinicSchedule.bookableDays(noon).first())
        assertEquals("13:30 - 14:00", ClinicSchedule.openSlots(today, noon).first().timeRange)
        val sunday = LocalDate.of(2026, 12, 27)
        assertTrue(ClinicSchedule.openSlots(sunday, noon).all { it.session == "Buổi sáng" })
    }

    @Test
    fun appointmentTransitionsFollowClinicFlow() {
        assertTrue(AppointmentStatus.canCheckIn("DA_XAC_NHAN", "2026-12-22T09:00", today))
        assertFalse(AppointmentStatus.canCheckIn("DA_XAC_NHAN", "2026-12-23T09:00", today))
        assertFalse(AppointmentStatus.canCheckIn("DA_HUY", "2026-12-22T09:00", today))
        assertEquals("Quá hạn", AppointmentStatus.displayLabel("DA_XAC_NHAN", "2026-12-20T09:00", today))
        assertEquals("Hoàn thành", AppointmentStatus.displayLabel("HOAN_THANH", "2026-12-20T09:00", today))
        assertTrue(AppointmentStatus.canAdvance("DA_CHECK_IN", "DANG_KHAM"))
        assertFalse(AppointmentStatus.canAdvance("DA_XAC_NHAN", "HOAN_THANH"))
        assertFalse(AppointmentStatus.canAdvance("HOAN_THANH", "DA_HUY"))
        assertFalse(AppointmentStatus.canPatientCancel("DA_CHECK_IN", "2026-12-22T09:00", today))
    }

    @Test
    fun doctorOnlySeesSupportedNextStatuses() {
        listOf("DA_DAT", "DA_XAC_NHAN", "CHO_KHAM", "CHO_CHECK_IN").forEach {
            assertEquals(it, listOf("DA_CHECK_IN", "DA_HUY"), AppointmentStatus.nextStatuses(it))
        }
        listOf("DA_CHECK_IN", "DANG_CHO_KHAM").forEach {
            assertEquals(it, listOf("DANG_KHAM", "DA_HUY"), AppointmentStatus.nextStatuses(it))
        }
        assertEquals(listOf("HOAN_THANH", "DA_HUY"), AppointmentStatus.nextStatuses("DANG_KHAM"))
        // Lượt đã kết thúc hoặc trạng thái lạ thì không đổi được nữa.
        listOf("HOAN_THANH", "DA_HUY", "KHONG_CO").forEach {
            assertTrue(it, AppointmentStatus.nextStatuses(it).isEmpty())
        }
    }

    @Test
    fun penicillinAllergyWarnsAcrossTheDrugGroup() {
        val allergies = listOf(Allergy(1, 1, "Penicillin", "Phát ban", "Nang"))
        assertEquals(SafetyLevel.CRITICAL, MedicationSafety.allergyAlerts("Penicillin V 500mg", "Penicillin", allergies).single().level)
        assertEquals(SafetyLevel.CRITICAL, MedicationSafety.allergyAlerts("Amoxicillin 500mg", "Amoxicillin", allergies).single().level)
        assertEquals(SafetyLevel.CAUTION, MedicationSafety.allergyAlerts("Cefuroxime 500mg", "Cefuroxime", allergies).single().level)
        assertTrue(MedicationSafety.allergyAlerts("Paracetamol 500mg", "Paracetamol", allergies).isEmpty())
        assertTrue(MedicationSafety.allergyAlerts("Penicillin V 500mg", "Penicillin", emptyList()).isEmpty())
    }

    @Test
    fun duplicateIngredientsAreReported() {
        assertEquals(1, MedicationSafety.duplicateAlerts("Efferalgan 500mg", "Paracetamol", listOf("Paracetamol 500mg")).size)
        assertEquals(1, MedicationSafety.duplicateAlerts("Meloxicam 7.5mg", "Meloxicam", listOf("Ibuprofen 400mg")).size)
        assertTrue(MedicationSafety.duplicateAlerts("Vitamin C 500mg", "Acid Ascorbic", listOf("Paracetamol 500mg")).isEmpty())
    }

    @Test
    fun vitalSignsAreClassified() {
        val normal = VitalSigns.assess(Vitals(120, 78, 72, 36.8, 5.4, 60.0, 165.0, 98))
        assertEquals(6, normal.size)
        assertTrue(normal.all { it.level == VitalLevel.NORMAL })
        assertEquals(22.0, VitalSigns.bmi(Vitals(weight = 60.0, height = 165.0))!!, 0.05)
        assertEquals(VitalLevel.ALERT, VitalSigns.assess(Vitals(bpSystolic = 185, bpDiastolic = 95)).single().level)
        assertEquals(VitalLevel.ALERT, VitalSigns.assess(Vitals(spo2 = 88)).single().level)
        assertTrue(VitalSigns.assess(Vitals()).isEmpty())
    }

    @Test
    fun labValuesAreComparedWithReferenceRange() {
        assertEquals(LabFlag.LOW, LabReference.evaluate("7.2", "12-16"))
        assertEquals(LabFlag.NORMAL, LabReference.evaluate("13,5", "12 - 16"))
        assertEquals(LabFlag.HIGH, LabReference.evaluate("6.1", "< 5.7"))
        assertEquals(LabFlag.NORMAL, LabReference.evaluate("5.7", "<= 5.7"))
        assertEquals(LabFlag.LOW, LabReference.evaluate("30", "> 40"))
        assertNull(LabReference.evaluate("Không phát hiện bất thường", null))
    }

    @Test
    fun profileFieldsAreValidated() {
        assertNull(ProfileValidation.dateError("18/04/1995", "Ngày sinh", false, today))
        assertNotNull(ProfileValidation.dateError("31/02/1995", "Ngày sinh", false, today))
        assertNotNull(ProfileValidation.dateError("01/01/2030", "Ngày sinh", false, today))
        assertEquals("1995-04-18", ProfileValidation.toIsoDate("18/04/1995"))
        assertNull(ProfileValidation.phoneError("0900000001"))
        assertNotNull(ProfileValidation.phoneError("12345"))
        assertNull(ProfileValidation.insuranceCardError("DN4797912345678"))
        assertNotNull(ProfileValidation.insuranceCardError("ABC"))
    }

    @Test
    fun accountProvisionAndPatientProfileValidationRejectInvalidRequiredFields() {
        assertNull(
            ProfileValidation.validateAccountProvision(
                displayName = "Nguyễn Minh An",
                username = "minh.an",
                identifier = "BN-001",
                password = "Password123",
                roleCode = "PATIENT"
            )
        )
        assertNotNull(
            ProfileValidation.validateAccountProvision(
                displayName = "",
                username = "minh.an",
                identifier = "BN-001",
                password = "Password123",
                roleCode = "PATIENT"
            )
        )
        assertNotNull(
            ProfileValidation.validateAccountProvision(
                displayName = "Bệnh nhân 1",
                username = "minh.an",
                identifier = "BN-001",
                password = "Password123",
                roleCode = "PATIENT"
            )
        )
        assertNotNull(
            ProfileValidation.validateAccountProvision(
                displayName = "Nguyễn Minh An",
                username = "minh an",
                identifier = "BN-001",
                password = "Password123",
                roleCode = "PATIENT"
            )
        )
        assertNotNull(
            ProfileValidation.validateAccountProvision(
                displayName = "BS. Lê Thu Hà",
                username = "bs.thuha",
                identifier = "BS-001",
                password = "Password123",
                roleCode = "DOCTOR",
                profileCode = "",
                specialty = "Nội khoa"
            )
        )

        assertNull(
            ProfileValidation.validatePatientProfile(
                fullName = "Trần Gia Bảo",
                identityCard = "079192005678",
                dateOfBirth = "1988-09-22",
                gender = "Nam",
                phone = "0900000002",
                today = today
            )
        )
        assertNotNull(ProfileValidation.validatePatientProfile(fullName = "   ", today = today))
        assertNotNull(ProfileValidation.validatePatientProfile(fullName = "BN 01", today = today))
        assertNotNull(ProfileValidation.validatePatientProfile(fullName = "Trần Gia Bảo", identityCard = "123", today = today))
        assertNotNull(ProfileValidation.validatePatientProfile(fullName = "Trần Gia Bảo", phone = "123", today = today))
        assertNotNull(ProfileValidation.validatePatientProfile(fullName = "Trần Gia Bảo", dateOfBirth = "2030-01-01", today = today))
        assertNotNull(ProfileValidation.validatePatientProfile(fullName = "Trần Gia Bảo", gender = "Unknown", today = today))
    }

    @Test
    fun recordCodesDoNotCollideAndMoneyIsReadable() {
        assertEquals(500, List(500) { newRecordCode("APT") }.toSet().size)
        assertEquals("350.000 đ", ClinicLabels.money(350000))
        assertEquals("0 đ", ClinicLabels.money(0))
    }
}
