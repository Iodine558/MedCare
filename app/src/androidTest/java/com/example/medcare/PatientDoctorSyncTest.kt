package com.example.medcare

import androidx.test.platform.app.InstrumentationRegistry
import com.example.medcare.data.AiChatRole
import com.example.medcare.data.AiChatTurn
import com.example.medcare.data.AppointmentStatus
import com.example.medcare.data.BookingActionResult
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.AllergyOperationResult
import com.example.medcare.data.LabResultOperationResult
import com.example.medcare.data.MedCareDatabase
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.NotificationType
import com.example.medcare.data.PatientBookingItem
import com.example.medcare.data.Vitals
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/** Thao tác ở phía bệnh nhân phải hiện ở phía bác sĩ và ngược lại. */
class PatientDoctorSyncTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: MedCareDatabase
    private lateinit var repository: MedCareRepository
    private lateinit var bookings: BookingCheckInRepository
    private val today = LocalDate.now()
    private val earlyMorning = today.atTime(6, 0)
    private var patientAccount = 0L
    private var doctorAccount = 0L
    private var patientId = 0L
    private var doctorId = 0L

    @Before
    fun setUp() {
        context.deleteDatabase(DATABASE)
        database = MedCareDatabase.forTesting(context, DATABASE)
        repository = MedCareRepository(database)
        bookings = BookingCheckInRepository(context, database, repository)
        patientAccount = login("BN-DEMO-002", "PATIENT")
        doctorAccount = login("BS-DEMO-001", "DOCTOR")
        patientId = requireNotNull(repository.getPatientByAccountId(patientAccount)).id
        doctorId = requireNotNull(repository.getDoctorByAccountId(doctorAccount)).id
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(DATABASE)
    }

    private fun login(identifier: String, role: String) =
        requireNotNull(repository.authenticate(identifier, "medcare123", role))

    private fun <T> success(result: BookingActionResult<T>): T = when (result) {
        is BookingActionResult.Success -> result.data
        is BookingActionResult.Error -> throw AssertionError(result.message)
    }

    private fun book(date: LocalDate = today): PatientBookingItem {
        val slot = success(bookings.fetchAvailableSlots(doctorId, date.toString(), earlyMorning)).first()
        return success(
            bookings.bookAppointment(
                patientId, patientAccount, doctorId, date.toString(), slot.timeRange, "Ho kéo dài", earlyMorning
            )
        )
    }

    private fun titles(account: Long) = repository.getNotificationsForAccount(account).map { it.title }

    private fun patientStatus(appointmentId: Long) =
        bookings.getPatientBookings(patientId, patientAccount, includeCancelled = true)
            .single { it.appointmentId == appointmentId }.status

    @Test
    fun declaredAllergyWaitsForDoctorThenWarnsOnPrescribing() {
        book()
        assertTrue(
            repository.submitPatientAllergyDeclaration(patientAccount, patientId, "Ibuprofen", "Phát ban")
                is AllergyOperationResult.Success
        )
        assertTrue("Khai báo dị ứng cần xác nhận" in titles(doctorAccount))
        assertTrue(repository.getAllergiesForPatient(patientId, doctorAccount).none { it.substance == "Ibuprofen" })

        // Bác sĩ ghi dị ứng khác thì khai báo đang chờ không được mất.
        assertTrue(
            repository.savePatientAllergy(doctorAccount, patientId, "Aspirin") is AllergyOperationResult.Success
        )
        val declared = repository.getPendingAllergyDeclarations(patientId, doctorAccount).single()
        assertTrue(
            repository.confirmPatientAllergy(doctorAccount, declared.id, "Phát ban", "Nang") is AllergyOperationResult.Success
        )
        assertTrue(repository.getPendingAllergyDeclarations(patientId, doctorAccount).isEmpty())
        assertTrue(repository.getAllergiesForPatient(patientId, patientAccount).any { it.substance == "Ibuprofen" })
        assertTrue("Bác sĩ đã xác nhận dị ứng" in titles(patientAccount))
        assertTrue(repository.checkAllergyWarning(patientId, "Ibuprofen", doctorAccount).hasWarning)
    }

    @Test
    fun visitStaysInSyncFromBookingToCompletion() {
        val booking = book()
        assertTrue(repository.getUnreadNotificationCount(doctorAccount) > 0)
        assertEquals("CHO_CHECK_IN", queueStatus(booking.appointmentId))

        assertTrue(bookings.checkInWithQr(booking.qrPayload, doctorAccount) is BookingActionResult.Success)
        assertEquals("DANG_CHO_KHAM", queueStatus(booking.appointmentId))
        assertEquals(AppointmentStatus.CHECKED_IN, patientStatus(booking.appointmentId))

        var called = success(bookings.callNextPatient(doctorAccount))
        while (called.appointmentId != booking.appointmentId) called = success(bookings.callNextPatient(doctorAccount))
        assertEquals(AppointmentStatus.IN_PROGRESS, patientStatus(booking.appointmentId))

        val encounter = repository.saveEncounter(
            doctorAccount, patientId, null, booking.appointmentId, "Ho", "Viêm phế quản", "Uống nhiều nước",
            Vitals(temperature = 38.2), complete = true
        )
        assertNotNull(encounter)
        assertEquals(AppointmentStatus.COMPLETED, patientStatus(booking.appointmentId))
        assertTrue(repository.getEncountersForPatient(patientId, patientAccount).any { it.diagnosis == "Viêm phế quản" })
        assertTrue(repository.getNotificationsForAccount(patientAccount).isNotEmpty())
    }

    private fun queueStatus(appointmentId: Long) =
        bookings.getClinicQueueForStaff(doctorAccount).single { it.appointmentId == appointmentId }.status

    @Test
    fun doctorUpdatesVisitStatusStepByStep() {
        val id = book().appointmentId
        fun change(status: String) = bookings.advanceQueueStatus(doctorAccount, id, status)

        // Chưa check-in thì không được nhảy cóc sang đang khám.
        assertTrue(change(AppointmentStatus.IN_PROGRESS) is BookingActionResult.Error)
        assertEquals("CHO_CHECK_IN", queueStatus(id))

        success(change(AppointmentStatus.CHECKED_IN))
        assertEquals(AppointmentStatus.CHECKED_IN, patientStatus(id))
        success(change(AppointmentStatus.IN_PROGRESS))
        assertEquals(AppointmentStatus.IN_PROGRESS, patientStatus(id))

        // Chưa có chẩn đoán thì chưa được hoàn thành.
        assertTrue(change(AppointmentStatus.COMPLETED) is BookingActionResult.Error)
        assertEquals(AppointmentStatus.IN_PROGRESS, patientStatus(id))

        success(change(AppointmentStatus.CANCELLED))
        assertEquals(AppointmentStatus.CANCELLED, patientStatus(id))
        assertTrue("Lịch khám đã bị hủy" in titles(patientAccount))
        assertTrue(change(AppointmentStatus.CHECKED_IN) is BookingActionResult.Error)
    }

    @Test
    fun cancellingFreesTheSlotAndTellsTheDoctor() {
        val date = ClinicSchedule.bookableDays(earlyMorning).first { it.isAfter(today) }
        val booking = book(date)
        val before = titles(doctorAccount).size
        assertTrue(bookings.cancelByPatient(booking.appointmentId, patientAccount) is BookingActionResult.Success)
        assertEquals(AppointmentStatus.CANCELLED, patientStatus(booking.appointmentId))
        assertTrue(titles(doctorAccount).size > before)
        assertTrue(bookings.getClinicQueueForStaff(doctorAccount).none { it.appointmentId == booking.appointmentId })
        assertEquals(booking.timeRange, book(date).timeRange)
    }

    @Test
    fun samePatientCannotHoldTheSameSlotTwice() {
        val booking = book()
        val again = bookings.bookAppointment(
            patientId, patientAccount, doctorId, today.toString(), booking.timeRange, "Ho", earlyMorning
        )
        assertTrue(again is BookingActionResult.Error)
    }

    @Test
    fun labResultPrescriptionAndAllergyReachThePatient() {
        val encounterId = requireNotNull(repository.openEncounterId(doctorAccount, patientId))
        val orderId = requireNotNull(repository.createLabOrder(doctorAccount, patientId, encounterId, "XET_NGHIEM", "Glucose máu"))
        assertTrue(
            repository.saveLabResult(doctorAccount, patientId, orderId, "8.1", "mmol/L", "3.9-6.4") is
                LabResultOperationResult.Success
        )
        val result = repository.getLabOrdersWithResultsForPatient(patientId, patientAccount).single { it.description == "Glucose máu" }
        assertEquals("8.1", result.result?.value)

        val rx = requireNotNull(repository.createPrescription(doctorAccount, patientId, "Paracetamol 500mg", "1 viên", "Khi sốt"))
        assertTrue(repository.getPrescriptionsForPatient(patientId, patientAccount).any { it.id == rx.id })
        assertTrue(repository.deletePrescription(doctorAccount, rx.id, patientId))
        assertFalse(repository.getPrescriptionsForPatient(patientId, patientAccount).any { it.id == rx.id })

        repository.savePatientAllergy(doctorAccount, patientId, "Aspirin", "Nổi mề đay", "Nang")
        assertTrue(repository.getAllergiesForPatient(patientId, patientAccount).any { it.substance == "Aspirin" })

        val types = repository.getNotificationsForAccount(patientAccount).map { it.type }
        assertTrue(types.containsAll(listOf(NotificationType.PRESCRIPTION, NotificationType.ALLERGY)))
    }

    @Test
    fun followUpAppearsForPatientAndIsRemindedOnce() {
        success(bookings.scheduleFollowUp(doctorAccount, patientId, 7, "Tái khám", earlyMorning))
        assertTrue(bookings.getPatientBookings(patientId, patientAccount).any { it.dateIso > today.toString() })

        book(today.plusDays(1))
        assertTrue(success(bookings.remindTomorrow(doctorAccount)) >= 1)
        assertEquals(0, success(bookings.remindTomorrow(doctorAccount)))
        assertTrue(repository.getNotificationsForAccount(patientAccount).any { it.type == NotificationType.REMINDER })
    }

    @Test
    fun patientCanSignInWithIdentityCardOrRecordCodeButStaffCannot() {
        assertEquals(patientAccount, repository.authenticate("079192005678", "medcare123", "PATIENT"))
        assertEquals(patientAccount, repository.authenticate("MR-DEMO-002", "medcare123", "PATIENT"))
        assertNull(repository.authenticate("079192005678", "medcare123", "DOCTOR"))
        assertNull(repository.authenticate("079192005678", "sai-mat-khau", "PATIENT"))
    }

    @Test
    fun adminBackupCanBeReadBack() {
        val admin = login("QT-DEMO-001", "ADMIN")
        assertNull(repository.runBackupForAdmin(doctorAccount, confirmed = true))
        assertTrue(requireNotNull(repository.runBackupForAdmin(admin, confirmed = true)).success)
        val check = requireNotNull(repository.testRestoreForAdmin(admin, confirmed = true))
        assertTrue(check.message, check.success && check.message.contains("3 hồ sơ"))
        assertNotNull(repository.getBackupStatusForAdmin(admin)?.lastBackupAt)
        assertEquals(3, repository.countActiveSeedPatients())
    }

    @Test
    fun assistantAnswersWithoutServerAndEscalatesEmergencies() = runBlocking {
        val reply = repository.chatWithAssistant(listOf(AiChatTurn(AiChatRole.USER, "Tôi bị đau ngực và khó thở")))
        assertTrue(reply.contains("115"))
    }

    private companion object {
        const val DATABASE = "medcare-sync-test.db"
    }
}
