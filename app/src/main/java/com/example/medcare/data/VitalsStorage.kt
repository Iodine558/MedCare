package com.example.medcare.data

import android.content.ContentValues
import org.json.JSONObject

internal fun Vitals.toJson(): JSONObject = JSONObject()
    .put("bp_systolic", bpSystolic ?: JSONObject.NULL)
    .put("bp_diastolic", bpDiastolic ?: JSONObject.NULL)
    .put("pulse", pulse ?: JSONObject.NULL)
    .put("temperature", temperature ?: JSONObject.NULL)
    .put("blood_glucose", bloodGlucose ?: JSONObject.NULL)
    .put("weight", weight ?: JSONObject.NULL)
    .put("height", height ?: JSONObject.NULL)
    .put("spo2", spo2 ?: JSONObject.NULL)

/** Ghi đồng thời cột JSON đầy đủ và các cột riêng để hai nơi không lệch nhau. */
internal fun ContentValues.putVitals(vitals: Vitals) {
    put("bp_systolic", vitals.bpSystolic)
    put("bp_diastolic", vitals.bpDiastolic)
    put("pulse", vitals.pulse)
    put("temperature", vitals.temperature)
    put("weight", vitals.weight)
    put("height", vitals.height)
    put("spo2", vitals.spo2)
    put("vital_signs", vitals.toJson().toString())
}
