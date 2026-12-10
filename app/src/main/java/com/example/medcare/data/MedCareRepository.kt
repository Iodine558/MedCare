package com.example.medcare.data

import android.content.ContentValues
import android.database.Cursor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MedCareRepository(private val database: MedCareDatabase) {

    fun getRoleCode(accountId: Long): String? {
        val db = database.readableDatabase
        db.rawQuery(
            """
            SELECT r.code
            FROM accounts a
            JOIN roles r ON r.id = a.role_id
            WHERE a.id = ? AND a.active = 1
            """.trimIndent(),
            arrayOf(accountId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    fun hasPermission(accountId: Long, permission: Permission): Boolean {
        val roleCode = getRoleCode(accountId) ?: return false
        val role = UserRole.entries.firstOrNull { it.code == roleCode } ?: return false
        val permissions = when (role) {
            UserRole.PATIENT -> setOf(Permission.VIEW_OWN_PATIENT_DATA)
            UserRole.DOCTOR -> setOf(
                Permission.VIEW_PATIENT_RECORDS,
                Permission.MANAGE_APPOINTMENTS,
                Permission.MANAGE_PRESCRIPTIONS
            )
            UserRole.ADMIN -> Permission.entries.toSet()
        }
        return permission in permissions
    }

    fun authenticate(identifier: String, password: String, roleCode: String): Long? {
        val normalizedIdentifier = identifier.trim()
        val db = database.readableDatabase
        val sql =
            """
            SELECT a.id
            FROM accounts a
            JOIN roles r ON r.id = a.role_id
            WHERE a.active = 1
              AND (a.identifier = ? OR a.username = ?)
              AND a.password_hash = ?
              AND r.code = ?
            """.trimIndent()
        db.rawQuery(
            sql,
            arrayOf(
                normalizedIdentifier,
                normalizedIdentifier,
                MedCareDatabase.sha256(password),
                roleCode
            )
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getLong(cursor.getColumnIndexOrThrow("id")) else null
        }
    }

    fun getAccountSummary(accountId: Long): AccountSummary? {
        val db = database.readableDatabase
        db.rawQuery(
            """
            SELECT a.id, a.username, a.identifier, r.code AS role_code, r.name AS role_name,
                   COALESCE(p.full_name, d.full_name, a.username) AS display_name,
                   a.active
            FROM accounts a
            JOIN roles r ON r.id = a.role_id
            LEFT JOIN patients p ON p.account_id = a.id
            LEFT JOIN doctors d ON d.account_id = a.id
            WHERE a.id = ?
            """.trimIndent(),
            arrayOf(accountId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.toAccountSummary() else null
        }
    }

    fun getPatientByAccountId(accountId: Long): Patient? {
        if (!hasPermission(accountId, Permission.VIEW_OWN_PATIENT_DATA)) return null
        val db = database.readableDatabase
        db.rawQuery(
            """
            SELECT id, account_id, medical_record_code, full_name,
                   date_of_birth, gender, phone, address
            FROM patients
            WHERE account_id = ?
            """.trimIndent(),
            arrayOf(accountId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.toPatient() else null
        }
    }

    fun getPatientForRequest(requestingAccountId: Long, patientId: Long): Patient? {
        val roleCode = getRoleCode(requestingAccountId) ?: return null
        val role = UserRole.entries.firstOrNull { it.code == roleCode } ?: return null

        val allowed = when (role) {
            UserRole.PATIENT -> {
                val ownedPatientId = getPatientByAccountId(requestingAccountId)?.id
                ownedPatientId == patientId
            }
            UserRole.DOCTOR, UserRole.ADMIN -> true
        }
        if (!allowed) return null

        val db = database.readableDatabase
        db.rawQuery(
            """
            SELECT id, account_id, medical_record_code, full_name,
                   date_of_birth, gender, phone, address
            FROM patients
            WHERE id = ?
            """.trimIndent(),
            arrayOf(patientId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.toPatient() else null
        }
    }

    fun getAppointmentsForPatient(patientId: Long): List<Appointment> =
        queryList(
            """
            SELECT id, appointment_code, patient_id, doctor_id,
                   appointment_time, status, reason
            FROM appointments
            WHERE patient_id = ?
            ORDER BY appointment_time DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { it.toAppointment() }

    fun getAppointmentDetailsForPatient(patientId: Long, requestingAccountId: Long): List<AppointmentDetails> {
        if (!canAccessPatient(requestingAccountId, patientId)) return emptyList()
        return queryList(
            """
            SELECT a.id, a.appointment_code, a.patient_id, a.doctor_id,
                   a.appointment_time, a.status, a.reason,
                   p.full_name AS patient_name,
                   d.full_name AS doctor_name,
                   d.specialty AS doctor_specialty
            FROM appointments a
            JOIN patients p ON p.id = a.patient_id
            JOIN doctors d ON d.id = a.doctor_id
            WHERE a.patient_id = ?
            ORDER BY a.appointment_time DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { cursor ->
            AppointmentDetails(
                appointment = cursor.toAppointment(),
                patientName = cursor.getString(cursor.getColumnIndexOrThrow("patient_name")),
                doctorName = cursor.getString(cursor.getColumnIndexOrThrow("doctor_name")),
                doctorSpecialty = cursor.getNullableString("doctor_specialty")
            )
        }
    }

    fun getEncountersForPatient(patientId: Long): List<Encounter> =
        queryList(
            """
            SELECT id, encounter_code, appointment_id, patient_id,
                   doctor_id, encounter_time, diagnosis, notes
            FROM encounters
            WHERE patient_id = ?
            ORDER BY encounter_time DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { it.toEncounter() }

    fun getEncountersForPatient(patientId: Long, requestingAccountId: Long): List<Encounter> {
        if (!canAccessPatient(requestingAccountId, patientId)) return emptyList()
        return getEncountersForPatient(patientId)
    }

    fun getResultsForPatient(patientId: Long): List<LabResult> =
        queryList(
            """
            SELECT id, result_code, order_id, patient_id,
                   result_value, unit, reference_range, status, result_time
            FROM results
            WHERE patient_id = ?
            ORDER BY result_time DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { it.toLabResult() }

    fun getResultsForPatient(patientId: Long, requestingAccountId: Long): List<LabResult> {
        val roleCode = getRoleCode(requestingAccountId) ?: return emptyList()
        val role = UserRole.entries.firstOrNull { it.code == roleCode } ?: return emptyList()
        val allowed = when (role) {
            UserRole.PATIENT ->
                getPatientByAccountId(requestingAccountId)?.id == patientId
            UserRole.DOCTOR, UserRole.ADMIN ->
                hasPermission(requestingAccountId, Permission.VIEW_PATIENT_RECORDS)
        }
        return if (allowed) getResultsForPatient(patientId) else emptyList()
    }

    fun getLabOrdersWithResultsForPatient(
        patientId: Long,
        requestingAccountId: Long
    ): List<LabOrderWithResult> {
        if (!canAccessPatient(requestingAccountId, patientId)) return emptyList()
        return queryList(
            """
            SELECT o.id AS order_id, o.order_code, o.order_type, o.description, o.status AS order_status,
                   d.full_name AS doctor_name,
                   r.id AS result_id, r.result_code, r.patient_id, r.result_value, r.unit,
                   r.reference_range, r.status AS result_status, r.result_time
            FROM orders o
            JOIN doctors d ON d.id = o.doctor_id
            LEFT JOIN results r ON r.order_id = o.id
            WHERE o.patient_id = ?
            ORDER BY COALESCE(r.result_time, '') DESC, o.id DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { cursor ->
            val resultId = cursor.getNullableLong("result_id")
            val labResult = if (resultId != null) {
                LabResult(
                    id = resultId,
                    code = cursor.getString(cursor.getColumnIndexOrThrow("result_code")),
                    orderId = cursor.getLong(cursor.getColumnIndexOrThrow("order_id")),
                    patientId = cursor.getLong(cursor.getColumnIndexOrThrow("patient_id")),
                    value = cursor.getNullableString("result_value"),
                    unit = cursor.getNullableString("unit"),
                    referenceRange = cursor.getNullableString("reference_range"),
                    status = cursor.getString(cursor.getColumnIndexOrThrow("result_status")),
                    time = cursor.getNullableString("result_time")
                )
            } else {
                null
            }
            LabOrderWithResult(
                orderId = cursor.getLong(cursor.getColumnIndexOrThrow("order_id")),
                orderCode = cursor.getString(cursor.getColumnIndexOrThrow("order_code")),
                orderType = cursor.getString(cursor.getColumnIndexOrThrow("order_type")),
                description = cursor.getString(cursor.getColumnIndexOrThrow("description")),
                orderStatus = cursor.getString(cursor.getColumnIndexOrThrow("order_status")),
                doctorName = cursor.getString(cursor.getColumnIndexOrThrow("doctor_name")),
                result = labResult
            )
        }
    }

    fun getPrescriptionsForPatient(
        patientId: Long,
        requestingAccountId: Long
    ): List<Prescription> {
        if (!canAccessPatient(requestingAccountId, patientId)) return emptyList()
        return queryList(
            """
            SELECT pr.id, pr.prescription_code, pr.encounter_id, pr.patient_id, pr.doctor_id,
                   pr.medicine, pr.dosage, pr.instructions, d.full_name AS doctor_name
            FROM prescriptions pr
            JOIN doctors d ON d.id = pr.doctor_id
            WHERE pr.patient_id = ?
            ORDER BY pr.id DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { it.toPrescription() }
    }

    fun getAllergiesForPatient(
        patientId: Long,
        requestingAccountId: Long
    ): List<Allergy> {
        if (!canAccessPatient(requestingAccountId, patientId)) return emptyList()
        return queryList(
            """
            SELECT id, patient_id, substance, reaction, severity
            FROM allergies
            WHERE patient_id = ?
            ORDER BY id ASC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { it.toAllergy() }
    }

    fun getChargesForPatient(
        patientId: Long,
        requestingAccountId: Long
    ): List<Charge> {
        if (!canAccessPatient(requestingAccountId, patientId)) return emptyList()
        return queryList(
            """
            SELECT id, charge_code, encounter_id, patient_id, description, amount_minor, status
            FROM charges
            WHERE patient_id = ?
            ORDER BY id DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { it.toCharge() }
    }

    fun getDoctorsList(): List<Doctor> =
        queryList(
            """
            SELECT id, account_id, license_code, full_name, specialty
            FROM doctors
            ORDER BY full_name ASC
            """.trimIndent(),
            emptyArray()
        ) { it.toDoctor() }

    fun getDoctorByAccountId(accountId: Long): Doctor? {
        if (!hasPermission(accountId, Permission.VIEW_PATIENT_RECORDS)) return null
        val db = database.readableDatabase
        db.rawQuery(
            """
            SELECT id, account_id, license_code, full_name, specialty
            FROM doctors
            WHERE account_id = ?
            """.trimIndent(),
            arrayOf(accountId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.toDoctor() else null
        }
    }

    fun createAppointment(
        requestingAccountId: Long,
        doctorId: Long,
        appointmentTime: String,
        reason: String?
    ): Appointment? {
        val patient = getPatientByAccountId(requestingAccountId) ?: return null
        val db = database.writableDatabase
        val code = "APT-${System.currentTimeMillis().toString().takeLast(6)}"
        val insertedId = db.insert(
            "appointments",
            null,
            ContentValues().apply {
                put("appointment_code", code)
                put("patient_id", patient.id)
                put("doctor_id", doctorId)
                put("appointment_time", appointmentTime)
                put("status", "CHO_KHAM")
                put("reason", reason?.takeIf { it.isNotBlank() } ?: "Khám theo yêu cầu")
            }
        )
        if (insertedId <= 0L) return null
        insertAuditLog(
            accountId = requestingAccountId,
            action = "BOOK_APPOINTMENT",
            entityType = "APPOINTMENT",
            entityId = code,
            details = "Đặt lịch khám $code lúc $appointmentTime"
        )
        return Appointment(
            id = insertedId,
            code = code,
            patientId = patient.id,
            doctorId = doctorId,
            time = appointmentTime,
            status = "CHO_KHAM",
            reason = reason
        )
    }

    fun getPatientOverviewsForDoctor(requestingAccountId: Long): List<PatientRecordOverview> {
        if (!hasPermission(requestingAccountId, Permission.VIEW_PATIENT_RECORDS)) return emptyList()
        val patients = queryList(
            """
            SELECT id, account_id, medical_record_code, full_name,
                   date_of_birth, gender, phone, address
            FROM patients
            ORDER BY id ASC
            """.trimIndent(),
            emptyArray()
        ) { it.toPatient() }

        return patients.map { patient ->
            val allergies = getAllergiesForPatient(patient.id, requestingAccountId)
            val latestAppointment = getAppointmentsForPatient(patient.id).firstOrNull()
            val latestEncounter = getEncountersForPatient(patient.id).firstOrNull()
            PatientRecordOverview(
                patient = patient,
                allergies = allergies,
                latestAppointment = latestAppointment,
                latestEncounter = latestEncounter
            )
        }
    }

    fun getAppointmentsForDoctor(requestingAccountId: Long): List<AppointmentDetails> {
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return emptyList()
        return queryList(
            """
            SELECT a.id, a.appointment_code, a.patient_id, a.doctor_id,
                   a.appointment_time, a.status, a.reason,
                   p.full_name AS patient_name,
                   d.full_name AS doctor_name,
                   d.specialty AS doctor_specialty
            FROM appointments a
            JOIN patients p ON p.id = a.patient_id
            JOIN doctors d ON d.id = a.doctor_id
            WHERE a.doctor_id = ?
            ORDER BY a.appointment_time DESC
            """.trimIndent(),
            arrayOf(doctor.id.toString())
        ) { cursor ->
            AppointmentDetails(
                appointment = cursor.toAppointment(),
                patientName = cursor.getString(cursor.getColumnIndexOrThrow("patient_name")),
                doctorName = cursor.getString(cursor.getColumnIndexOrThrow("doctor_name")),
                doctorSpecialty = cursor.getNullableString("doctor_specialty")
            )
        }
    }

    fun addEncounterNote(
        requestingAccountId: Long,
        patientId: Long,
        diagnosis: String,
        notes: String
    ): Encounter? {
        if (!hasPermission(requestingAccountId, Permission.MANAGE_PRESCRIPTIONS)) return null
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return null
        val db = database.writableDatabase
        val code = "ENC-${System.currentTimeMillis().toString().takeLast(6)}"
        val nowIso = currentIsoTimestamp()
        val insertedId = db.insert(
            "encounters",
            null,
            ContentValues().apply {
                put("encounter_code", code)
                put("patient_id", patientId)
                put("doctor_id", doctor.id)
                put("encounter_time", nowIso)
                put("diagnosis", diagnosis.trim())
                put("notes", notes.trim())
            }
        )
        if (insertedId <= 0L) return null
        insertAuditLog(
            accountId = requestingAccountId,
            action = "ADD_ENCOUNTER",
            entityType = "ENCOUNTER",
            entityId = code,
            details = "Cập nhật chẩn đoán cho BN #$patientId"
        )
        return Encounter(
            id = insertedId,
            code = code,
            appointmentId = null,
            patientId = patientId,
            doctorId = doctor.id,
            time = nowIso,
            diagnosis = diagnosis.trim(),
            notes = notes.trim()
        )
    }

    fun createPrescription(
        requestingAccountId: Long,
        patientId: Long,
        medicine: String,
        dosage: String,
        instructions: String
    ): Prescription? {
        if (!hasPermission(requestingAccountId, Permission.MANAGE_PRESCRIPTIONS)) return null
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return null
        val encounterId = getEncountersForPatient(patientId).firstOrNull()?.id
            ?: addEncounterNote(
                requestingAccountId = requestingAccountId,
                patientId = patientId,
                diagnosis = "Khám ngoại trú",
                notes = "Tạo đợt khám mới khi kê đơn."
            )?.id
            ?: return null

        val db = database.writableDatabase
        val code = "RX-${System.currentTimeMillis().toString().takeLast(6)}"
        val insertedId = db.insert(
            "prescriptions",
            null,
            ContentValues().apply {
                put("prescription_code", code)
                put("encounter_id", encounterId)
                put("patient_id", patientId)
                put("doctor_id", doctor.id)
                put("medicine", medicine.trim())
                put("dosage", dosage.trim())
                put("instructions", instructions.trim())
            }
        )
        if (insertedId <= 0L) return null
        insertAuditLog(
            accountId = requestingAccountId,
            action = "CREATE_PRESCRIPTION",
            entityType = "PRESCRIPTION",
            entityId = code,
            details = "Kê đơn $medicine cho BN #$patientId"
        )
        return Prescription(
            id = insertedId,
            code = code,
            encounterId = encounterId,
            patientId = patientId,
            doctorId = doctor.id,
            medicine = medicine.trim(),
            dosage = dosage.trim(),
            instructions = instructions.trim(),
            doctorName = doctor.fullName
        )
    }

    fun getAllAccountsForAdmin(requestingAccountId: Long): List<AccountSummary> {
        if (!hasPermission(requestingAccountId, Permission.MANAGE_ACCOUNTS)) return emptyList()
        return queryList(
            """
            SELECT a.id, a.username, a.identifier, r.code AS role_code, r.name AS role_name,
                   COALESCE(p.full_name, d.full_name, a.username) AS display_name,
                   a.active
            FROM accounts a
            JOIN roles r ON r.id = a.role_id
            LEFT JOIN patients p ON p.account_id = a.id
            LEFT JOIN doctors d ON d.account_id = a.id
            ORDER BY a.id ASC
            """.trimIndent(),
            emptyArray()
        ) { it.toAccountSummary() }
    }

    fun setAccountActive(
        requestingAccountId: Long,
        targetAccountId: Long,
        active: Boolean
    ): Boolean {
        if (!hasPermission(requestingAccountId, Permission.MANAGE_ACCOUNTS)) return false
        if (requestingAccountId == targetAccountId && !active) return false
        val rows = database.writableDatabase.update(
            "accounts",
            ContentValues().apply { put("active", if (active) 1 else 0) },
            "id = ?",
            arrayOf(targetAccountId.toString())
        )
        if (rows > 0) {
            insertAuditLog(
                accountId = requestingAccountId,
                action = if (active) "UNLOCK_ACCOUNT" else "LOCK_ACCOUNT",
                entityType = "ACCOUNT",
                entityId = targetAccountId.toString(),
                details = if (active) "Mở khóa tài khoản #$targetAccountId" else "Khóa tạm thời tài khoản #$targetAccountId"
            )
        }
        return rows > 0
    }

    fun getAuditLogsForAdmin(requestingAccountId: Long): List<AuditLogEntry> {
        if (!hasPermission(requestingAccountId, Permission.VIEW_AUDIT_LOG)) return emptyList()
        return queryList(
            """
            SELECT l.id, l.account_id,
                   COALESCE(p.full_name, d.full_name, a.identifier, 'Hệ thống') AS actor_name,
                   l.action, l.entity_type, l.entity_id, l.details, l.created_at
            FROM audit_logs l
            LEFT JOIN accounts a ON a.id = l.account_id
            LEFT JOIN patients p ON p.account_id = a.id
            LEFT JOIN doctors d ON d.account_id = a.id
            ORDER BY l.id DESC
            """.trimIndent(),
            emptyArray()
        ) { cursor ->
            AuditLogEntry(
                id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                accountId = cursor.getNullableLong("account_id"),
                actorName = cursor.getNullableString("actor_name"),
                action = cursor.getString(cursor.getColumnIndexOrThrow("action")),
                entityType = cursor.getString(cursor.getColumnIndexOrThrow("entity_type")),
                entityId = cursor.getNullableString("entity_id"),
                details = cursor.getNullableString("details"),
                createdAt = cursor.getString(cursor.getColumnIndexOrThrow("created_at"))
            )
        }
    }

    fun countActiveSeedPatients(): Int {
        database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM patients",
            null
        ).use { cursor ->
            cursor.moveToFirst()
            return cursor.getInt(0)
        }
    }

    private fun canAccessPatient(requestingAccountId: Long, patientId: Long): Boolean {
        val roleCode = getRoleCode(requestingAccountId) ?: return false
        val role = UserRole.entries.firstOrNull { it.code == roleCode } ?: return false
        return when (role) {
            UserRole.PATIENT -> getPatientByAccountId(requestingAccountId)?.id == patientId
            UserRole.DOCTOR, UserRole.ADMIN ->
                hasPermission(requestingAccountId, Permission.VIEW_PATIENT_RECORDS)
        }
    }

    private fun insertAuditLog(
        accountId: Long,
        action: String,
        entityType: String,
        entityId: String?,
        details: String
    ) {
        database.writableDatabase.insert(
            "audit_logs",
            null,
            ContentValues().apply {
                put("account_id", accountId)
                put("action", action)
                put("entity_type", entityType)
                if (entityId != null) put("entity_id", entityId)
                put("details", details)
                put("created_at", currentIsoTimestamp())
            }
        )
    }

    private fun currentIsoTimestamp(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date())

    private fun <T> queryList(
        sql: String,
        args: Array<String>,
        mapper: (Cursor) -> T
    ): List<T> {
        val result = mutableListOf<T>()
        database.readableDatabase.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(mapper(cursor))
            }
        }
        return result
    }

    private fun Cursor.toPatient() = Patient(
        id = getLong(getColumnIndexOrThrow("id")),
        accountId = getNullableLong("account_id"),
        medicalRecordCode = getString(getColumnIndexOrThrow("medical_record_code")),
        fullName = getString(getColumnIndexOrThrow("full_name")),
        dateOfBirth = getNullableString("date_of_birth"),
        gender = getNullableString("gender"),
        phone = getNullableString("phone"),
        address = getNullableString("address")
    )

    private fun Cursor.toDoctor() = Doctor(
        id = getLong(getColumnIndexOrThrow("id")),
        accountId = getLong(getColumnIndexOrThrow("account_id")),
        licenseCode = getString(getColumnIndexOrThrow("license_code")),
        fullName = getString(getColumnIndexOrThrow("full_name")),
        specialty = getNullableString("specialty")
    )

    private fun Cursor.toAllergy() = Allergy(
        id = getLong(getColumnIndexOrThrow("id")),
        patientId = getLong(getColumnIndexOrThrow("patient_id")),
        substance = getString(getColumnIndexOrThrow("substance")),
        reaction = getNullableString("reaction"),
        severity = getString(getColumnIndexOrThrow("severity"))
    )

    private fun Cursor.toAppointment() = Appointment(
        id = getLong(getColumnIndexOrThrow("id")),
        code = getString(getColumnIndexOrThrow("appointment_code")),
        patientId = getLong(getColumnIndexOrThrow("patient_id")),
        doctorId = getLong(getColumnIndexOrThrow("doctor_id")),
        time = getString(getColumnIndexOrThrow("appointment_time")),
        status = getString(getColumnIndexOrThrow("status")),
        reason = getNullableString("reason")
    )

    private fun Cursor.toEncounter() = Encounter(
        id = getLong(getColumnIndexOrThrow("id")),
        code = getString(getColumnIndexOrThrow("encounter_code")),
        appointmentId = getNullableLong("appointment_id"),
        patientId = getLong(getColumnIndexOrThrow("patient_id")),
        doctorId = getLong(getColumnIndexOrThrow("doctor_id")),
        time = getString(getColumnIndexOrThrow("encounter_time")),
        diagnosis = getNullableString("diagnosis"),
        notes = getNullableString("notes")
    )

    private fun Cursor.toPrescription() = Prescription(
        id = getLong(getColumnIndexOrThrow("id")),
        code = getString(getColumnIndexOrThrow("prescription_code")),
        encounterId = getLong(getColumnIndexOrThrow("encounter_id")),
        patientId = getLong(getColumnIndexOrThrow("patient_id")),
        doctorId = getLong(getColumnIndexOrThrow("doctor_id")),
        medicine = getString(getColumnIndexOrThrow("medicine")),
        dosage = getNullableString("dosage"),
        instructions = getNullableString("instructions"),
        doctorName = getNullableString("doctor_name")
    )

    private fun Cursor.toLabResult() = LabResult(
        id = getLong(getColumnIndexOrThrow("id")),
        code = getString(getColumnIndexOrThrow("result_code")),
        orderId = getLong(getColumnIndexOrThrow("order_id")),
        patientId = getLong(getColumnIndexOrThrow("patient_id")),
        value = getNullableString("result_value"),
        unit = getNullableString("unit"),
        referenceRange = getNullableString("reference_range"),
        status = getString(getColumnIndexOrThrow("status")),
        time = getNullableString("result_time")
    )

    private fun Cursor.toCharge() = Charge(
        id = getLong(getColumnIndexOrThrow("id")),
        code = getString(getColumnIndexOrThrow("charge_code")),
        encounterId = getNullableLong("encounter_id"),
        patientId = getLong(getColumnIndexOrThrow("patient_id")),
        description = getString(getColumnIndexOrThrow("description")),
        amountMinor = getInt(getColumnIndexOrThrow("amount_minor")),
        status = getString(getColumnIndexOrThrow("status"))
    )

    private fun Cursor.toAccountSummary() = AccountSummary(
        accountId = getLong(getColumnIndexOrThrow("id")),
        username = getString(getColumnIndexOrThrow("username")),
        identifier = getString(getColumnIndexOrThrow("identifier")),
        roleCode = getString(getColumnIndexOrThrow("role_code")),
        roleName = getString(getColumnIndexOrThrow("role_name")),
        displayName = getString(getColumnIndexOrThrow("display_name")),
        active = getInt(getColumnIndexOrThrow("active")) == 1
    )

    private fun Cursor.getNullableString(columnName: String): String? {
        val index = getColumnIndexOrThrow(columnName)
        return if (isNull(index)) null else getString(index)
    }

    private fun Cursor.getNullableLong(columnName: String): Long? {
        val index = getColumnIndexOrThrow(columnName)
        return if (isNull(index)) null else getLong(index)
    }
}
