package com.example.medcare.ui.doctor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class DoctorAvailabilityValidationTest {
    @Test
    fun validAvailabilityUsesClinicLocalTime() {
        val result = parseAvailabilityInput("2027-01-02", "08:00", "08:30", "2")
        assertEquals(LocalDateTime.of(2027, 1, 2, 8, 0), result?.startsAt)
        assertEquals(LocalDateTime.of(2027, 1, 2, 8, 30), result?.endsAt)
        assertEquals(2, result?.capacity)
    }

    @Test
    fun invalidDatesTimesAndCapacityAreRejected() {
        assertNull(parseAvailabilityInput("2027-02-30", "08:00", "08:30", "1"))
        assertNull(parseAvailabilityInput("2027-01-02", "08:30", "08:00", "1"))
        assertNull(parseAvailabilityInput("2027-01-02", "08:00:30", "08:30", "1"))
        assertNull(parseAvailabilityInput("2027-01-02", "08:00", "08:30", "0"))
        assertNull(parseAvailabilityInput("2027-01-02", "08:00", "08:30", "101"))
        assertNotNull(parseAvailabilityInput("2027-01-02", "08:00", "08:30", "100"))
    }
}
