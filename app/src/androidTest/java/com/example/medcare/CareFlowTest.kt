package com.example.medcare

import android.content.ContentValues
import androidx.test.platform.app.InstrumentationRegistry
import com.example.medcare.data.AppointmentStatus
import com.example.medcare.data.BookingActionResult
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.LabResultOperationResult
import com.example.medcare.data.MediaVault
import com.example.medcare.data.MedCareDatabase
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.ReviewMedia
import com.example.medcare.data.ReviewRepository
import com.example.medcare.data.ReviewResult
import com.example.medcare.data.ReviewRules
import com.example.medcare.data.ReviewStatus
import com.example.medcare.data.XrayAdvisor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/** Hàng đợi vắng mặt, đơn thuốc có giờ kê, đánh giá có xác thực, viện phí và phân quyền ở chế độ demo. */
class CareFlowTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: MedCareDatabase
    private lateinit var repository: MedCareRepository
    private lateinit var bookings: BookingCheckInRepository
    private lateinit var reviews: ReviewRepository
    private var patient = 0L
    private var doctor = 0L
    private var admin = 0L
    private var patientId = 0L
    private var doctorId = 0L

    @Before
    fun setUp() {
        context.deleteDatabase(DATABASE)
        database = MedCareDatabase.forTesting(context, DATABASE)
        repository = MedCareRepository(database)
        bookings = BookingCheckInRepository(context, database, repository)
        reviews = ReviewRepository(context, repository, database)
        patient = login("BN-DEMO-002", "PATIENT")
        doctor = login("BS-DEMO-001", "DOCTOR")
        admin = login("QT-DEMO-001", "ADMIN")
        patientId = requireNotNull(repository.getPatientByAccountId(patient)).id
        doctorId = requireNotNull(repository.getDoctorByAccountId(doctor)).id
        // Bỏ lượt mẫu của hôm nay để thứ tự trong hàng đợi do bài kiểm tra quyết định.
        database.writableDatabase.execSQL("UPDATE appointments SET status = 'DA_HUY' WHERE appointment_time LIKE '${LocalDate.now()}%'")
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(DATABASE)
    }

    private fun login(identifier: String, role: String) = requireNotNull(repository.authenticate(identifier, "medcare123", role))

    private fun waiting(number: Int, insured: Boolean = false): Long = database.writableDatabase.insertOrThrow(
        "appointments", null,
        ContentValues().apply {
            put("appointment_code", "T-$number")
            put("patient_id", patientId)
            put("doctor_id", doctorId)
            put("appointment_time", "${LocalDate.now()}T08:${number - 100}0")
            put("status", AppointmentStatus.CHECKED_IN)
            put("queue_number", number)
            put("checked_in_at", "${LocalDate.now()}T07:30:00")
            put("reason", "Ho, đau ngực")
            put("use_insurance", if (insured) 1 else 0)
        }
    )

    private fun callOrder() = bookings.getClinicQueueForStaff(doctor)
        .filter { it.isToday && it.queueNumber != null && it.status == "DANG_CHO_KHAM" }.map { it.queueNumber }

    private fun finish(appointmentId: Long) = requireNotNull(
        repository.saveEncounter(doctor, patientId, null, appointmentId, "Ho", "Viêm phế quản", "Nghỉ ngơi", null, complete = true)
    )

    @Test
    fun absentPatientIsPushedBackOnlyAfterTheCountdown() {
        val first = waiting(101)
        waiting(102)
        waiting(103)
        waiting(104)
        assertTrue(bookings.markAbsent(doctor, first) is BookingActionResult.Success)
        assertTrue(bookings.markAbsent(doctor, first) is BookingActionResult.Error)
        assertEquals(listOf(101, 102, 103, 104), callOrder())
        val timeline = requireNotNull(bookings.getQueueTimeline(patient, first))
        assertNotNull(timeline.absentUntil)
        val next = bookings.callNextPatient(doctor) as BookingActionResult.Success
        assertEquals(102, next.data.queueNumber)

        bookings.settleAbsences(System.currentTimeMillis() + 11 * 60_000)
        assertEquals(listOf(103, 104, 101), callOrder())
        assertTrue(bookings.confirmReturned(patient, first) is BookingActionResult.Error)
        assertTrue(bookings.recall(doctor, first) is BookingActionResult.Success)
    }

    @Test
    fun patientWhoReturnsInTimeKeepsTheTurn() {
        val first = waiting(101)
        waiting(102)
        bookings.markAbsent(doctor, first)
        assertTrue(bookings.confirmReturned(patient, first) is BookingActionResult.Success)
        bookings.settleAbsences(System.currentTimeMillis() + 11 * 60_000)
        assertEquals(listOf(101, 102), callOrder())
    }

    @Test
    fun finishingTheVisitStampsPrescriptionsAndBillsOnce() {
        val visit = waiting(101, insured = true)
        requireNotNull(
            repository.createPrescription(
                doctor, patientId, "Paracetamol 500mg", "1 viên", "Sau ăn", appointmentId = visit,
                startDate = LocalDate.now().plusDays(1), durationDays = 5
            )
        )
        val encounterId = requireNotNull(repository.openEncounterId(doctor, patientId, visit))
        val order = requireNotNull(
            repository.createLabOrder(doctor, patientId, encounterId, "CHAN_DOAN_HINH_ANH", XrayAdvisor.ORDER_NAME)
        )
        assertTrue(
            repository.saveLabResult(doctor, patientId, order, "Phổi sáng đều", imageRef = MediaVault.DEMO_XRAY)
                is LabResultOperationResult.Success
        )
        repeat(2) {
            repository.saveEncounter(doctor, patientId, encounterId, visit, "Ho", "Viêm phế quản", "", null, complete = true)
        }
        val rx = repository.getPrescriptionsForPatient(patientId, patient).first { it.encounterId == encounterId }
        assertTrue(requireNotNull(rx.prescribedAt).startsWith(LocalDate.now().toString()))
        assertEquals(LocalDate.now().plusDays(1), rx.start)
        assertEquals(5, rx.durationDays)
        val film = repository.getLabOrdersWithResultsForPatient(patientId, patient).single { it.orderId == order }
        assertEquals(MediaVault.DEMO_XRAY, film.result?.imageRef)

        val charges = repository.getChargesForPatient(patientId, patient).filter { it.encounterId == encounterId }
        assertEquals(setOf(ClinicSchedule.EXAM_FEE_VND, 200_000), charges.map { it.amountMinor }.toSet())
        assertEquals(2, charges.size)
        assertTrue(repository.getChargesForAdmin(doctor).isEmpty())
        assertTrue(!repository.markChargePaid(patient, charges.first().id))
        assertTrue(repository.markChargePaid(admin, charges.first().id))
        assertTrue(!repository.markChargePaid(admin, charges.first().id))
        assertNotNull(repository.getChargesForAdmin(admin).first { it.id == charges.first().id }.paidAt)
    }

    @Test
    fun onlyFinishedVisitsCanBeReviewedOnceAndLowRatingsWaitForApproval() {
        val visit = waiting(101)
        val reason = ReviewRules.LOW_RATING_REASONS.first()
        fun submit(account: Long, rating: Int, files: List<ReviewMedia> = emptyList()) =
            reviews.submit(account, visit, rating, listOf(reason), "Chờ lâu", false, files)
        assertTrue(submit(patient, 5) is ReviewResult.Error)
        finish(visit)
        assertTrue(visit in reviews.reviewableAppointmentIds(patient))
        assertTrue(submit(login("BN-DEMO-001", "PATIENT"), 5) is ReviewResult.Error)
        assertTrue(submit(patient, 1) is ReviewResult.Error)

        val name = "00000000-0000-0000-0000-000000000001.png"
        val file = java.io.File(context.filesDir, "media/$name").apply { parentFile?.mkdirs() }
        file.outputStream().use {
            android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        try {
            val before = reviews.ratings()[doctorId]
            assertEquals("", (submit(patient, 1, listOf(ReviewMedia("file:$name", "image/png"))) as? ReviewResult.Error)?.message.orEmpty())
            assertTrue(submit(patient, 5) is ReviewResult.Error)
            assertTrue(visit !in reviews.reviewableAppointmentIds(patient))
            assertEquals(before, reviews.ratings()[doctorId])
            assertTrue(reviews.getForAdmin(doctor, ReviewStatus.PENDING).isEmpty())
            val pending = reviews.getForAdmin(admin, ReviewStatus.PENDING).single { it.appointmentId == visit }
            assertEquals(1, pending.media.size)
            assertTrue(reviews.moderate(doctor, pending.id, true) is ReviewResult.Error)
            assertTrue(reviews.moderate(admin, pending.id, false, " ") is ReviewResult.Error)
            assertTrue(reviews.moderate(admin, pending.id, true) is ReviewResult.Success)
            assertTrue(reviews.moderate(admin, pending.id, false, "Muộn") is ReviewResult.Error)
            assertTrue(reviews.getApproved(doctorId).any { it.appointmentId == visit })
            assertEquals((before?.count ?: 0) + 1, reviews.ratings()[doctorId]?.count)
        } finally {
            file.delete()
        }
    }

    @Test
    fun databaseItselfRejectsASecondReviewForTheSameVisit() {
        val visit = waiting(101)
        finish(visit)
        fun insert() = database.writableDatabase.insertWithOnConflict(
            "doctor_reviews", null,
            ContentValues().apply {
                put("appointment_id", visit)
                put("patient_id", patientId)
                put("doctor_id", doctorId)
                put("rating", 5)
                put("status", "APPROVED")
                put("created_at", "2026-12-24T08:00:00")
            },
            android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE
        )
        assertTrue(insert() > 0)
        assertEquals(-1L, insert())
        assertNull(repository.createPrescription(admin, patientId, "Paracetamol 500mg", "1 viên", ""))
    }

    private companion object {
        const val DATABASE = "medcare_care_flow_test.db"
    }
}
