package com.example.medcare.ui.doctor

import com.example.medcare.data.Vitals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DoctorVitalsValidationTest {
    @Test
    fun validMeasurementsAreConvertedForSaving() {
        val (vitals, error) = DoctorVitalsForm(
            bpSystolic = "125",
            bpDiastolic = "80",
            bloodGlucose = "5.4",
            pulse = "76",
            temperature = "36.7",
            spo2 = "98",
            weight = "64.5",
            height = "170"
        ).toVitalsOrError()

        assertNull(error)
        assertEquals(
            Vitals(
                bpSystolic = 125,
                bpDiastolic = 80,
                pulse = 76,
                temperature = 36.7,
                bloodGlucose = 5.4,
                weight = 64.5,
                height = 170.0,
                spo2 = 98
            ),
            vitals
        )
    }

    @Test
    fun incompleteBloodPressureIsRejected() {
        val (vitals, error) = DoctorVitalsForm(bpSystolic = "125").toVitalsOrError()

        assertNull(vitals)
        assertNotNull(error)
    }

    @Test
    fun outOfRangeOxygenSaturationIsRejected() {
        val (vitals, error) = DoctorVitalsForm(spo2 = "101").toVitalsOrError()

        assertNull(vitals)
        assertNotNull(error)
    }
}
