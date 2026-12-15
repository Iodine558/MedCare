package com.example.medcare

import com.example.medcare.data.consultationResultEventId
import org.junit.Assert.assertEquals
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
}
