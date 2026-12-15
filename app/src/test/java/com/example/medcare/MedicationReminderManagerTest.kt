package com.example.medcare

import com.example.medcare.data.nextMedicationReminderTriggerAt
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class MedicationReminderManagerTest {
    private val utc = TimeZone.getTimeZone("UTC")

    @Test
    fun schedulesReminderTodayWhenTimeHasNotPassed() {
        val now = timestamp(2026, Calendar.DECEMBER, 15, 8, 15)

        val trigger = nextMedicationReminderTriggerAt(now, 9 * 60 + 30, utc)

        assertEquals(timestamp(2026, Calendar.DECEMBER, 15, 9, 30), trigger)
    }

    @Test
    fun schedulesReminderTomorrowWhenTimeHasPassed() {
        val now = timestamp(2026, Calendar.DECEMBER, 15, 9, 30)

        val trigger = nextMedicationReminderTriggerAt(now, 8 * 60, utc)

        assertEquals(timestamp(2026, Calendar.DECEMBER, 16, 8, 0), trigger)
    }

    @Test
    fun schedulesReminderTomorrowWhenTimeIsExactlyNow() {
        val now = timestamp(2026, Calendar.DECEMBER, 15, 9, 30)

        val trigger = nextMedicationReminderTriggerAt(now, 9 * 60 + 30, utc)

        assertEquals(timestamp(2026, Calendar.DECEMBER, 16, 9, 30), trigger)
    }

    private fun timestamp(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(utc).apply {
            clear()
            set(year, month, day, hour, minute)
        }.timeInMillis
}
