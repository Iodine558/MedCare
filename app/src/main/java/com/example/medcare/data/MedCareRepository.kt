package com.example.medcare.data

import android.content.ContentValues
import android.database.Cursor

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
            else -> false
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
            else -> false
        }
        return if (allowed) getResultsForPatient(patientId) else emptyList()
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
}
