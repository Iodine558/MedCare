package com.example.medcare

import com.example.medcare.data.consultationResultEventId
import com.example.medcare.data.doctorBookingEventId
import com.example.medcare.data.UserRole
import com.example.medcare.data.Appointment
import com.example.medcare.data.AppointmentDetails
import com.example.medcare.data.LabOrderWithResult
import com.example.medcare.data.LabResult
import com.example.medcare.data.PatientUpdateDestination
import com.example.medcare.data.patientUpdates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PushNotificationsTest {
    private val message = mapOf("type" to "consultation_result", "account_id" to "7", "event_id" to "12")

    @Test
    fun acceptsResultForActiveAccount() {
        assertEquals(12L, consultationResultEventId(message, 7L))
    }

    @Test
    fun rejectsSignedOutOrDifferentAccount() {
        assertNull(consultationResultEventId(message, -1L))
        assertNull(consultationResultEventId(message, 8L))
    }

    @Test
    fun rejectsMalformedOrUnrelatedMessages() {
        assertNull(consultationResultEventId(message + ("event_id" to "-1"), 7L))
        assertNull(consultationResultEventId(message + ("event_id" to "invalid"), 7L))
        assertNull(consultationResultEventId(message + ("type" to "other"), 7L))
    }

    @Test
    fun doctorBookingRequiresMatchingDoctorAndValidEvent() {
        val booking = mapOf("type" to "doctor_booking", "account_id" to "7", "event_id" to "123")
        assertEquals(123L, doctorBookingEventId(booking, 7L, UserRole.DOCTOR))
        assertNull(doctorBookingEventId(booking, 8L, UserRole.DOCTOR))
        assertNull(doctorBookingEventId(booking, 7L, UserRole.PATIENT))
        assertNull(doctorBookingEventId(booking + ("event_id" to "0"), 7L, UserRole.DOCTOR))
        assertNull(doctorBookingEventId(booking + ("event_id" to "invalid"), 7L, UserRole.DOCTOR))
        assertNull(doctorBookingEventId(message, 7L, UserRole.DOCTOR))
    }

    @Test
    fun updatesReflectAppointmentAndResultChanges() {
        val appointment = Appointment(1, "APT-1", 2, 3, "2026-12-18 08:00", "DA_DAT", null)
        val details = AppointmentDetails(appointment, "Patient", "Doctor", null)
        val result = LabResult(4, "R-1", 5, 2, "10", null, null, "HOAN_THANH", "2026-12-15")
        val order = LabOrderWithResult(5, "O-1", "XET_NGHIEM", "Blood test", "HOAN_THANH", "Doctor", result)

        val updates = patientUpdates(listOf(details), listOf(order))
        assertEquals(listOf(PatientUpdateDestination.APPOINTMENTS, PatientUpdateDestination.RESULTS), updates.map { it.destination })
        assertEquals("Lịch khám APT-1: Đã đặt", updates[0].title)
        assertEquals("Có kết quả: Blood test", updates[1].title)
        assertNotEquals(updates[0].fingerprint, patientUpdates(listOf(details.copy(appointment = appointment.copy(status = "DA_HUY"))), listOf(order))[0].fingerprint)
        assertNotEquals(updates[1].fingerprint, patientUpdates(listOf(details), listOf(order.copy(result = result.copy(value = "11"))))[1].fingerprint)
        assertEquals(updates, patientUpdates(listOf(details), listOf(order)))
    }

    @Test
    fun pendingAndCancelledLabOrdersDoNotPretendToHaveResults() {
        val result = LabResult(4, "R-1", 5, 2, null, null, null, "HOAN_THANH", null)
        val order = LabOrderWithResult(5, "O-1", "XET_NGHIEM", "Blood test", "DA_HUY", "Doctor", result)
        assertEquals(emptyList<Any>(), patientUpdates(emptyList(), listOf(order, order.copy(orderStatus = "CHO", result = null))))
    }
}
