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
            SELECT a.id, a.password_hash, a.password_salt
            FROM accounts a
            JOIN roles r ON r.id = a.role_id
            WHERE a.active = 1
              AND (a.identifier = ? OR a.username = ?)
              AND r.code = ?
            """.trimIndent()
        db.rawQuery(
            sql,
            arrayOf(
                normalizedIdentifier,
                normalizedIdentifier,
                roleCode
            )
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(cursor.getColumnIndexOrThrow("id"))
                val storedHash = cursor.getString(cursor.getColumnIndexOrThrow("password_hash"))
                val saltIndex = cursor.getColumnIndex("password_salt")
                val salt = if (saltIndex >= 0 && !cursor.isNull(saltIndex)) cursor.getString(saltIndex) else null

                if (salt != null) {
                    val computedHash = MedCareDatabase.sha256WithSalt(password, salt)
                    if (computedHash == storedHash) return id
                } else {
                    val legacyHash = MedCareDatabase.sha256(password)
                    if (legacyHash == storedHash) {
                        val newSalt = "salt_$id"
                        val newHash = MedCareDatabase.sha256WithSalt(password, newSalt)
                        val wdb = database.writableDatabase
                        val cv = ContentValues().apply {
                            put("password_salt", newSalt)
                            put("password_hash", newHash)
                        }
                        wdb.update("accounts", cv, "id = ?", arrayOf(id.toString()))
                        return id
                    }
                }
            }
        }
        return null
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
                   identity_card, date_of_birth, gender, phone, address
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
                   identity_card, date_of_birth, gender, phone, address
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
        identityCard = getNullableString("identity_card"),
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

    fun canManagePatients(accountId: Long): Boolean {
        return hasPermission(accountId, Permission.VIEW_PATIENT_RECORDS) ||
                hasPermission(accountId, Permission.MANAGE_ACCOUNTS)
    }

    fun maskPatientData(patient: Patient, canViewFull: Boolean): Patient {
        if (canViewFull) return patient
        return patient.copy(
            identityCard = patient.identityCard?.let { maskIdentityCard(it) },
            phone = patient.phone?.let { maskPhone(it) },
            address = patient.address?.let { maskAddress(it) }
        )
    }

    private fun maskIdentityCard(card: String): String {
        val trimmed = card.trim()
        if (trimmed.length < 8) return "*******"
        return trimmed.take(4) + "****" + trimmed.takeLast(4)
    }

    private fun maskPhone(phone: String): String {
        val trimmed = phone.trim()
        if (trimmed.length < 6) return "****"
        return trimmed.take(3) + "****" + trimmed.takeLast(3)
    }

    private fun maskAddress(address: String): String {
        val parts = address.split(",")
        if (parts.size > 1) {
            return "***, " + parts.drop(1).joinToString(",")
        }
        return "***"
    }

    fun searchPatients(query: String, requestingAccountId: Long): List<Patient> {
        val canManage = canManagePatients(requestingAccountId)
        val isPatientUser = hasPermission(requestingAccountId, Permission.VIEW_OWN_PATIENT_DATA)

        if (!canManage && !isPatientUser) {
            return emptyList()
        }

        val trimmedQuery = query.trim()
        val db = database.readableDatabase
        val sql = if (trimmedQuery.isEmpty()) {
            """
            SELECT id, account_id, medical_record_code, full_name,
                   identity_card, date_of_birth, gender, phone, address
            FROM patients
            ORDER BY full_name ASC
            """.trimIndent()
        } else {
            """
            SELECT id, account_id, medical_record_code, full_name,
                   identity_card, date_of_birth, gender, phone, address
            FROM patients
            WHERE medical_record_code LIKE ?
               OR identity_card LIKE ?
               OR full_name LIKE ?
               OR phone LIKE ?
            ORDER BY full_name ASC
            """.trimIndent()
        }

        val args = if (trimmedQuery.isEmpty()) {
            emptyArray()
        } else {
            val pattern = "%$trimmedQuery%"
            arrayOf(pattern, pattern, pattern, pattern)
        }

        val list = mutableListOf<Patient>()
        db.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) {
                val p = cursor.toPatient()
                if (canManage) {
                    list.add(p)
                } else {
                    val ownedPatientId = getPatientByAccountId(requestingAccountId)?.id
                    if (p.id == ownedPatientId) {
                        list.add(p)
                    }
                }
            }
        }
        return list
    }

    fun createPatient(
        requestingAccountId: Long,
        fullName: String,
        medicalRecordCode: String? = null,
        identityCard: String? = null,
        dateOfBirth: String? = null,
        gender: String? = null,
        phone: String? = null,
        address: String? = null
    ): PatientOperationResult {
        if (!canManagePatients(requestingAccountId)) {
            return PatientOperationResult.Error("Tài khoản không có quyền tạo hồ sơ bệnh nhân")
        }

        val trimmedName = fullName.trim()
        if (trimmedName.isEmpty()) {
            return PatientOperationResult.Error("Họ và tên bệnh nhân không được để trống")
        }

        val trimmedCard = identityCard?.trim()?.ifEmpty { null }
        val trimmedPhone = phone?.trim()?.ifEmpty { null }

        if (trimmedPhone != null && (trimmedPhone.length < 8 || !trimmedPhone.all { it.isDigit() || it == '+' || it == ' ' || it == '-' })) {
            return PatientOperationResult.Error("Số điện thoại không hợp lệ")
        }

        val db = database.writableDatabase

        if (trimmedCard != null) {
            db.rawQuery(
                "SELECT COUNT(*) FROM patients WHERE identity_card = ?",
                arrayOf(trimmedCard)
            ).use { cursor ->
                if (cursor.moveToFirst() && cursor.getInt(0) > 0) {
                    return PatientOperationResult.Error("Số CCCD đã tồn tại trên hệ thống")
                }
            }
        }

        val finalCode = medicalRecordCode?.trim()?.ifEmpty { null } ?: run {
            val count = countActiveSeedPatients() + 1
            "BN-${System.currentTimeMillis().toString().takeLast(6)}-$count"
        }

        db.rawQuery(
            "SELECT COUNT(*) FROM patients WHERE medical_record_code = ?",
            arrayOf(finalCode)
        ).use { cursor ->
            if (cursor.moveToFirst() && cursor.getInt(0) > 0) {
                return PatientOperationResult.Error("Mã hồ sơ đã tồn tại")
            }
        }

        val cv = ContentValues().apply {
            put("medical_record_code", finalCode)
            put("full_name", trimmedName)
            trimmedCard?.let { put("identity_card", it) }
            dateOfBirth?.trim()?.ifEmpty { null }?.let { put("date_of_birth", it) }
            gender?.trim()?.ifEmpty { null }?.let { put("gender", it) }
            trimmedPhone?.let { put("phone", it) }
            address?.trim()?.ifEmpty { null }?.let { put("address", it) }
        }

        val newId = db.insert("patients", null, cv)
        if (newId == -1L) {
            return PatientOperationResult.Error("Không thể tạo hồ sơ bệnh nhân")
        }

        val newPatient = Patient(
            id = newId,
            accountId = null,
            medicalRecordCode = finalCode,
            fullName = trimmedName,
            identityCard = trimmedCard,
            dateOfBirth = dateOfBirth?.trim()?.ifEmpty { null },
            gender = gender?.trim()?.ifEmpty { null },
            phone = trimmedPhone,
            address = address?.trim()?.ifEmpty { null }
        )

        return PatientOperationResult.Success(newPatient)
    }

    fun updatePatient(
        requestingAccountId: Long,
        patientId: Long,
        fullName: String,
        identityCard: String? = null,
        dateOfBirth: String? = null,
        gender: String? = null,
        phone: String? = null,
        address: String? = null
    ): PatientOperationResult {
        if (!canManagePatients(requestingAccountId)) {
            return PatientOperationResult.Error("Tài khoản không có quyền cập nhật hồ sơ bệnh nhân")
        }

        val existing = getPatientForRequest(requestingAccountId, patientId)
            ?: return PatientOperationResult.Error("Không tìm thấy hồ sơ bệnh nhân cần cập nhật")

        val trimmedName = fullName.trim()
        if (trimmedName.isEmpty()) {
            return PatientOperationResult.Error("Họ và tên bệnh nhân không được để trống")
        }

        val trimmedCard = identityCard?.trim()?.ifEmpty { null }
        val trimmedPhone = phone?.trim()?.ifEmpty { null }

        if (trimmedPhone != null && (trimmedPhone.length < 8 || !trimmedPhone.all { it.isDigit() || it == '+' || it == ' ' || it == '-' })) {
            return PatientOperationResult.Error("Số điện thoại không hợp lệ")
        }

        val db = database.writableDatabase

        if (trimmedCard != null) {
            db.rawQuery(
                "SELECT COUNT(*) FROM patients WHERE identity_card = ? AND id != ?",
                arrayOf(trimmedCard, patientId.toString())
            ).use { cursor ->
                if (cursor.moveToFirst() && cursor.getInt(0) > 0) {
                    return PatientOperationResult.Error("Số CCCD đã trùng với hồ sơ bệnh nhân khác")
                }
            }
        }

        val cv = ContentValues().apply {
            put("full_name", trimmedName)
            put("identity_card", trimmedCard)
            put("date_of_birth", dateOfBirth?.trim()?.ifEmpty { null })
            put("gender", gender?.trim()?.ifEmpty { null })
            put("phone", trimmedPhone)
            put("address", address?.trim()?.ifEmpty { null })
        }

        val rows = db.update("patients", cv, "id = ?", arrayOf(patientId.toString()))
        if (rows == 0) {
            return PatientOperationResult.Error("Cập nhật thất bại")
        }

        val updated = existing.copy(
            fullName = trimmedName,
            identityCard = trimmedCard,
            dateOfBirth = dateOfBirth?.trim()?.ifEmpty { null },
            gender = gender?.trim()?.ifEmpty { null },
            phone = trimmedPhone,
            address = address?.trim()?.ifEmpty { null }
        )

        return PatientOperationResult.Success(updated)
    }

    fun findPotentialDuplicates(requestingAccountId: Long): List<DuplicatePatientGroup> {
        if (!canManagePatients(requestingAccountId)) {
            return emptyList()
        }

        val db = database.readableDatabase
        val groups = mutableListOf<DuplicatePatientGroup>()

        val cardSql = """
            SELECT identity_card, COUNT(*) as c
            FROM patients
            WHERE identity_card IS NOT NULL AND TRIM(identity_card) != ''
            GROUP BY identity_card
            HAVING c > 1
        """.trimIndent()

        val dupCards = mutableListOf<String>()
        db.rawQuery(cardSql, null).use { cursor ->
            while (cursor.moveToNext()) {
                dupCards.add(cursor.getString(0))
            }
        }

        for (card in dupCards) {
            val patients = queryList(
                """
                SELECT id, account_id, medical_record_code, full_name,
                       identity_card, date_of_birth, gender, phone, address
                FROM patients
                WHERE identity_card = ?
                ORDER BY id ASC
                """.trimIndent(),
                arrayOf(card)
            ) { it.toPatient() }
            if (patients.size > 1) {
                groups.add(DuplicatePatientGroup("Trùng CCCD: $card", patients))
            }
        }

        val nameDobSql = """
            SELECT full_name, date_of_birth, COUNT(*) as c
            FROM patients
            WHERE full_name IS NOT NULL AND date_of_birth IS NOT NULL
            GROUP BY full_name, date_of_birth
            HAVING c > 1
        """.trimIndent()

        val dupNameDobs = mutableListOf<Pair<String, String>>()
        db.rawQuery(nameDobSql, null).use { cursor ->
            while (cursor.moveToNext()) {
                dupNameDobs.add(Pair(cursor.getString(0), cursor.getString(1)))
            }
        }

        for ((name, dob) in dupNameDobs) {
            val patients = queryList(
                """
                SELECT id, account_id, medical_record_code, full_name,
                       identity_card, date_of_birth, gender, phone, address
                FROM patients
                WHERE full_name = ? AND date_of_birth = ?
                ORDER BY id ASC
                """.trimIndent(),
                arrayOf(name, dob)
            ) { it.toPatient() }
            if (patients.size > 1 && groups.none { group -> group.patients.map { it.id }.toSet() == patients.map { it.id }.toSet() }) {
                groups.add(DuplicatePatientGroup("Trùng Họ tên và Ngày sinh: $name ($dob)", patients))
            }
        }

        return groups
    }

    fun mergePatientRecords(
        requestingAccountId: Long,
        primaryPatientId: Long,
        duplicatePatientId: Long
    ): MergePatientResult {
        if (!canManagePatients(requestingAccountId)) {
            return MergePatientResult.Error("Tài khoản không có quyền gộp hồ sơ bệnh nhân")
        }

        if (primaryPatientId == duplicatePatientId) {
            return MergePatientResult.Error("Không thể gộp hồ sơ với chính nó")
        }

        val primary = getPatientForRequest(requestingAccountId, primaryPatientId)
            ?: return MergePatientResult.Error("Không tìm thấy hồ sơ chính (ID: $primaryPatientId)")
        val duplicate = getPatientForRequest(requestingAccountId, duplicatePatientId)
            ?: return MergePatientResult.Error("Không tìm thấy hồ sơ trùng (ID: $duplicatePatientId)")

        val db = database.writableDatabase
        db.beginTransaction()
        try {
            val dupIdStr = duplicatePatientId.toString()
            val priIdStr = primaryPatientId.toString()

            val aptCv = ContentValues().apply { put("patient_id", primaryPatientId) }
            db.update("appointments", aptCv, "patient_id = ?", arrayOf(dupIdStr))

            val encCv = ContentValues().apply { put("patient_id", primaryPatientId) }
            db.update("encounters", encCv, "patient_id = ?", arrayOf(dupIdStr))

            val rxCv = ContentValues().apply { put("patient_id", primaryPatientId) }
            db.update("prescriptions", rxCv, "patient_id = ?", arrayOf(dupIdStr))

            val ordCv = ContentValues().apply { put("patient_id", primaryPatientId) }
            db.update("orders", ordCv, "patient_id = ?", arrayOf(dupIdStr))

            val resCv = ContentValues().apply { put("patient_id", primaryPatientId) }
            db.update("results", resCv, "patient_id = ?", arrayOf(dupIdStr))

            val chgCv = ContentValues().apply { put("patient_id", primaryPatientId) }
            db.update("charges", chgCv, "patient_id = ?", arrayOf(dupIdStr))

            val algCv = ContentValues().apply { put("patient_id", primaryPatientId) }
            db.update("allergies", algCv, "patient_id = ?", arrayOf(dupIdStr))

            db.delete("patients", "id = ?", arrayOf(dupIdStr))

            val auditCv = ContentValues().apply {
                put("account_id", requestingAccountId)
                put("action", "MERGE_PATIENT_RECORDS")
                put("entity_type", "patients")
                put("entity_id", priIdStr)
                put("details", "Gộp hồ sơ trùng ID $dupIdStr (${duplicate.medicalRecordCode}) vào hồ sơ chính ID $priIdStr (${primary.medicalRecordCode})")
                put("created_at", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()))
            }
            db.insert("audit_logs", null, auditCv)

            db.setTransactionSuccessful()
        } catch (e: Exception) {
            return MergePatientResult.Error("Lỗi khi gộp hồ sơ: ${e.message}")
        } finally {
            db.endTransaction()
        }

        return MergePatientResult.Success(primaryPatientId, duplicatePatientId)
    }

    fun searchMedicines(query: String? = null, category: String? = null): List<Medicine> {
        val db = database.readableDatabase
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()

        val trimmedQuery = query?.trim()?.ifEmpty { null }
        if (trimmedQuery != null) {
            clauses.add("(name LIKE ? OR medicine_code LIKE ? OR active_ingredient LIKE ?)")
            val pattern = "%$trimmedQuery%"
            args.add(pattern)
            args.add(pattern)
            args.add(pattern)
        }

        val trimmedCat = category?.trim()?.ifEmpty { null }
        if (trimmedCat != null) {
            clauses.add("category = ?")
            args.add(trimmedCat)
        }

        val whereSql = if (clauses.isNotEmpty()) "WHERE " + clauses.joinToString(" AND ") else ""
        val sql = "SELECT id, medicine_code, name, category, active_ingredient, unit, dosage_form, default_usage FROM medicines $whereSql ORDER BY name ASC"

        val list = mutableListOf<Medicine>()
        db.rawQuery(sql, args.toTypedArray()).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Medicine(
                        id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        code = cursor.getString(cursor.getColumnIndexOrThrow("medicine_code")),
                        name = cursor.getString(cursor.getColumnIndexOrThrow("name")),
                        category = cursor.getString(cursor.getColumnIndexOrThrow("category")),
                        activeIngredient = cursor.getNullableString("active_ingredient"),
                        unit = cursor.getNullableString("unit"),
                        dosageForm = cursor.getNullableString("dosage_form"),
                        defaultUsage = cursor.getNullableString("default_usage")
                    )
                )
            }
        }
        return list
    }

    fun searchServices(query: String? = null, category: String? = null): List<MedicalService> {
        val db = database.readableDatabase
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()

        val trimmedQuery = query?.trim()?.ifEmpty { null }
        if (trimmedQuery != null) {
            clauses.add("(name LIKE ? OR service_code LIKE ?)")
            val pattern = "%$trimmedQuery%"
            args.add(pattern)
            args.add(pattern)
        }

        val trimmedCat = category?.trim()?.ifEmpty { null }
        if (trimmedCat != null) {
            clauses.add("category = ?")
            args.add(trimmedCat)
        }

        val whereSql = if (clauses.isNotEmpty()) "WHERE " + clauses.joinToString(" AND ") else ""
        val sql = "SELECT id, service_code, name, category, unit_price_minor, description FROM services $whereSql ORDER BY name ASC"

        val list = mutableListOf<MedicalService>()
        db.rawQuery(sql, args.toTypedArray()).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    MedicalService(
                        id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        code = cursor.getString(cursor.getColumnIndexOrThrow("service_code")),
                        name = cursor.getString(cursor.getColumnIndexOrThrow("name")),
                        category = cursor.getString(cursor.getColumnIndexOrThrow("category")),
                        unitPriceMinor = cursor.getInt(cursor.getColumnIndexOrThrow("unit_price_minor")),
                        description = cursor.getNullableString("description")
                    )
                )
            }
        }
        return list
    }

    fun getPatientAllergies(patientId: Long, requestingAccountId: Long): List<PatientAllergy> {
        val isPatientUser = hasPermission(requestingAccountId, Permission.VIEW_OWN_PATIENT_DATA)
        val canManage = canManagePatients(requestingAccountId)

        val allowed = if (canManage) {
            true
        } else if (isPatientUser) {
            getPatientByAccountId(requestingAccountId)?.id == patientId
        } else false

        if (!allowed) return emptyList()

        val db = database.readableDatabase
        val sql = """
            SELECT a.id, a.patient_id, a.substance, a.reaction, a.severity,
                   a.source, a.status, d.full_name as doctor_name
            FROM allergies a
            LEFT JOIN doctors d ON a.confirmed_by_doctor_id = d.id
            WHERE a.patient_id = ?
            ORDER BY a.id DESC
        """.trimIndent()

        val list = mutableListOf<PatientAllergy>()
        db.rawQuery(sql, arrayOf(patientId.toString())).use { cursor ->
            while (cursor.moveToNext()) {
                val statusCode = cursor.getString(cursor.getColumnIndexOrThrow("status"))
                val statusEnum = AllergyStatus.entries.firstOrNull { it.code == statusCode } ?: AllergyStatus.DA_XAC_NHAN_DI_UNG
                list.add(
                    PatientAllergy(
                        id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        patientId = cursor.getLong(cursor.getColumnIndexOrThrow("patient_id")),
                        substance = cursor.getString(cursor.getColumnIndexOrThrow("substance")),
                        reaction = cursor.getNullableString("reaction"),
                        severity = cursor.getString(cursor.getColumnIndexOrThrow("severity")),
                        source = cursor.getNullableString("source"),
                        confirmedByDoctorName = cursor.getNullableString("doctor_name"),
                        status = statusEnum
                    )
                )
            }
        }

        if (list.isEmpty()) {
            list.add(
                PatientAllergy(
                    id = 0L,
                    patientId = patientId,
                    substance = "Chưa có thông tin ghi nhận",
                    reaction = null,
                    severity = "Khong",
                    source = "Hệ thống ghi nhận",
                    confirmedByDoctorName = null,
                    status = AllergyStatus.CHUA_RO_TIEN_SU
                )
            )
        }

        return list
    }

    fun savePatientAllergy(
        requestingAccountId: Long,
        patientId: Long,
        substance: String,
        reaction: String? = null,
        severity: String = "Nhe",
        source: String? = null,
        status: AllergyStatus = AllergyStatus.DA_XAC_NHAN_DI_UNG
    ): AllergyOperationResult {
        val canManage = canManagePatients(requestingAccountId)
        if (!canManage) {
            return AllergyOperationResult.Error("Tài khoản không có quyền ghi nhận tiền sử dị ứng")
        }

        val trimmedSubstance = substance.trim()
        if (trimmedSubstance.isEmpty()) {
            return AllergyOperationResult.Error("Tên tác nhân dị ứng không được để trống")
        }

        val db = database.writableDatabase
        var doctorId: Long? = null
        db.rawQuery("SELECT id FROM doctors WHERE account_id = ?", arrayOf(requestingAccountId.toString())).use { cursor ->
            if (cursor.moveToFirst()) {
                doctorId = cursor.getLong(0)
            }
        }

        val cv = ContentValues().apply {
            put("patient_id", patientId)
            put("substance", trimmedSubstance)
            put("reaction", reaction?.trim()?.ifEmpty { null })
            put("severity", severity)
            put("source", source?.trim()?.ifEmpty { null } ?: "Bác sĩ ghi nhận")
            doctorId?.let { put("confirmed_by_doctor_id", it) }
            put("status", status.code)
        }

        val newId = db.insert("allergies", null, cv)
        if (newId == -1L) {
            return AllergyOperationResult.Error("Lỗi khi lưu tiền sử dị ứng")
        }

        val doctorName = doctorId?.let { docId ->
            var dName: String? = null
            db.rawQuery("SELECT full_name FROM doctors WHERE id = ?", arrayOf(docId.toString())).use { cursor ->
                if (cursor.moveToFirst()) dName = cursor.getString(0)
            }
            dName
        }

        val allergy = PatientAllergy(
            id = newId,
            patientId = patientId,
            substance = trimmedSubstance,
            reaction = reaction?.trim()?.ifEmpty { null },
            severity = severity,
            source = source?.trim()?.ifEmpty { null } ?: "Bác sĩ ghi nhận",
            confirmedByDoctorName = doctorName,
            status = status
        )

        return AllergyOperationResult.Success(allergy)
    }

    fun checkAllergyWarning(
        patientId: Long,
        medicineOrSubstanceName: String,
        requestingAccountId: Long
    ): AllergyWarningResult {
        val allergies = getPatientAllergies(patientId, requestingAccountId)
        val confirmedAllergies = allergies.filter { it.status == AllergyStatus.DA_XAC_NHAN_DI_UNG }

        val target = medicineOrSubstanceName.trim()
        if (target.isEmpty() || confirmedAllergies.isEmpty()) {
            return AllergyWarningResult(hasWarning = false)
        }

        val matchedAllergy = confirmedAllergies.firstOrNull { allergy ->
            val sub = allergy.substance.trim()
            sub.contains(target, ignoreCase = true) || target.contains(sub, ignoreCase = true)
        }

        if (matchedAllergy != null) {
            val msg = "CẢNH BÁO DỊ ỨNG: Bệnh nhân có tiền sử dị ứng đã xác nhận với tác nhân '${matchedAllergy.substance}' (Mức độ: ${matchedAllergy.severity}, Biểu hiện: ${matchedAllergy.reaction ?: "Chưa rõ"}). Bác sĩ vui lòng kiểm tra chuyên môn trước khi kê đơn."
            return AllergyWarningResult(
                hasWarning = true,
                warningMessage = msg,
                allergyDetails = matchedAllergy
            )
        }

        return AllergyWarningResult(hasWarning = false)
    }

    fun getFacilities(): List<Facility> {
        val list = mutableListOf<Facility>()
        database.readableDatabase.rawQuery(
            "SELECT id, facility_code, name, address, phone, active FROM facilities WHERE active = 1 ORDER BY name ASC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Facility(
                        id = cursor.getLong(0),
                        code = cursor.getString(1),
                        name = cursor.getString(2),
                        address = cursor.getString(3),
                        phone = cursor.getString(4),
                        active = cursor.getInt(5) == 1
                    )
                )
            }
        }
        if (list.isEmpty()) {
            list.add(Facility(1L, "FAC-001", "Bệnh viện MedCare Cơ sở 1 - Quận 1", "123 Nguyễn Huệ, Quận 1, TP.HCM", "028 1234 5678"))
            list.add(Facility(2L, "FAC-002", "Bệnh viện MedCare Cơ sở 2 - Thủ Đức", "456 Võ Văn Ngân, TP. Thủ Đức", "028 8765 4321"))
        }
        return list
    }

    fun getDepartments(facilityId: Long? = null): List<Department> {
        val list = mutableListOf<Department>()
        val sql = if (facilityId != null) {
            "SELECT id, facility_id, dept_code, name, description FROM departments WHERE facility_id = ? ORDER BY name ASC"
        } else {
            "SELECT id, facility_id, dept_code, name, description FROM departments ORDER BY name ASC"
        }
        val args = if (facilityId != null) arrayOf(facilityId.toString()) else null
        database.readableDatabase.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Department(
                        id = cursor.getLong(0),
                        facilityId = cursor.getLong(1),
                        code = cursor.getString(2),
                        name = cursor.getString(3),
                        description = cursor.getNullableString("description")
                    )
                )
            }
        }
        if (list.isEmpty()) {
            list.add(Department(1L, 1L, "DEP-001", "Nội Hô hấp", "Khám và điều trị các bệnh lý đường hô hấp"))
            list.add(Department(2L, 1L, "DEP-002", "Tim mạch", "Khám và điều trị các bệnh lý tim mạch, huyết áp"))
            list.add(Department(3L, 1L, "DEP-003", "Nhi khoa", "Khám và chăm sóc sức khỏe trẻ em"))
            list.add(Department(4L, 1L, "DEP-004", "Tai Mũi Họng", "Khám và điều trị tai mũi họng"))
        }
        return list
    }

    fun getHealthArticles(): List<HealthArticle> {
        val list = mutableListOf<HealthArticle>()
        database.readableDatabase.rawQuery(
            "SELECT id, title, category, summary, content, author, published_date FROM health_articles ORDER BY id DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    HealthArticle(
                        id = cursor.getLong(0),
                        title = cursor.getString(1),
                        category = cursor.getString(2),
                        summary = cursor.getString(3),
                        content = cursor.getString(4),
                        author = cursor.getString(5),
                        publishedDate = cursor.getString(6)
                    )
                )
            }
        }
        if (list.isEmpty()) {
            list.add(
                HealthArticle(
                    1L,
                    "Hướng dẫn phòng ngừa cúm mùa hiệu quả cho cả gia đình",
                    "Sức khỏe thường thức",
                    "Các giải pháp phòng bệnh cúm mùa đơn giản và khoa học.",
                    "Giữ vệ sinh tay, đeo khẩu trang nơi đông người, tiêm vắc xin định kỳ...",
                    "ThS. BS. Nguyễn Văn A",
                    "2026-12-01"
                )
            )
            list.add(
                HealthArticle(
                    2L,
                    "Chế độ dinh dưỡng hợp lý cho người bệnh cao huyết áp",
                    "Dinh dưỡng y học",
                    "Những thực phẩm nên ăn và nên tránh để kiểm soát huyết áp.",
                    "Giảm muối trong bữa ăn, tăng cường rau xanh, trái cây và vận động nhẹ nhàng...",
                    "BS CKI. Lê Thu Hà",
                    "2026-12-05"
                )
            )
        }
        return list
    }

    fun getPatientRelatives(patientId: Long): List<RelativeProfile> {
        val list = mutableListOf<RelativeProfile>()
        database.readableDatabase.rawQuery(
            "SELECT id, patient_id, full_name, relationship, phone, date_of_birth, gender, identity_card FROM relative_profiles WHERE patient_id = ? ORDER BY id DESC",
            arrayOf(patientId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    RelativeProfile(
                        id = cursor.getLong(0),
                        patientId = cursor.getLong(1),
                        fullName = cursor.getString(2),
                        relationship = cursor.getString(3),
                        phone = cursor.getNullableString("phone"),
                        dateOfBirth = cursor.getNullableString("date_of_birth"),
                        gender = cursor.getNullableString("gender"),
                        identityCard = cursor.getNullableString("identity_card")
                    )
                )
            }
        }
        return list
    }

    fun addRelativeProfile(
        requestingAccountId: Long,
        patientId: Long,
        fullName: String,
        relationship: String,
        phone: String? = null,
        dateOfBirth: String? = null,
        gender: String? = null,
        identityCard: String? = null
    ): Boolean {
        val ownedPatientId = getPatientByAccountId(requestingAccountId)?.id
        if (ownedPatientId != patientId && !canManagePatients(requestingAccountId)) {
            return false
        }
        val cv = ContentValues().apply {
            put("patient_id", patientId)
            put("full_name", fullName.trim())
            put("relationship", relationship)
            phone?.let { put("phone", it.trim()) }
            dateOfBirth?.let { put("date_of_birth", it.trim()) }
            gender?.let { put("gender", it.trim()) }
            identityCard?.let { put("identity_card", it.trim()) }
        }
        val id = database.writableDatabase.insert("relative_profiles", null, cv)
        return id != -1L
    }

    fun updateAppointmentStatus(
        requestingAccountId: Long,
        appointmentId: Long,
        newStatus: String
    ): Boolean {
        if (!hasPermission(requestingAccountId, Permission.MANAGE_APPOINTMENTS)) return false
        val cv = ContentValues().apply {
            put("status", newStatus)
        }
        val rows = database.writableDatabase.update(
            "appointments",
            cv,
            "id = ?",
            arrayOf(appointmentId.toString())
        )
        return rows > 0
    }
}
