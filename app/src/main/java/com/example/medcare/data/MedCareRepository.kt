package com.example.medcare.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteConstraintException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class MedCareRepository(
    private val database: MedCareDatabase,
    private val apiClient: MedCareApiClient? = null,
    private val isDemoModeProvider: () -> Boolean = { true }
) {
    private val useRemoteApi: Boolean
        get() = apiClient != null && apiClient.isConfigured && !isDemoModeProvider()

    val isRemoteApiEnabled: Boolean
        get() = useRemoteApi

    /** Chỉ có khi đang chạy trực tuyến; các kho dữ liệu khác dùng chung phiên đăng nhập này. */
    internal val remoteClient: MedCareApiClient?
        get() = apiClient?.takeIf { useRemoteApi }

    suspend fun chatWithAssistant(messages: List<AiChatTurn>): String {
        val client = apiClient?.takeIf { it.isConfigured && !isDemoModeProvider() }
            ?: return HealthGuide.reply(
                messages.filter { it.role == AiChatRole.USER }.map { it.content },
                queryList("SELECT DISTINCT specialty FROM doctors WHERE specialty IS NOT NULL", emptyArray()) { it.getString(0) }
            )
        return client.sendAiChatMessage(messages)
    }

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
        if (useRemoteApi) return true
        val roleCode = getRoleCode(accountId) ?: return false
        val role = UserRole.entries.firstOrNull { it.code == roleCode } ?: return false
        val permissions = when (role) {
            UserRole.PATIENT -> setOf(Permission.VIEW_OWN_PATIENT_DATA)
            UserRole.DOCTOR -> setOf(
                Permission.VIEW_PATIENT_RECORDS,
                Permission.MANAGE_APPOINTMENTS,
                Permission.MANAGE_PRESCRIPTIONS
            )
            // Quản trị không khám, không kê đơn và không đổi trạng thái ca khám.
            UserRole.ADMIN -> setOf(
                Permission.VIEW_PATIENT_RECORDS,
                Permission.MANAGE_CHARGES,
                Permission.MANAGE_ACCOUNTS,
                Permission.VIEW_AUDIT_LOG
            )
        }
        return permission in permissions
    }

    fun authenticate(identifier: String, password: String, roleCode: String): Long? {
        return authenticateWithApi(identifier, password, roleCode)?.accountId
    }

    fun authenticateWithApi(identifier: String, password: String, roleCode: String): ApiAuthResponse? {
        if (useRemoteApi) {
            return runBlocking {
                apiClient!!.login(identifier, password, roleCode)
            }
        }
        val normalizedIdentifier = identifier.trim()
        val db = database.readableDatabase
        val sql =
            """
            SELECT a.id, a.password_hash, a.password_salt
            FROM accounts a
            JOIN roles r ON r.id = a.role_id
            WHERE a.active = 1
              AND (a.identifier = ? OR a.username = ? OR EXISTS (
                  SELECT 1 FROM patients p LEFT JOIN health_insurance h ON h.patient_id = p.id
                  WHERE p.account_id = a.id AND ? IN (p.identity_card, p.medical_record_code, h.card_number)
              ))
              AND r.code = ?
            """.trimIndent()
        db.rawQuery(
            sql,
            arrayOf(
                normalizedIdentifier,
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
                if (!matchesPassword(password, storedHash, salt)) return null
                if (salt == null || salt == MedCareDatabase.LEGACY_SALT) {
                    val newSalt = MedCareDatabase.newSalt()
                    database.writableDatabase.update(
                        "accounts",
                        ContentValues().apply {
                            put("password_salt", newSalt)
                            put("password_hash", MedCareDatabase.sha256WithSalt(password, newSalt))
                        },
                        "id = ?",
                        arrayOf(id.toString())
                    )
                }
                val role = UserRole.entries.firstOrNull { it.code == roleCode } ?: UserRole.PATIENT
                return ApiAuthResponse(
                    accountId = id,
                    role = role,
                    accessToken = "demo-local-token-$id",
                    requiresOtp = role != UserRole.PATIENT
                )
            }
        }
        return null
    }

    /** Tài khoản cấp từ bản cũ lưu SHA-256 không salt dù cột salt có giá trị mặc định. */
    private fun matchesPassword(password: String, storedHash: String?, salt: String?): Boolean {
        if (storedHash == null) return false
        if (salt != null && MedCareDatabase.sha256WithSalt(password, salt) == storedHash) return true
        return (salt == null || salt == MedCareDatabase.LEGACY_SALT) &&
            MedCareDatabase.sha256(password) == storedHash
    }

    fun registerPatientAccount(
        fullName: String,
        identifier: String,
        phone: String,
        password: String
    ): PatientRegistrationResult {
        val normalizedName = fullName.trim()
        val normalizedIdentifier = identifier.trim()
        val normalizedPhone = phone.filter(Char::isDigit)
        ProfileValidation.requiredNameError(normalizedName)?.let {
            return PatientRegistrationResult.Failure(it)
        }
        if (normalizedIdentifier.length !in 9..12 || normalizedIdentifier.any { !it.isDigit() }) {
            return PatientRegistrationResult.Failure("Số CCCD/CMND phải gồm 9 đến 12 chữ số.")
        }
        if (normalizedPhone.length !in 9..12) {
            return PatientRegistrationResult.Failure("Số điện thoại phải gồm từ 9 đến 12 chữ số.")
        }
        if (password.length !in 8..128) {
            return PatientRegistrationResult.Failure("Mật khẩu phải có từ 8 đến 128 ký tự.")
        }

        if (useRemoteApi) {
            return try {
                runBlocking {
                    apiClient!!.registerPatient(
                        fullName = normalizedName,
                        identifier = normalizedIdentifier,
                        phone = normalizedPhone,
                        password = password
                    )
                }
                PatientRegistrationResult.Success(normalizedIdentifier)
            } catch (exception: ApiException) {
                PatientRegistrationResult.Failure(
                    exception.message ?: "Không thể đăng ký tài khoản bệnh nhân."
                )
            }
        }

        val db = database.writableDatabase
        db.beginTransaction()
        try {
            val roleId = db.rawQuery(
                "SELECT id FROM roles WHERE code = 'PATIENT'",
                null
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else null
            } ?: return PatientRegistrationResult.Failure("Không tìm thấy vai trò bệnh nhân.")

            val duplicateAccount = db.rawQuery(
                "SELECT 1 FROM accounts WHERE identifier = ? OR username = ? LIMIT 1",
                arrayOf(normalizedIdentifier, normalizedIdentifier)
            ).use { it.moveToFirst() }
            if (duplicateAccount) {
                return PatientRegistrationResult.Failure("Số CCCD/CMND này đã được đăng ký.")
            }

            val existingRecord = db.rawQuery(
                "SELECT 1 FROM patients WHERE identity_card = ? LIMIT 1",
                arrayOf(normalizedIdentifier)
            ).use { it.moveToFirst() }
            if (existingRecord) {
                return PatientRegistrationResult.Failure(
                    "Đã có hồ sơ bệnh nhân dùng số CCCD/CMND này. Vui lòng liên hệ cơ sở y tế."
                )
            }

            val passwordSalt = UUID.randomUUID().toString()
            val accountId = db.insertOrThrow(
                "accounts",
                null,
                ContentValues().apply {
                    put("role_id", roleId)
                    put("username", normalizedIdentifier)
                    put("identifier", normalizedIdentifier)
                    put("password_salt", passwordSalt)
                    put("password_hash", MedCareDatabase.sha256WithSalt(password, passwordSalt))
                    put("active", 1)
                }
            )
            val recordSuffix = UUID.randomUUID().toString()
                .replace("-", "")
                .take(12)
                .uppercase(Locale.ROOT)
            db.insertOrThrow(
                "patients",
                null,
                ContentValues().apply {
                    put("account_id", accountId)
                    put("medical_record_code", "MR-$recordSuffix")
                    put("full_name", normalizedName)
                    put("identity_card", normalizedIdentifier)
                    put("phone", normalizedPhone)
                }
            )
            db.setTransactionSuccessful()
            return PatientRegistrationResult.Success(normalizedIdentifier)
        } catch (exception: SQLiteConstraintException) {
            return PatientRegistrationResult.Failure("Số CCCD/CMND này đã được đăng ký.")
        } finally {
            db.endTransaction()
        }
    }

    fun getAccountSummary(accountId: Long): AccountSummary? {
        if (useRemoteApi) {
            val obj = runBlocking { apiClient!!.fetchJsonObject("/accounts/$accountId") }
            val data = obj.optJSONObject("data") ?: obj
            return data.toAccountSummary()
        }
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
        if (useRemoteApi) {
            val obj = runBlocking { apiClient!!.fetchJsonObject("/patients/by-account/$accountId") }
            val data = obj.optJSONObject("data") ?: obj
            return if (data.has("id")) data.toPatient() else null
        }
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
        if (useRemoteApi) {
            val obj = runBlocking { apiClient!!.fetchJsonObject("/patients/$patientId") }
            val data = obj.optJSONObject("data") ?: obj
            return if (data.has("id")) data.toPatient() else null
        }
        val roleCode = getRoleCode(requestingAccountId) ?: return null
        val role = UserRole.entries.firstOrNull { it.code == roleCode } ?: return null
        val allowed = when (role) {
            UserRole.PATIENT -> getPatientByAccountId(requestingAccountId)?.id == patientId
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

    fun getAppointmentsForPatient(patientId: Long): List<Appointment> {
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/patients/$patientId/appointments") }
            return arr.mapObjects { it.toAppointment() }
        }
        return queryList(
            """
            SELECT id, appointment_code, patient_id, doctor_id,
                   appointment_time, status, reason
            FROM appointments
            WHERE patient_id = ?
            ORDER BY appointment_time DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { it.toAppointment() }
    }

    fun getAppointmentDetailsForPatient(patientId: Long, requestingAccountId: Long): List<AppointmentDetails> {
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/patients/$patientId/appointments") }
            return arr.mapObjects { it.toAppointmentDetails() }
        }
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

    fun getEncountersForPatient(patientId: Long): List<Encounter> {
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/patients/$patientId/encounters") }
            return arr.mapObjects { it.toEncounter() }
        }
        return queryList(
            """
            SELECT id, encounter_code, appointment_id, patient_id,
                   doctor_id, encounter_time, diagnosis, notes, status,
                   symptoms, vital_signs, completed_at, updated_at, encounter_type
            FROM encounters
            WHERE patient_id = ?
            ORDER BY encounter_time DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { it.toEncounter() }
    }

    fun getEncountersForPatient(patientId: Long, requestingAccountId: Long): List<Encounter> {
        if (useRemoteApi) return getEncountersForPatient(patientId)
        if (!canAccessPatient(requestingAccountId, patientId)) return emptyList()
        return getEncountersForPatient(patientId)
    }

    fun getResultsForPatient(patientId: Long): List<LabResult> {
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/patients/$patientId/results") }
            return arr.mapObjects { it.toLabResult() }
        }
        return queryList(
            """
            SELECT id, result_code, order_id, patient_id,
                   result_value, unit, reference_range, status, result_time, image_ref
            FROM results
            WHERE patient_id = ?
            ORDER BY result_time DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { it.toLabResult() }
    }

    fun getResultsForPatient(patientId: Long, requestingAccountId: Long): List<LabResult> {
        if (useRemoteApi) return getResultsForPatient(patientId)
        val roleCode = getRoleCode(requestingAccountId) ?: return emptyList()
        val role = UserRole.entries.firstOrNull { it.code == roleCode } ?: return emptyList()
        val allowed = when (role) {
            UserRole.PATIENT -> getPatientByAccountId(requestingAccountId)?.id == patientId
            UserRole.DOCTOR, UserRole.ADMIN -> hasPermission(requestingAccountId, Permission.VIEW_PATIENT_RECORDS)
        }
        return if (allowed) getResultsForPatient(patientId) else emptyList()
    }

    fun getLabOrdersWithResultsForPatient(
        patientId: Long,
        requestingAccountId: Long
    ): List<LabOrderWithResult> {
        if (useRemoteApi) {
            val response = runBlocking { apiClient!!.fetchJsonObject("/patients/$patientId/lab-orders") }
            val items = response.optJSONArray("items") ?: response.getJSONArray("data")
            return (0 until items.length()).map { items.getJSONObject(it).toLabOrderWithResult() }
        }
        check(canAccessPatient(requestingAccountId, patientId)) { "Không có quyền xem kết quả bệnh nhân." }
        return queryList(
            """
            SELECT o.id AS order_id, o.order_code, o.order_type, o.description, o.status AS order_status,
                   d.full_name AS doctor_name,
                   r.id AS result_id, r.result_code, r.patient_id, r.result_value, r.unit,
                   r.reference_range, r.status AS result_status, r.result_time, r.image_ref, o.encounter_id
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
                    time = cursor.getNullableString("result_time"),
                    imageRef = cursor.getNullableString("image_ref")
                )
            } else null

            LabOrderWithResult(
                orderId = cursor.getLong(cursor.getColumnIndexOrThrow("order_id")),
                orderCode = cursor.getString(cursor.getColumnIndexOrThrow("order_code")),
                orderType = cursor.getString(cursor.getColumnIndexOrThrow("order_type")),
                description = cursor.getString(cursor.getColumnIndexOrThrow("description")),
                orderStatus = cursor.getString(cursor.getColumnIndexOrThrow("order_status")),
                doctorName = cursor.getString(cursor.getColumnIndexOrThrow("doctor_name")),
                result = labResult,
                encounterId = cursor.getNullableLong("encounter_id")
            )
        }
    }

    fun createLabOrder(
        requestingAccountId: Long,
        patientId: Long,
        encounterId: Long,
        orderType: String,
        description: String
    ): Long? {
        val cleanType = orderType.trim()
        val cleanDescription = description.trim()
        if (cleanType.isEmpty() || cleanDescription.isEmpty() || cleanDescription.length > 2000) return null
        if (useRemoteApi) {
            val body = JSONObject().apply {
                put("encounter_id", encounterId)
                put("order_type", cleanType)
                put("description", cleanDescription)
            }
            val resp = runBlocking { apiClient!!.postJsonObject("/patients/$patientId/orders", body) }
            val data = resp.optJSONObject("data") ?: resp
            return data.optLong("id").takeIf { it > 0L }
        }
        if (getPatientForRequest(requestingAccountId, patientId) == null) return null
        if (!hasPermission(requestingAccountId, Permission.MANAGE_APPOINTMENTS)) return null
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return null
        val db = database.writableDatabase
        db.rawQuery(
            "SELECT patient_id, doctor_id FROM encounters WHERE id = ?",
            arrayOf(encounterId.toString())
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            if (cursor.getLong(0) != patientId || cursor.getLong(1) != doctor.id) return null
        }
        val code = newRecordCode("ORD")
        val values = ContentValues().apply {
            put("order_code", code)
            put("encounter_id", encounterId)
            put("patient_id", patientId)
            put("doctor_id", doctor.id)
            put("order_type", cleanType)
            put("description", cleanDescription)
            put("status", "CHO_KET_QUA")
        }
        val insertedId = db.insert("orders", null, values)
        if (insertedId <= 0L) return null
        syncCharges(encounterId)
        insertAuditLog(
            requestingAccountId,
            "CREATE_LAB_ORDER",
            "LAB_ORDER",
            code,
            "Chỉ định $cleanDescription cho BN #$patientId"
        )
        notifyPatient(
            patientId, requestingAccountId, "Có chỉ định ${ClinicLabels.orderType(cleanType).lowercase()} mới",
            "${doctor.fullName} chỉ định: $cleanDescription. Kết quả sẽ hiện trong mục Kết quả.",
            NotificationType.LAB_RESULT
        )
        return insertedId
    }

    /** Trả kết quả cho chỉ định; giá trị số được đối chiếu tự động với khoảng tham chiếu. */
    fun saveLabResult(
        requestingAccountId: Long,
        patientId: Long,
        orderId: Long,
        value: String,
        unit: String? = null,
        referenceRange: String? = null,
        imageRef: String? = null
    ): LabResultOperationResult {
        val cleanValue = value.trim()
        val cleanUnit = unit?.trim()?.ifEmpty { null }
        val cleanReference = referenceRange?.trim()?.ifEmpty { null }
        if (cleanValue.isEmpty()) return LabResultOperationResult.Error("Kết quả không được để trống.")
        if (cleanValue.length > 5000) return LabResultOperationResult.Error("Kết quả tối đa 5000 ký tự.")
        val flag = LabReference.evaluate(cleanValue, cleanReference)
        val status = when (flag) {
            null -> "DA_KET_THUC"
            LabFlag.NORMAL -> "BINH_THUONG"
            else -> "BAT_THUONG"
        }
        if (useRemoteApi) {
            return try {
                val body = JSONObject()
                    .put("result_value", cleanValue)
                    .put("unit", cleanUnit ?: JSONObject.NULL)
                    .put("reference_range", cleanReference ?: JSONObject.NULL)
                    .put("status", status)
                    .put("image_ref", imageRef ?: JSONObject.NULL)
                val response = runBlocking {
                    apiClient!!.postJsonObject("/patients/$patientId/orders/$orderId/results", body)
                }
                LabResultOperationResult.Success((response.optJSONObject("data") ?: response).toLabResult())
            } catch (exception: ApiException) {
                LabResultOperationResult.Error(
                    if (exception is ApiException.ServerException && exception.code == 404) {
                        "Máy chủ đang chạy phiên bản cũ, chưa lưu được kết quả cận lâm sàng."
                    } else {
                        exception.message?.takeIf(String::isNotBlank) ?: "Không gửi được kết quả lên máy chủ."
                    }
                )
            }
        }
        val denied = LabResultOperationResult.Error("Chỉ bác sĩ ra chỉ định mới được trả kết quả.")
        if (!hasPermission(requestingAccountId, Permission.MANAGE_APPOINTMENTS)) return denied
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return denied
        val db = database.writableDatabase
        val order = db.rawQuery(
            "SELECT encounter_id, description, status FROM orders WHERE id = ? AND patient_id = ? AND doctor_id = ?",
            arrayOf(orderId.toString(), patientId.toString(), doctor.id.toString())
        ).use { cursor ->
            if (!cursor.moveToFirst()) return denied
            if (cursor.getString(2) == "DA_HUY") return LabResultOperationResult.Error("Chỉ định này đã bị hủy.")
            cursor.getLong(0) to cursor.getString(1)
        }
        val values = ContentValues().apply {
            put("result_value", cleanValue)
            put("unit", cleanUnit)
            put("reference_range", cleanReference)
            put("status", status)
            put("result_time", currentIsoTimestamp())
            put("image_ref", imageRef)
        }
        db.beginTransaction()
        try {
            val updated = db.update("results", values, "order_id = ?", arrayOf(orderId.toString()))
            if (updated == 0) {
                values.put("result_code", newRecordCode("RES"))
                values.put("order_id", orderId)
                values.put("encounter_id", order.first)
                values.put("patient_id", patientId)
                db.insertOrThrow("results", null, values)
            }
            db.update(
                "orders",
                ContentValues().apply { put("status", "DA_CO_KET_QUA") },
                "id = ?",
                arrayOf(orderId.toString())
            )
            insertAuditLog(
                requestingAccountId, "SAVE_LAB_RESULT", "LAB_ORDER", orderId.toString(),
                "Trả kết quả ${order.second} cho BN #$patientId"
            )
            notifyPatient(
                patientId, requestingAccountId, "Có kết quả: ${order.second}",
                "${doctor.fullName} đã trả kết quả. Mở mục Kết quả để xem chi tiết.",
                NotificationType.LAB_RESULT
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        val saved = queryList(
            """
            SELECT id, result_code, order_id, patient_id, result_value, unit, reference_range, status, result_time, image_ref
            FROM results WHERE order_id = ?
            """.trimIndent(),
            arrayOf(orderId.toString())
        ) { it.toLabResult() }.firstOrNull()
        return saved?.let { LabResultOperationResult.Success(it) }
            ?: LabResultOperationResult.Error("Không đọc lại được kết quả vừa lưu.")
    }

    fun cancelLabOrder(requestingAccountId: Long, orderId: Long): Boolean {
        if (useRemoteApi) throw unsupportedOnline("Hủy chỉ định cận lâm sàng")
        if (!hasPermission(requestingAccountId, Permission.MANAGE_APPOINTMENTS)) return false
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return false
        val db = database.writableDatabase
        val order = db.rawQuery(
            "SELECT patient_id, description FROM orders WHERE id = ? AND doctor_id = ? AND status = 'CHO_KET_QUA'",
            arrayOf(orderId.toString(), doctor.id.toString())
        ).use { if (it.moveToFirst()) it.getLong(0) to it.getString(1) else null } ?: return false
        db.update("orders", ContentValues().apply { put("status", "DA_HUY") }, "id = ?", arrayOf(orderId.toString()))
        db.update(
            "charges", ContentValues().apply { put("status", "DA_HUY") },
            "charge_code = ? AND status = ?", arrayOf("CH-O$orderId", BillingRules.UNPAID)
        )
        insertAuditLog(
            requestingAccountId, "CANCEL_LAB_ORDER", "LAB_ORDER", orderId.toString(),
            "Hủy chỉ định ${order.second} của BN #${order.first}"
        )
        notifyPatient(
            order.first, requestingAccountId, "Đã hủy chỉ định: ${order.second}",
            "${doctor.fullName} đã hủy chỉ định này. Bạn không cần thực hiện nữa.",
            NotificationType.LAB_RESULT
        )
        return true
    }

    /** Phiếu khám đang mở của bác sĩ với bệnh nhân; tạo phiếu nháp nếu chưa có. */
    fun openEncounterId(requestingAccountId: Long, patientId: Long, appointmentId: Long? = null): Long? {
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return null
        val today = LocalDate.now().toString()
        val existing = getEncountersForPatient(patientId).filter { it.doctorId == doctor.id }
        val open = existing.firstOrNull { appointmentId != null && it.appointmentId == appointmentId }
            ?: existing.firstOrNull { it.status == "DRAFT" && (it.appointmentId == null || appointmentId == null) }
            ?: existing.firstOrNull { appointmentId == null && it.time.startsWith(today) }
        if (open != null) return open.id
        return saveEncounter(
            requestingAccountId, patientId, null, appointmentId, "", "", "", null, complete = false
        )?.id
    }

    private fun unsupportedOnline(feature: String) =
        ApiException.ServerException(501, "$feature chưa được máy chủ MedCare hỗ trợ ở chế độ trực tuyến.")

    fun getPrescriptionsForPatient(
        patientId: Long,
        requestingAccountId: Long
    ): List<Prescription> {
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/patients/$patientId/prescriptions") }
            return arr.mapObjects { it.toPrescription() }
        }
        if (!canAccessPatient(requestingAccountId, patientId)) return emptyList()
        return queryList(
            """
            SELECT pr.id, pr.prescription_code, pr.encounter_id, pr.patient_id, pr.doctor_id,
                   pr.medicine, pr.dosage, pr.instructions, d.full_name AS doctor_name,
                   pr.prescribed_at, pr.start_date, pr.duration_days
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
        if (useRemoteApi) {
            // Không nuốt lỗi: hiện "không dị ứng" khi chưa tải được là nguy hiểm cho bệnh nhân.
            val arr = runBlocking { apiClient!!.fetchJsonArray("/patients/$patientId/allergies") }
            return arr.mapObjects { it }
                .filter { it.optString("status", ALLERGY_CONFIRMED) == ALLERGY_CONFIRMED }
                .map { it.toAllergy() }
        }
        if (!canAccessPatient(requestingAccountId, patientId)) return emptyList()
        return queryList(
            """
            SELECT id, patient_id, substance, reaction, severity
            FROM allergies
            WHERE patient_id = ? AND status = ?
            ORDER BY id ASC
            """.trimIndent(),
            arrayOf(patientId.toString(), ALLERGY_CONFIRMED)
        ) { it.toAllergy() }
    }

    fun getChargesForPatient(
        patientId: Long,
        requestingAccountId: Long
    ): List<Charge> {
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/patients/$patientId/charges") }
            return arr.mapObjects { it.toCharge() }
        }
        if (!canAccessPatient(requestingAccountId, patientId)) return emptyList()
        return queryList(
            """
            SELECT id, charge_code, encounter_id, patient_id, description, amount_minor, status,
                   insurance_minor, created_at, paid_at
            FROM charges
            WHERE patient_id = ?
            ORDER BY COALESCE(created_at, '') DESC, id DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ) { it.toCharge() }
    }

    fun getDoctorsList(): List<Doctor> {
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/doctors") }
            return arr.mapObjects { it.toDoctor() }
        }

        return queryList(
            """
            SELECT id, account_id, license_code, full_name, specialty
            FROM doctors
            ORDER BY full_name ASC
            """.trimIndent(),
            emptyArray()
        ) { it.toDoctor() }
    }

    fun getAvailableBookingSlots(doctorId: Long, dateIso: String): List<BookingSlot> {
        check(useRemoteApi)
        val items = runBlocking {
            apiClient!!.fetchJsonArray("/doctors/$doctorId/availability?date=$dateIso")
        }
        return items.mapObjects { item ->
            val start = item.getString("starts_at").substringAfter('T').take(5)
            val end = item.getString("ends_at").substringAfter('T').take(5)
            BookingSlot(
                slotId = item.getLong("id").toString(),
                sessionLabel = if (start < "12:00") "Buổi sáng" else "Buổi chiều",
                timeRange = "$start - $end",
                remainingCapacity = item.getInt("remaining"),
                maxCapacity = item.getInt("capacity")
            )
        }
    }

    fun createDoctorAvailability(startsAt: String, endsAt: String, capacity: Int) {
        check(useRemoteApi) { "Tạo giờ khám chỉ khả dụng khi kết nối máy chủ." }
        val body = JSONObject().apply {
            put("starts_at", startsAt)
            put("ends_at", endsAt)
            put("capacity", capacity)
        }
        runBlocking { apiClient!!.postJsonObject("/doctors/me/availability", body) }
    }

    fun getDoctorByAccountId(accountId: Long): Doctor? {
        if (useRemoteApi) {
            val obj = runBlocking { apiClient!!.fetchJsonObject("/doctors/by-account/$accountId") }
            val data = obj.optJSONObject("data") ?: obj
            return if (data.has("id")) data.toDoctor() else null
        }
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
        reason: String?,
        status: String = "CHO_KHAM",
        useInsurance: Boolean = false,
        xraySuggested: Boolean = false
    ): Appointment? {
        if (useRemoteApi) {
            val body = JSONObject().apply {
                put("doctor_id", doctorId)
                put("appointment_time", appointmentTime)
                put("reason", reason?.takeIf { it.isNotBlank() } ?: "Khám theo yêu cầu")
                put("use_insurance", useInsurance)
                put("xray_suggested", xraySuggested)
            }
            val resp = runBlocking { apiClient!!.postJsonObject("/appointments", body) }
            val data = resp.optJSONObject("data") ?: resp
            return data.toAppointment()
        }
        val patient = getPatientByAccountId(requestingAccountId) ?: return null
        val db = database.writableDatabase
        val code = newRecordCode("APT")
        val insertedId = db.insert(
            "appointments",
            null,
            ContentValues().apply {
                put("appointment_code", code)
                put("patient_id", patient.id)
                put("doctor_id", doctorId)
                put("appointment_time", appointmentTime)
                put("status", status)
                put("reason", reason?.takeIf { it.isNotBlank() } ?: "Khám theo yêu cầu")
                put("room_name", ClinicSchedule.roomFor(doctorId))
                put("use_insurance", if (useInsurance) 1 else 0)
                put("xray_suggested", if (xraySuggested) 1 else 0)
            }
        )
        if (insertedId <= 0L) return null
        notifyDoctor(
            doctorId, requestingAccountId, "Lịch khám mới",
            "${patient.fullName} đặt lịch ${ClinicSchedule.formatDateTime(appointmentTime)} ($code).",
            NotificationType.APPOINTMENT
        )
        insertAuditLog(
            accountId = requestingAccountId,
            action = "BOOK_APPOINTMENT",
            entityType = "APPOINTMENT",
            entityId = code,
            details = "Đặt lịch khám $code lúc ${ClinicSchedule.formatDateTime(appointmentTime)}"
        )
        return Appointment(
            id = insertedId,
            code = code,
            patientId = patient.id,
            doctorId = doctorId,
            time = appointmentTime,
            status = status,
            reason = reason,
            useInsurance = useInsurance,
            xraySuggested = xraySuggested
        )
    }

    fun getPatientOverviewsForDoctor(requestingAccountId: Long): List<PatientRecordOverview> {
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/doctors/patients/overviews") }
            return arr.mapObjects { obj ->
                PatientRecordOverview(
                    patient = obj.getJSONObject("patient").toPatient(),
                    allergies = obj.optJSONArray("allergies")?.mapObjects { it.toAllergy() } ?: emptyList(),
                    latestAppointment = obj.optJSONObject("latest_appointment")?.toAppointment(),
                    latestEncounter = obj.optJSONObject("latest_encounter")?.toEncounter()
                )
            }
        }
        if (!hasPermission(requestingAccountId, Permission.VIEW_PATIENT_RECORDS)) return emptyList()
        val patients = queryList(
            """
            SELECT id, account_id, medical_record_code, full_name,
                   identity_card, date_of_birth, gender, phone, address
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
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/doctors/appointments") }
            return arr.mapObjects { it.toAppointmentDetails() }
        }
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
        notes: String,
        symptoms: String = "",
        vitalSigns: String = "",
        status: String = "COMPLETED",
        encounterType: EncounterType = EncounterType.OUTPATIENT
    ): Encounter? {
        val normalizedStatus = if (status.uppercase() == "DRAFT") "DRAFT" else "COMPLETED"
        if (useRemoteApi) {
            val body = JSONObject().apply {
                put("diagnosis", diagnosis.trim())
                put("notes", notes.trim())
                put("symptoms", symptoms.trim())
                put("vital_signs", vitalSigns.trim())
                put("status", normalizedStatus)
                put("encounter_type", encounterType.code)
            }
            val resp = runBlocking { apiClient!!.postJsonObject("/patients/$patientId/encounters", body) }
            val data = resp.optJSONObject("data") ?: resp
            return data.toEncounter()
        }
        val cleanDiagnosis = diagnosis.trim()
        if ((normalizedStatus == "COMPLETED" && cleanDiagnosis.isEmpty()) ||
            notes.length > 5000 ||
            symptoms.length > 5000 ||
            vitalSigns.length > 1000
        ) return null
        if (getPatientForRequest(requestingAccountId, patientId) == null) return null
        if (!hasPermission(requestingAccountId, Permission.MANAGE_PRESCRIPTIONS)) return null
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return null
        val db = database.writableDatabase
        val code = newRecordCode("ENC")
        val nowIso = currentIsoTimestamp()
        var insertedId = -1L
        db.beginTransaction()
        try {
            insertedId = db.insert(
                "encounters",
                null,
                ContentValues().apply {
                    put("encounter_code", code)
                    put("patient_id", patientId)
                    put("doctor_id", doctor.id)
                    put("encounter_time", nowIso)
                    put("diagnosis", cleanDiagnosis)
                    put("notes", notes.trim())
                    put("encounter_type", encounterType.code)
                    put("symptoms", symptoms.trim().ifBlank { null })
                    put("vital_signs", vitalSigns.trim().ifBlank { null })
                    put("status", normalizedStatus)
                    if (normalizedStatus == "COMPLETED") put("completed_at", nowIso)
                    put("updated_at", nowIso)
                }
            )
            if (insertedId > 0L) {
                insertEncounterHistory(
                    encounterId = insertedId,
                    accountId = requestingAccountId,
                    changeType = normalizedStatus,
                    previousValue = null,
                    newValue = "diagnosis=$cleanDiagnosis",
                    createdAt = nowIso
                )
                db.setTransactionSuccessful()
            }
        } finally {
            db.endTransaction()
        }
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
            diagnosis = cleanDiagnosis,
            notes = notes.trim(),
            status = normalizedStatus,
            symptoms = symptoms.trim().ifBlank { null },
            vitalSigns = vitalSigns.trim().ifBlank { null },
            completedAt = if (normalizedStatus == "COMPLETED") nowIso else null,
            updatedAt = nowIso,
            encounterType = encounterType
        )
    }

    /**
     * Lưu phiếu khám từ màn hình bác sĩ: tiếp tục phiếu nháp nếu có, gắn với lịch hẹn và khi hoàn tất
     * thì đóng luôn lịch hẹn, hàng đợi, đồng thời báo cho bệnh nhân.
     */
    fun saveEncounter(
        requestingAccountId: Long,
        patientId: Long,
        encounterId: Long?,
        appointmentId: Long?,
        symptoms: String,
        diagnosis: String,
        notes: String,
        vitals: Vitals?,
        complete: Boolean,
        encounterType: EncounterType? = null
    ): Encounter? {
        val cleanDiagnosis = diagnosis.trim()
        val cleanNotes = notes.trim()
        val cleanSymptoms = symptoms.trim()
        if (complete && cleanDiagnosis.isEmpty()) return null
        if (cleanDiagnosis.length > 2000 || cleanNotes.length > 5000 || cleanSymptoms.length > 5000) return null
        if (useRemoteApi) {
            val body = JSONObject().apply {
                encounterId?.let { put("encounter_id", it) }
                appointmentId?.let { put("appointment_id", it) }
                put("diagnosis", cleanDiagnosis)
                put("notes", cleanNotes)
                put("symptoms", cleanSymptoms)
                put("vital_signs", vitals?.toJson()?.toString().orEmpty())
                put("status", if (complete) "COMPLETED" else "DRAFT")
                put("encounter_type", (encounterType ?: EncounterType.OUTPATIENT).code)
            }
            val resp = runBlocking { apiClient!!.postJsonObject("/patients/$patientId/encounters", body) }
            return (resp.optJSONObject("data") ?: resp).toEncounter()
        }
        if (getPatientForRequest(requestingAccountId, patientId) == null) return null
        if (!hasPermission(requestingAccountId, Permission.MANAGE_PRESCRIPTIONS)) return null
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return null
        val db = database.writableDatabase
        val nowIso = currentIsoTimestamp()
        val savedId: Long
        db.beginTransaction()
        try {
            val linkedAppointment = appointmentId?.takeIf { id ->
                db.rawQuery(
                    "SELECT 1 FROM appointments WHERE id = ? AND patient_id = ? AND doctor_id = ? AND status != 'DA_HUY'",
                    arrayOf(id.toString(), patientId.toString(), doctor.id.toString())
                ).use { it.moveToFirst() }
            }
            val existing = encounterId?.let { id ->
                db.rawQuery(
                    "SELECT status, appointment_id FROM encounters WHERE id = ? AND patient_id = ? AND doctor_id = ?",
                    arrayOf(id.toString(), patientId.toString(), doctor.id.toString())
                ).use {
                    if (!it.moveToFirst()) return null
                    it.getString(0) to (if (it.isNull(1)) null else it.getLong(1))
                }
            }
            val appointmentAlreadyUsed = linkedAppointment != null && db.rawQuery(
                "SELECT 1 FROM encounters WHERE appointment_id = ? AND id != ?",
                arrayOf(linkedAppointment.toString(), (encounterId ?: -1L).toString())
            ).use { it.moveToFirst() }
            val wasCompleted = existing?.first == "COMPLETED"
            val status = if (complete || wasCompleted) "COMPLETED" else "DRAFT"
            val values = ContentValues().apply {
                put("diagnosis", cleanDiagnosis.ifBlank { null })
                put("notes", cleanNotes.ifBlank { null })
                put("symptoms", cleanSymptoms.ifBlank { null })
                put("status", status)
                encounterType?.let { put("encounter_type", it.code) }
                put("updated_at", nowIso)
                if (complete && !wasCompleted) put("completed_at", nowIso)
                if (linkedAppointment != null && existing?.second == null && !appointmentAlreadyUsed) {
                    put("appointment_id", linkedAppointment)
                }
                vitals?.let { putVitals(it) }
            }
            savedId = if (existing != null) {
                if (db.update("encounters", values, "id = ?", arrayOf(encounterId.toString())) != 1) return null
                encounterId!!
            } else {
                values.put("encounter_code", newRecordCode("ENC"))
                values.put("patient_id", patientId)
                values.put("doctor_id", doctor.id)
                values.put("encounter_time", nowIso)
                db.insertOrThrow("encounters", null, values)
            }
            insertEncounterHistory(
                savedId, requestingAccountId, if (wasCompleted) "AMENDED" else status, existing?.first,
                "diagnosis=$cleanDiagnosis", nowIso
            )
            insertAuditLog(
                requestingAccountId, if (complete) "COMPLETE_ENCOUNTER" else "SAVE_ENCOUNTER_DRAFT",
                "ENCOUNTER", savedId.toString(),
                if (complete) "Hoàn tất phiếu khám BN #$patientId" else "Lưu nháp phiếu khám BN #$patientId"
            )
            if (complete) {
                val visit = existing?.second ?: linkedAppointment
                if (visit != null) {
                    db.update(
                        "appointments",
                        ContentValues().apply {
                            put("status", AppointmentStatus.COMPLETED)
                            putNull("absent_until")
                        },
                        "id = ? AND status IN ('DA_CHECK_IN', 'DANG_KHAM')",
                        arrayOf(visit.toString())
                    )
                }
                syncCharges(savedId)
                if (!wasCompleted) finalizePrescriptions(savedId, patientId, requestingAccountId, nowIso)
                notifyPatient(
                    patientId, requestingAccountId,
                    if (wasCompleted) "Phiếu khám được cập nhật" else "Đã có kết luận khám",
                    "${doctor.fullName}: $cleanDiagnosis.${if (cleanNotes.isNotEmpty()) " Dặn dò: $cleanNotes" else ""}",
                    NotificationType.ENCOUNTER
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return getEncountersForPatient(patientId, requestingAccountId).firstOrNull { it.id == savedId }
    }

    /** Chốt đơn lúc hoàn tất khám: thuốc nào chưa có ngày thì lấy ngày giờ hoàn tất, rồi báo bệnh nhân cả đơn. */
    private fun finalizePrescriptions(encounterId: Long, patientId: Long, accountId: Long, nowIso: String) {
        val db = database.writableDatabase
        val id = arrayOf(encounterId.toString())
        db.execSQL(
            """
            UPDATE prescriptions SET prescribed_at = COALESCE(prescribed_at, ?), start_date = COALESCE(start_date, ?)
            WHERE encounter_id = ?
            """.trimIndent(),
            arrayOf<Any>(nowIso, nowIso.take(10), encounterId)
        )
        val names = queryList("SELECT medicine FROM prescriptions WHERE encounter_id = ? ORDER BY id", id) { it.getString(0) }
        if (names.isEmpty()) return
        notifyPatient(
            patientId, accountId, "Đơn thuốc ${ClinicSchedule.formatDateTime(nowIso.take(16))}",
            "Gồm ${names.size} thuốc: ${names.joinToString(", ")}. Xem liều và số ngày uống ở mục Đơn thuốc.",
            NotificationType.PRESCRIPTION
        )
    }

    /**
     * Tạo viện phí cho phiếu khám đã hoàn tất: tiền khám (nếu có lịch hẹn) và từng chỉ định chưa hủy.
     * Mã khoản cố định theo phiếu và chỉ định nên gọi lại nhiều lần không bị nhân đôi.
     */
    private fun syncCharges(encounterId: Long) {
        val db = database.writableDatabase
        val visit = db.rawQuery(
            """
            SELECT e.patient_id, e.encounter_time, e.appointment_id, COALESCE(a.use_insurance, 0)
            FROM encounters e LEFT JOIN appointments a ON a.id = e.appointment_id
            WHERE e.id = ? AND e.status = 'COMPLETED'
            """.trimIndent(),
            arrayOf(encounterId.toString())
        ).use { if (it.moveToFirst()) listOf(it.getString(0), it.getString(1), it.getString(2), it.getString(3)) else null }
            ?: return
        val patientId = requireNotNull(visit[0]).toLong()
        val card = queryList(
            "SELECT card_number, valid_from, valid_until, registered_facility FROM health_insurance WHERE patient_id = ?",
            arrayOf(patientId.toString())
        ) { HealthInsurance(it.getString(0), it.getString(1), it.getString(2), it.getString(3)) }.firstOrNull()
        val day = ClinicSchedule.parse(visit[1]?.take(16))?.date ?: LocalDate.now()
        val coverage = BillingRules.coverage(visit[3] == "1", card, day)
        fun addCharge(code: String, description: String, amount: Int) {
            val split = BillingRules.split(amount, coverage)
            db.insertWithOnConflict(
                "charges", null,
                ContentValues().apply {
                    put("charge_code", code)
                    put("encounter_id", encounterId)
                    put("patient_id", patientId)
                    put("description", description)
                    put("amount_minor", split.total)
                    put("insurance_minor", split.insurance)
                    put("status", BillingRules.UNPAID)
                    put("created_at", currentIsoTimestamp())
                },
                android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE
            )
        }
        if (visit[2] != null) addCharge("CH-E$encounterId", "Tiền khám", ClinicSchedule.EXAM_FEE_VND)
        queryList(
            "SELECT id, order_type, description FROM orders WHERE encounter_id = ? AND status != 'DA_HUY'",
            arrayOf(encounterId.toString())
        ) { Triple(it.getLong(0), it.getString(1), it.getString(2)) }
            .forEach { (id, type, name) -> addCharge("CH-O$id", name, BillingRules.orderPrice(type, name)) }
    }

    fun getChargesForAdmin(requestingAccountId: Long): List<Charge> {
        if (useRemoteApi) {
            return runBlocking { apiClient!!.fetchJsonArray("/admin/charges") }.mapObjects { it.toCharge() }
        }
        if (!hasPermission(requestingAccountId, Permission.MANAGE_CHARGES)) return emptyList()
        return queryList(
            """
            SELECT c.id, c.charge_code, c.encounter_id, c.patient_id, c.description, c.amount_minor, c.status,
                   c.insurance_minor, c.created_at, c.paid_at, p.full_name AS patient_name
            FROM charges c JOIN patients p ON p.id = c.patient_id
            ORDER BY COALESCE(c.created_at, '') DESC, c.id DESC
            """.trimIndent(),
            emptyArray()
        ) { it.toCharge() }
    }

    /** Quầy thu ngân xác nhận đã thu; mỗi khoản chỉ ghi nhận một lần. */
    fun markChargePaid(requestingAccountId: Long, chargeId: Long): Boolean {
        if (useRemoteApi) {
            runBlocking { apiClient!!.putJsonObject("/admin/charges/$chargeId/pay", JSONObject()) }
            return true
        }
        if (!hasPermission(requestingAccountId, Permission.MANAGE_CHARGES)) return false
        val charge = getChargesForAdmin(requestingAccountId).firstOrNull { it.id == chargeId } ?: return false
        val updated = database.writableDatabase.update(
            "charges",
            ContentValues().apply {
                put("status", BillingRules.PAID)
                put("paid_at", currentIsoTimestamp())
            },
            "id = ? AND status = ?", arrayOf(chargeId.toString(), BillingRules.UNPAID)
        )
        if (updated != 1) return false
        insertAuditLog(requestingAccountId, "CONFIRM_PAYMENT", "CHARGE", charge.code, "Xác nhận thu ${ClinicLabels.money(charge.patientMinor)}")
        notifyPatient(
            charge.patientId, requestingAccountId, "Đã thanh toán: ${charge.description}",
            "Bạn trả ${ClinicLabels.money(charge.patientMinor)}, BHYT trả ${ClinicLabels.money(charge.insuranceMinor)}.",
            NotificationType.CHARGE
        )
        return true
    }

    fun saveEncounterDraft(
        requestingAccountId: Long,
        patientId: Long,
        symptoms: String,
        diagnosis: String,
        notes: String,
        vitalSigns: String,
        encounterType: EncounterType = EncounterType.OUTPATIENT
    ): Encounter? {
        if (useRemoteApi) {
            val body = JSONObject().apply {
                put("status", "DRAFT")
                put("symptoms", symptoms.trim())
                put("diagnosis", diagnosis.trim())
                put("notes", notes.trim())
                put("vital_signs", vitalSigns.trim())
                put("encounter_type", encounterType.code)
            }
            val resp = runBlocking { apiClient!!.postJsonObject("/patients/$patientId/encounters/draft", body) }
            val data = resp.optJSONObject("data") ?: resp
            return data.toEncounter()
        }
        if (getPatientForRequest(requestingAccountId, patientId) == null) return null
        if (!hasPermission(requestingAccountId, Permission.MANAGE_PRESCRIPTIONS)) return null
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return null
        val parsedVitals = parseVitals(vitalSigns)
        val nowIso = currentIsoTimestamp()
        val code = newRecordCode("ENC")
        val db = database.writableDatabase
        val insertedId = db.insert(
            "encounters",
            null,
            ContentValues().apply {
                put("encounter_code", code)
                put("patient_id", patientId)
                put("doctor_id", doctor.id)
                put("encounter_time", nowIso)
                put("diagnosis", diagnosis.trim().ifBlank { null })
                put("notes", notes.trim().ifBlank { null })
                put("status", "DRAFT")
                put("encounter_type", encounterType.code)
                put("symptoms", symptoms.trim().ifBlank { null })
                put("vital_signs", vitalSigns.trim().ifBlank { null })
                parsedVitals?.let { putVitals(it) }
                put("updated_at", nowIso)
            }
        )
        if (insertedId <= 0L) return null
        insertEncounterHistory(insertedId, requestingAccountId, "DRAFT", null, "draft saved", nowIso)
        insertAuditLog(requestingAccountId, "SAVE_ENCOUNTER_DRAFT", "ENCOUNTER", code, "Lưu nháp phiếu khám BN #$patientId")
        return Encounter(
            id = insertedId,
            code = code,
            appointmentId = null,
            patientId = patientId,
            doctorId = doctor.id,
            time = nowIso,
            diagnosis = diagnosis.trim().ifBlank { null },
            notes = notes.trim().ifBlank { null },
            status = "DRAFT",
            symptoms = symptoms.trim().ifBlank { null },
            vitalSigns = vitalSigns.trim().ifBlank { null },
            updatedAt = nowIso,
            vitals = parsedVitals,
            encounterType = encounterType
        )
    }

    fun completeEncounter(
        requestingAccountId: Long,
        encounterId: Long,
        patientId: Long,
        diagnosis: String,
        notes: String,
        symptoms: String,
        vitalSigns: String
    ): Encounter? {
        val cleanDiagnosis = diagnosis.trim()
        if (cleanDiagnosis.isEmpty()) return null
        if (getPatientForRequest(requestingAccountId, patientId) == null) return null
        if (!hasPermission(requestingAccountId, Permission.MANAGE_PRESCRIPTIONS)) return null
        val nowIso = currentIsoTimestamp()
        val db = database.writableDatabase
        db.beginTransaction()
        val success = try {
            val existing = db.rawQuery(
                "SELECT patient_id, doctor_id, status FROM encounters WHERE id = ?",
                arrayOf(encounterId.toString())
            ).use { cursor ->
                if (!cursor.moveToFirst()) null
                else Triple(
                    cursor.getLong(0),
                    cursor.getLong(1),
                    cursor.getString(2)
                )
            } ?: return null
            val doctor = getDoctorByAccountId(requestingAccountId) ?: return null
            if (existing.first != patientId || existing.second != doctor.id) return null
            if (existing.third == "COMPLETED") return null
            val values = ContentValues().apply {
                put("diagnosis", cleanDiagnosis)
                put("notes", notes.trim())
                put("symptoms", symptoms.trim())
                put("vital_signs", vitalSigns.trim())
                put("status", "COMPLETED")
                put("completed_at", nowIso)
                put("updated_at", nowIso)
            }
            val updated = db.update("encounters", values, "id = ? AND status != 'COMPLETED'", arrayOf(encounterId.toString()))
            if (updated == 1) {
                insertEncounterHistory(encounterId, requestingAccountId, "COMPLETED", "DRAFT", "diagnosis=$cleanDiagnosis", nowIso)
                db.setTransactionSuccessful()
            }
            updated == 1
        } finally {
            db.endTransaction()
        }
        if (!success) return null
        insertAuditLog(requestingAccountId, "COMPLETE_ENCOUNTER", "ENCOUNTER", encounterId.toString(), "Hoàn tất phiếu khám BN #$patientId")
        return getEncountersForPatient(patientId, requestingAccountId).firstOrNull { it.id == encounterId }
    }

    fun createPrescription(
        requestingAccountId: Long,
        patientId: Long,
        medicine: String,
        dosage: String,
        instructions: String,
        appointmentId: Long? = null,
        acceptedWarning: String? = null,
        startDate: LocalDate = LocalDate.now(),
        durationDays: Int? = PrescriptionSchedule.parseDays(dosage, instructions)
    ): Prescription? {
        if (durationDays != null && durationDays !in 1..365) return null
        val prescribedAt = currentIsoTimestamp()
        val cleanMedicine = medicine.trim()
        val cleanDosage = dosage.trim()
        val cleanInstructions = instructions.trim()
        if (cleanMedicine.isEmpty() || cleanMedicine.length > 300 || cleanDosage.length > 300 || cleanInstructions.length > 2000) return null
        if (useRemoteApi) {
            val body = JSONObject().apply {
                put("medicine", cleanMedicine)
                put("dosage", cleanDosage)
                put("instructions", cleanInstructions)
                put("start_date", startDate.toString())
                put("duration_days", durationDays ?: JSONObject.NULL)
                appointmentId?.let { put("appointment_id", it) }
            }
            val resp = runBlocking { apiClient!!.postJsonObject("/patients/$patientId/prescriptions", body) }
            val data = resp.optJSONObject("data") ?: resp
            return data.toPrescription()
        }
        if (getPatientForRequest(requestingAccountId, patientId) == null) return null
        if (!hasPermission(requestingAccountId, Permission.MANAGE_PRESCRIPTIONS)) return null
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return null
        val encounterId = openEncounterId(requestingAccountId, patientId, appointmentId) ?: return null
        val db = database.writableDatabase
        val code = newRecordCode("RX")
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
                put("prescribed_at", prescribedAt)
                put("start_date", startDate.toString())
                put("duration_days", durationDays)
            }
        )
        if (insertedId <= 0L) return null
        insertAuditLog(
            accountId = requestingAccountId,
            action = "CREATE_PRESCRIPTION",
            entityType = "PRESCRIPTION",
            entityId = code,
            details = "Kê đơn $medicine cho BN #$patientId" +
                acceptedWarning?.let { " — bác sĩ đã xác nhận: $it" }.orEmpty()
        )
        notifyPatient(
            patientId, requestingAccountId, "Đơn thuốc mới: $cleanMedicine",
            listOf(cleanDosage, cleanInstructions).filter { it.isNotEmpty() }.joinToString(". ")
                .ifEmpty { "Dùng theo hướng dẫn của ${doctor.fullName}." },
            NotificationType.PRESCRIPTION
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
            doctorName = doctor.fullName,
            prescribedAt = prescribedAt,
            startDate = startDate.toString(),
            durationDays = durationDays
        )
    }

    fun updatePrescription(
        requestingAccountId: Long,
        prescriptionId: Long,
        patientId: Long,
        medicine: String,
        dosage: String,
        instructions: String,
        startDate: LocalDate? = null,
        durationDays: Int? = PrescriptionSchedule.parseDays(dosage, instructions)
    ): Prescription? {
        if (durationDays != null && durationDays !in 1..365) return null
        val cleanMedicine = medicine.trim()
        val cleanDosage = dosage.trim()
        val cleanInstructions = instructions.trim()
        if (cleanMedicine.isEmpty() || cleanMedicine.length > 300 || cleanDosage.length > 300 || cleanInstructions.length > 2000) return null
        if (useRemoteApi) {
            val body = JSONObject().apply {
                put("patient_id", patientId)
                put("medicine", cleanMedicine)
                put("dosage", cleanDosage)
                put("instructions", cleanInstructions)
                startDate?.let { put("start_date", it.toString()) }
                put("duration_days", durationDays ?: JSONObject.NULL)
            }
            val resp = runBlocking { apiClient!!.putJsonObject("/prescriptions/$prescriptionId", body) }
            val data = resp.optJSONObject("data") ?: resp
            return data.toPrescription()
        }
        if (getPatientForRequest(requestingAccountId, patientId) == null) return null
        if (!hasPermission(requestingAccountId, Permission.MANAGE_PRESCRIPTIONS)) return null
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return null
        val db = database.writableDatabase
        val existing = db.rawQuery(
            """
            SELECT pr.encounter_id, pr.patient_id, pr.doctor_id, pr.prescription_code,
                   pr.medicine, pr.dosage, pr.instructions
            FROM prescriptions pr
            WHERE pr.id = ?
            """.trimIndent(),
            arrayOf(prescriptionId.toString())
        ).use { cursor ->
            if (!cursor.moveToFirst()) null
            else arrayOf(
                cursor.getLong(0).toString(),
                cursor.getLong(1).toString(),
                cursor.getLong(2).toString(),
                cursor.getString(3),
                cursor.getString(4),
                cursor.getNullableString("dosage").orEmpty(),
                cursor.getNullableString("instructions").orEmpty()
            )
        } ?: return null
        if (existing[1].toLong() != patientId || existing[2].toLong() != doctor.id) return null
        val values = ContentValues().apply {
            put("medicine", cleanMedicine)
            put("dosage", cleanDosage)
            put("instructions", cleanInstructions)
            startDate?.let { put("start_date", it.toString()) }
            put("duration_days", durationDays)
        }
        val updated = db.update("prescriptions", values, "id = ? AND patient_id = ? AND doctor_id = ?", arrayOf(prescriptionId.toString(), patientId.toString(), doctor.id.toString()))
        if (updated != 1) return null
        insertAuditLog(
            requestingAccountId,
            "UPDATE_PRESCRIPTION",
            "PRESCRIPTION",
            existing[3],
            "Cập nhật đơn thuốc cho BN #$patientId: ${existing[4]} -> $cleanMedicine"
        )
        notifyPatient(
            patientId, requestingAccountId, "Đơn thuốc thay đổi: $cleanMedicine",
            listOf(cleanDosage, cleanInstructions).filter { it.isNotEmpty() }.joinToString(". ")
                .ifEmpty { "Xem lại đơn thuốc trước khi dùng." },
            NotificationType.PRESCRIPTION
        )
        return getPrescriptionsForPatient(patientId, requestingAccountId).firstOrNull { it.id == prescriptionId }
    }

    fun deletePrescription(
        requestingAccountId: Long,
        prescriptionId: Long,
        patientId: Long
    ): Boolean {
        if (useRemoteApi) {
            runBlocking {
                apiClient!!.deleteJsonObject("/prescriptions/$prescriptionId")
            }
            return true
        }
        if (getPatientForRequest(requestingAccountId, patientId) == null) return false
        if (!hasPermission(requestingAccountId, Permission.MANAGE_PRESCRIPTIONS)) return false
        val doctor = getDoctorByAccountId(requestingAccountId) ?: return false
        val db = database.writableDatabase
        val existing = db.rawQuery(
            "SELECT prescription_code, medicine FROM prescriptions WHERE id = ? AND patient_id = ? AND doctor_id = ?",
            arrayOf(prescriptionId.toString(), patientId.toString(), doctor.id.toString())
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else cursor.getString(0) to cursor.getString(1)
        } ?: return false
        val deleted = db.delete(
            "prescriptions",
            "id = ? AND patient_id = ? AND doctor_id = ?",
            arrayOf(prescriptionId.toString(), patientId.toString(), doctor.id.toString())
        )
        if (deleted != 1) return false
        insertAuditLog(
            requestingAccountId,
            "DELETE_PRESCRIPTION",
            "PRESCRIPTION",
            existing.first,
            "Xóa thuốc ${existing.second} khỏi đơn của BN #$patientId"
        )
        db.delete("medication_reminders", "prescription_id = ?", arrayOf(prescriptionId.toString()))
        notifyPatient(
            patientId, requestingAccountId, "Ngừng thuốc: ${existing.second}",
            "${doctor.fullName} đã bỏ thuốc này khỏi đơn của bạn.",
            NotificationType.PRESCRIPTION
        )
        return true
    }

    fun getAllAccountsForAdmin(requestingAccountId: Long): List<AccountSummary> {
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/admin/accounts") }
            return arr.mapObjects { it.toAccountSummary() }
        }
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
        if (useRemoteApi) {
            val body = JSONObject().apply { put("active", active) }
            runBlocking { apiClient!!.postJsonObject("/admin/accounts/$targetAccountId/status", body) }
            return true
        }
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

    fun provisionAccount(
        requestingAccountId: Long,
        request: AccountProvisionRequest
    ): AccountProvisionResult {
        val username = request.username.trim()
        val identifier = request.identifier.trim()
        val password = request.password
        val displayName = request.displayName.trim()
        val profileCode = request.profileCode?.trim().orEmpty()
        val specialty = request.specialty?.trim().orEmpty()

        ProfileValidation.validateAccountProvision(
            displayName = displayName,
            username = username,
            identifier = identifier,
            password = password,
            roleCode = request.role.code,
            profileCode = profileCode,
            specialty = specialty
        )?.let { return AccountProvisionResult.Error(it) }

        if (useRemoteApi) {
            return runCatching {
                val body = JSONObject().apply {
                    put("username", username)
                    put("identifier", identifier)
                    put("password", password)
                    put("role", request.role.code)
                    put("display_name", displayName)
                    if (profileCode.isNotBlank()) put("profile_code", profileCode)
                    if (specialty.isNotBlank()) put("specialty", specialty)
                }
                val response = runBlocking {
                    apiClient!!.postJsonObject("/admin/accounts", body)
                }
                val data = response.optJSONObject("data") ?: response
                AccountProvisionResult.Success(data.toAccountSummary())
            }.getOrElse { error ->
                val reason = when {
                    error is ApiException.ServerException && error.code >= 500 ->
                        "Máy chủ gặp lỗi nội bộ (HTTP ${error.code}). Vui lòng thử lại sau."
                    error is ApiException -> error.message
                    else -> null
                }
                AccountProvisionResult.Error(
                    reason?.takeIf { it.isNotBlank() }?.let { "Không thể cấp tài khoản: $it" }
                        ?: "Không thể cấp tài khoản trên máy chủ. Vui lòng kiểm tra dữ liệu và thử lại."
                )
            }
        }

        if (!hasPermission(requestingAccountId, Permission.MANAGE_ACCOUNTS)) {
            return AccountProvisionResult.Error("Bạn không có quyền cấp tài khoản.")
        }

        val db = database.writableDatabase
        db.beginTransaction()
        try {
            val roleId = db.rawQuery(
                "SELECT id FROM roles WHERE code = ?",
                arrayOf(request.role.code)
            ).use { cursor ->
                if (!cursor.moveToFirst()) {
                    return AccountProvisionResult.Error("Vai trò tài khoản không hợp lệ.")
                }
                cursor.getLong(0)
            }

            val accountId = db.insertOrThrow(
                "accounts",
                null,
                ContentValues().apply {
                    put("role_id", roleId)
                    put("username", username)
                    put("identifier", identifier)
                    val salt = MedCareDatabase.newSalt()
                    put("password_salt", salt)
                    put("password_hash", MedCareDatabase.sha256WithSalt(password, salt))
                    put("active", 1)
                }
            )

            when (request.role) {
                UserRole.PATIENT -> {
                    val medicalRecordCode = profileCode.ifBlank { "MR-$identifier" }
                    db.insertOrThrow(
                        "patients",
                        null,
                        ContentValues().apply {
                            put("account_id", accountId)
                            put("medical_record_code", medicalRecordCode)
                            put("full_name", displayName)
                        }
                    )
                }
                UserRole.DOCTOR -> {
                    db.insertOrThrow(
                        "doctors",
                        null,
                        ContentValues().apply {
                            put("account_id", accountId)
                            put("license_code", profileCode)
                            put("full_name", displayName)
                            put("specialty", specialty)
                        }
                    )
                }
                UserRole.ADMIN -> Unit
            }

            insertAuditLog(
                accountId = requestingAccountId,
                action = "CREATE_ACCOUNT",
                entityType = "ACCOUNT",
                entityId = accountId.toString(),
                details = "Cấp tài khoản ${request.role.label}: $identifier"
            )
            db.setTransactionSuccessful()

            val account = getAccountSummary(accountId)
                ?: return AccountProvisionResult.Error("Đã tạo tài khoản nhưng không thể tải lại thông tin tài khoản.")
            return AccountProvisionResult.Success(account)
        } catch (exception: Exception) {
            return AccountProvisionResult.Error(
                when {
                    exception.message?.contains("UNIQUE", ignoreCase = true) == true ->
                        "Tên đăng nhập, mã định danh hoặc mã hồ sơ đã tồn tại."
                    else -> "Không thể tạo tài khoản. Vui lòng kiểm tra dữ liệu và thử lại."
                }
            )
        } finally {
            db.endTransaction()
        }
    }

    fun getAuditLogsForAdmin(requestingAccountId: Long): List<AuditLogEntry> {
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/admin/audit-logs") }
            return arr.mapObjects { it.toAuditLogEntry() }
        }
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

    fun getAuditLogsForAdmin(
        requestingAccountId: Long,
        accountId: Long? = null,
        from: String? = null,
        to: String? = null,
        action: String? = null
    ): List<AuditLogEntry> {
        if (useRemoteApi) {
            val params = mutableListOf<String>()
            accountId?.let { params += "account_id=$it" }
            from?.takeIf { it.isNotBlank() }?.let {
                params += "from=${URLEncoder.encode(it, Charsets.UTF_8.name())}"
            }
            to?.takeIf { it.isNotBlank() }?.let {
                params += "to=${URLEncoder.encode(it, Charsets.UTF_8.name())}"
            }
            action?.takeIf { it.isNotBlank() }?.let {
                params += "action=${URLEncoder.encode(it, Charsets.UTF_8.name())}"
            }
            val path = buildString {
                append("/admin/audit-logs")
                if (params.isNotEmpty()) append("?").append(params.joinToString("&"))
            }
            val arr = runBlocking { apiClient!!.fetchJsonArray(path) }
            return arr.mapObjects { it.toAuditLogEntry() }
        }
        if (!hasPermission(requestingAccountId, Permission.VIEW_AUDIT_LOG)) return emptyList()
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        accountId?.let {
            clauses += "l.account_id = ?"
            args += it.toString()
        }
        from?.takeIf { it.isNotBlank() }?.let {
            clauses += "l.created_at >= ?"
            args += it
        }
        to?.takeIf { it.isNotBlank() }?.let {
            clauses += "l.created_at <= ?"
            args += it
        }
        action?.takeIf { it.isNotBlank() }?.let {
            clauses += "l.action LIKE ?"
            args += "%$it%"
        }
        val where = if (clauses.isEmpty()) "" else "WHERE ${clauses.joinToString(" AND ")}"
        return queryList(
            """
            SELECT l.id, l.account_id,
                   COALESCE(p.full_name, d.full_name, a.identifier, 'Hệ thống') AS actor_name,
                   l.action, l.entity_type, l.entity_id, l.details, l.created_at
            FROM audit_logs l
            LEFT JOIN accounts a ON a.id = l.account_id
            LEFT JOIN patients p ON p.account_id = a.id
            LEFT JOIN doctors d ON d.account_id = a.id
            $where
            ORDER BY l.id DESC
            """.trimIndent(),
            args.toTypedArray()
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

    fun getAccountSessionsForAdmin(
        requestingAccountId: Long,
        targetAccountId: Long
    ): List<AccountSession> {
        if (!useRemoteApi) {
            return if (hasPermission(requestingAccountId, Permission.MANAGE_ACCOUNTS)) emptyList() else emptyList()
        }
        val arr = runBlocking {
            apiClient!!.fetchJsonArray("/admin/accounts/$targetAccountId/sessions")
        }
        return arr.mapObjects { it.toAccountSession() }
    }

    fun revokeAccountSessionForAdmin(
        requestingAccountId: Long,
        targetAccountId: Long,
        sessionId: String
    ): Boolean {
        if (sessionId.isBlank()) return false
        if (!useRemoteApi) {
            if (!hasPermission(requestingAccountId, Permission.MANAGE_ACCOUNTS)) return false
            insertAuditLog(
                accountId = requestingAccountId,
                action = "REVOKE_SESSION",
                entityType = "SESSION",
                entityId = sessionId,
                details = "Yêu cầu thu hồi phiên $sessionId cho tài khoản #$targetAccountId"
            )
            return false
        }
        val body = JSONObject().apply { put("confirmed", true) }
        val response = runBlocking {
            apiClient!!.postJsonObject(
                "/admin/accounts/$targetAccountId/sessions/$sessionId/revoke",
                body
            )
        }
        val data = response.optJSONObject("data") ?: response
        return data.optBoolean("revoked", false)
    }

    fun getBackupStatusForAdmin(requestingAccountId: Long): BackupStatus? {
        if (!hasPermission(requestingAccountId, Permission.MANAGE_ACCOUNTS)) return null
        if (!useRemoteApi) {
            val latest = localBackups().firstOrNull()
            return BackupStatus(
                verified = latest != null,
                environment = "Trên thiết bị",
                lastBackupAt = latest?.let {
                    java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date(it.lastModified()))
                },
                result = latest?.let { "${it.length() / 1024} KB" }
            )
        }
        val obj = runBlocking { apiClient!!.fetchJsonObject("/admin/backups/status") }
        val data = obj.optJSONObject("data") ?: obj
        return data.toBackupStatus()
    }

    fun runBackupForAdmin(requestingAccountId: Long, confirmed: Boolean): BackupRestoreResult? {
        if (!confirmed || !hasPermission(requestingAccountId, Permission.MANAGE_ACCOUNTS)) return null
        if (!useRemoteApi) return runLocalBackup(requestingAccountId)
        val obj = runBlocking {
            apiClient!!.postJsonObject("/admin/backups/run", JSONObject().put("confirmed", true))
        }
        val data = obj.optJSONObject("data") ?: obj
        return data.toBackupRestoreResult()
    }

    fun testRestoreForAdmin(requestingAccountId: Long, confirmed: Boolean): BackupRestoreResult? {
        if (!confirmed || !hasPermission(requestingAccountId, Permission.MANAGE_ACCOUNTS)) return null
        if (!useRemoteApi) return checkLocalBackup(requestingAccountId)
        val body = JSONObject().apply {
            put("confirmed", true)
            put("environment", "test")
        }
        val obj = runBlocking { apiClient!!.postJsonObject("/admin/backups/test-restore", body) }
        val data = obj.optJSONObject("data") ?: obj
        return data.toBackupRestoreResult()
    }

    /** Thư mục no_backup không bị Android tải lên đám mây, phù hợp với dữ liệu bệnh án. */
    private fun backupDirectory(): File =
        File(File(database.readableDatabase.path).parentFile?.parentFile, "no_backup/medcare-backups")

    private fun localBackups(): List<File> =
        backupDirectory().listFiles { file -> file.name.endsWith(".db") }.orEmpty().sortedByDescending { it.lastModified() }

    private fun runLocalBackup(requestingAccountId: Long): BackupRestoreResult {
        val db = database.writableDatabase
        return try {
            val target = File(backupDirectory().apply { mkdirs() }, "medcare-${System.currentTimeMillis()}.db")
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            db.beginTransaction() // giữ khóa ghi để bản chép không dở dang
            try {
                File(db.path).copyTo(target, overwrite = true)
            } finally {
                db.endTransaction()
            }
            localBackups().drop(3).forEach { it.delete() }
            audit(requestingAccountId, "RUN_BACKUP", "BACKUP", target.name, "Sao lưu dữ liệu trên thiết bị")
            BackupRestoreResult(true, "Trên thiết bị", "Đã sao lưu ${target.length() / 1024} KB vào bộ nhớ riêng của ứng dụng.")
        } catch (error: java.io.IOException) {
            android.util.Log.e("MedCareRepository", "Backup failed", error)
            BackupRestoreResult(false, "Trên thiết bị", "Không sao lưu được. Kiểm tra dung lượng trống rồi thử lại.")
        }
    }

    private fun checkLocalBackup(requestingAccountId: Long): BackupRestoreResult {
        val latest = localBackups().firstOrNull()
            ?: return BackupRestoreResult(false, "Trên thiết bị", "Chưa có bản sao lưu nào. Hãy sao lưu trước.")
        val copy = File(latest.parentFile, "check.tmp")
        return try {
            latest.copyTo(copy, overwrite = true)
            val patients = android.database.sqlite.SQLiteDatabase.openDatabase(
                copy.path, null, android.database.sqlite.SQLiteDatabase.OPEN_READWRITE
            ).use { db ->
                val healthy = db.rawQuery("PRAGMA integrity_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
                if (!healthy) null else db.rawQuery("SELECT COUNT(*) FROM patients", null).use { it.moveToFirst(); it.getInt(0) }
            }
            audit(requestingAccountId, "TEST_RESTORE", "BACKUP", latest.name, "Kiểm tra bản sao lưu")
            if (patients == null) BackupRestoreResult(false, "Trên thiết bị", "Bản sao lưu bị hỏng. Hãy sao lưu lại.")
            else BackupRestoreResult(true, "Trên thiết bị", "Bản sao lưu đọc được, có $patients hồ sơ bệnh nhân. Dữ liệu đang dùng không bị thay đổi.")
        } catch (error: Exception) {
            android.util.Log.e("MedCareRepository", "Backup check failed", error)
            BackupRestoreResult(false, "Trên thiết bị", "Không mở được bản sao lưu. Hãy sao lưu lại.")
        } finally {
            android.database.sqlite.SQLiteDatabase.deleteDatabase(copy)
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
            UserRole.DOCTOR, UserRole.ADMIN -> hasPermission(requestingAccountId, Permission.VIEW_PATIENT_RECORDS)
        }
    }

    private fun insertEncounterHistory(
        encounterId: Long,
        accountId: Long,
        changeType: String,
        previousValue: String?,
        newValue: String?,
        createdAt: String
    ) {
        val values = ContentValues().apply {
            put("encounter_id", encounterId)
            put("changed_by_account_id", accountId)
            put("change_type", changeType)
            previousValue?.let { put("previous_value", it) }
            newValue?.let { put("new_value", it) }
            put("created_at", createdAt)
        }
        database.writableDatabase.insert("encounter_history", null, values)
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

    // --- JSON Mappers cho API ---

    private inline fun <T> JSONArray.mapObjects(mapper: (JSONObject) -> T): List<T> {
        val list = ArrayList<T>(length())
        for (i in 0 until length()) {
            optJSONObject(i)?.let { list.add(mapper(it)) }
        }
        return list
    }

    private fun JSONObject.optNullableString(key: String): String? =
        if (isNull(key) || !has(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }

    private fun JSONObject.toPatient() = Patient(
        id = getLong("id"),
        accountId = if (isNull("account_id") || !has("account_id")) null else optLong("account_id"),
        medicalRecordCode = optString("medical_record_code", ""),
        identityCard = optNullableString("identity_card"),
        fullName = optString("full_name", ""),
        dateOfBirth = optNullableString("date_of_birth"),
        gender = optNullableString("gender"),
        phone = optNullableString("phone"),
        address = optNullableString("address")
    )

    private fun JSONObject.toDoctor() = Doctor(
        id = getLong("id"),
        accountId = optLong("account_id", 0L),
        licenseCode = optString("license_code", ""),
        fullName = optString("full_name", ""),
        specialty = optNullableString("specialty")
    )

    private fun JSONObject.toAllergy() = Allergy(
        id = getLong("id"),
        patientId = optLong("patient_id", 0L),
        substance = optString("substance", ""),
        reaction = optNullableString("reaction"),
        severity = optString("severity", "Trung bình")
    )

    private fun JSONObject.toAppointment() = Appointment(
        id = getLong("id"),
        code = optString("appointment_code", optString("code", "")),
        patientId = optLong("patient_id", 0L),
        doctorId = optLong("doctor_id", 0L),
        time = optString("appointment_time", optString("time", "")),
        status = optString("status", "CHO_KHAM"),
        reason = optNullableString("reason"),
        queueNumber = if (isNull("queue_number") || !has("queue_number")) null else optInt("queue_number"),
        roomName = optNullableString("room_name"),
        checkedInAt = optNullableString("checked_in_at"),
        useInsurance = optBoolean("use_insurance", false),
        xraySuggested = optBoolean("xray_suggested", false),
        absentUntil = optLong("absent_until", 0L).takeIf { it > 0L },
        queueOrder = optDouble("queue_order").takeUnless { it.isNaN() },
        skipCount = optInt("skip_count", 0)
    )

    private fun JSONObject.toAppointmentDetails() = AppointmentDetails(
        appointment = (optJSONObject("appointment") ?: this).toAppointment(),
        patientName = optString("patient_name", ""),
        doctorName = optString("doctor_name", ""),
        doctorSpecialty = optNullableString("doctor_specialty")
    )

    private fun JSONObject.toEncounter(): Encounter {
        val vitalSigns = optNullableString("vital_signs") ?: optNullableString("vitalSigns")
        return Encounter(
            id = getLong("id"),
            code = optString("encounter_code", optString("code", "")),
            appointmentId = if (isNull("appointment_id") || !has("appointment_id")) null else optLong("appointment_id"),
            patientId = optLong("patient_id", 0L),
            doctorId = optLong("doctor_id", 0L),
            time = optString("encounter_time", optString("time", "")),
            diagnosis = optNullableString("diagnosis"),
            notes = optNullableString("notes"),
            status = optString("status", "DRAFT"),
            symptoms = optNullableString("symptoms"),
            vitalSigns = vitalSigns,
            completedAt = optNullableString("completed_at"),
            updatedAt = optNullableString("updated_at"),
            vitals = parseVitals(vitalSigns),
            encounterType = EncounterType.fromCode(
                optNullableString("visit_type") ?: optNullableString("encounter_type")
            )
        )
    }

    private fun JSONObject.toPrescription() = Prescription(
        id = getLong("id"),
        code = optString("prescription_code", optString("code", "")),
        encounterId = optLong("encounter_id", 0L),
        patientId = optLong("patient_id", 0L),
        doctorId = optLong("doctor_id", 0L),
        medicine = optString("medicine", ""),
        dosage = optNullableString("dosage"),
        instructions = optNullableString("instructions"),
        doctorName = optNullableString("doctor_name"),
        prescribedAt = optNullableString("prescribed_at"),
        startDate = optNullableString("start_date"),
        durationDays = optInt("duration_days", 0).takeIf { it > 0 }
    )

    private fun JSONObject.toLabResult() = LabResult(
        id = getLong("id"),
        code = optString("result_code", optString("code", "")),
        orderId = optLong("order_id", 0L),
        patientId = optLong("patient_id", 0L),
        value = optNullableString("result_value") ?: optNullableString("value"),
        unit = optNullableString("unit"),
        referenceRange = optNullableString("reference_range"),
        status = optString("status", ""),
        time = optNullableString("result_time") ?: optNullableString("time"),
        imageRef = optNullableString("image_ref")
    )

    private fun JSONObject.toLabOrderWithResult() = LabOrderWithResult(
        orderId = optLong("order_id", optLong("id", 0L)),
        orderCode = optString("order_code", ""),
        orderType = optString("order_type", "XET_NGHIEM"),
        description = optString("description", ""),
        orderStatus = optString("order_status", optString("status", "")),
        doctorName = optString("doctor_name", ""),
        result = optJSONObject("result")?.toLabResult(),
        encounterId = optLong("encounter_id", 0L).takeIf { it > 0L }
    )

    private fun JSONObject.toCharge() = Charge(
        id = getLong("id"),
        code = optString("charge_code", optString("code", "")),
        encounterId = if (isNull("encounter_id") || !has("encounter_id")) null else optLong("encounter_id"),
        patientId = optLong("patient_id", 0L),
        description = optString("description", ""),
        amountMinor = optInt("amount_minor", 0),
        status = optString("status", "CHUA_THANH_TOAN"),
        insuranceMinor = optInt("insurance_minor", 0),
        createdAt = optNullableString("created_at"),
        paidAt = optNullableString("paid_at"),
        patientName = optNullableString("patient_name")
    )

    private fun JSONObject.toAccountSummary() = AccountSummary(
        accountId = optLong("account_id", optLong("id", 0L)),
        username = optString("username", ""),
        identifier = optString("identifier", ""),
        roleCode = optString("role_code", "PATIENT"),
        roleName = optString("role_name", "Bệnh nhân"),
        displayName = optString("display_name", optString("username", "")),
        active = optBoolean("active", optInt("active", 1) == 1)
    )

    private fun JSONObject.toPatientAccountOption() = PatientAccountOption(
        accountId = getLong("account_id"),
        username = optString("username", ""),
        displayName = optString("display_name", optString("username", "")),
        patient = optJSONObject("patient")
            ?.takeIf { it.has("id") && !it.isNull("id") }
            ?.toPatient()
    )

    private fun JSONObject.toAuditLogEntry() = AuditLogEntry(
        id = getLong("id"),
        accountId = if (isNull("account_id") || !has("account_id")) null else optLong("account_id"),
        actorName = optNullableString("actor_name"),
        action = optString("action", ""),
        entityType = optString("entity_type", ""),
        entityId = optNullableString("entity_id"),
        details = optNullableString("details"),
        createdAt = optString("created_at", "")
    )

    private fun JSONObject.toAccountSession() = AccountSession(
        sessionId = optString("session_id", optString("id", "")),
        accountId = optLong("account_id", 0L),
        deviceName = optNullableString("device_name"),
        ipAddress = optNullableString("ip_address"),
        createdAt = optNullableString("created_at"),
        expiresAt = optNullableString("expires_at"),
        active = optBoolean("active", true)
    )

    private fun JSONObject.toBackupStatus() = BackupStatus(
        verified = optBoolean("verified", false),
        environment = optNullableString("environment"),
        lastBackupAt = optNullableString("last_backup_at"),
        result = optNullableString("result")
    )

    private fun JSONObject.toBackupRestoreResult() = BackupRestoreResult(
        success = optBoolean("success", false),
        environment = optNullableString("environment"),
        message = optString("message", "")
    )

    // --- SQLite Cursor Mappers cho Demo / Test ---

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

    private fun Cursor.toEncounter(): Encounter {
        val vitalSigns = getNullableString("vital_signs")
        return Encounter(
            id = getLong(getColumnIndexOrThrow("id")),
            code = getString(getColumnIndexOrThrow("encounter_code")),
            appointmentId = getNullableLong("appointment_id"),
            patientId = getLong(getColumnIndexOrThrow("patient_id")),
            doctorId = getLong(getColumnIndexOrThrow("doctor_id")),
            time = getString(getColumnIndexOrThrow("encounter_time")),
            diagnosis = getNullableString("diagnosis"),
            notes = getNullableString("notes"),
            status = getNullableString("status") ?: "DRAFT",
            symptoms = getNullableString("symptoms"),
            vitalSigns = vitalSigns,
            completedAt = getNullableString("completed_at"),
            updatedAt = getNullableString("updated_at"),
            vitals = parseVitals(vitalSigns),
            encounterType = EncounterType.fromCode(getNullableString("encounter_type"))
        )
    }

    private fun Cursor.toPrescription() = Prescription(
        id = getLong(getColumnIndexOrThrow("id")),
        code = getString(getColumnIndexOrThrow("prescription_code")),
        encounterId = getLong(getColumnIndexOrThrow("encounter_id")),
        patientId = getLong(getColumnIndexOrThrow("patient_id")),
        doctorId = getLong(getColumnIndexOrThrow("doctor_id")),
        medicine = getString(getColumnIndexOrThrow("medicine")),
        dosage = getNullableString("dosage"),
        instructions = getNullableString("instructions"),
        doctorName = getNullableString("doctor_name"),
        prescribedAt = getNullableString("prescribed_at"),
        startDate = getNullableString("start_date"),
        durationDays = getNullableLong("duration_days")?.toInt()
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
        time = getNullableString("result_time"),
        imageRef = getNullableString("image_ref")
    )

    private fun Cursor.toCharge() = Charge(
        id = getLong(getColumnIndexOrThrow("id")),
        code = getString(getColumnIndexOrThrow("charge_code")),
        encounterId = getNullableLong("encounter_id"),
        patientId = getLong(getColumnIndexOrThrow("patient_id")),
        description = getString(getColumnIndexOrThrow("description")),
        amountMinor = getInt(getColumnIndexOrThrow("amount_minor")),
        status = getString(getColumnIndexOrThrow("status")),
        insuranceMinor = getInt(getColumnIndexOrThrow("insurance_minor")),
        createdAt = getNullableString("created_at"),
        paidAt = getNullableString("paid_at"),
        patientName = getColumnIndex("patient_name").takeIf { it >= 0 }?.let(::getString)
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

    fun searchPatients(
        query: String,
        requestingAccountId: Long,
        encounterType: EncounterType? = null
    ): List<Patient> {
        val canManage = canManagePatients(requestingAccountId)
        val isPatientUser = hasPermission(requestingAccountId, Permission.VIEW_OWN_PATIENT_DATA)

        if (!canManage && !isPatientUser) {
            return emptyList()
        }

        val trimmedQuery = query.trim()
        if (useRemoteApi) {
            if (encounterType == null) {
                val encodedQuery = URLEncoder.encode(trimmedQuery, StandardCharsets.UTF_8.name())
                return runBlocking {
                    apiClient!!.fetchJsonArray("/doctors/patients/search?q=$encodedQuery")
                }.mapObjects { it.toPatient() }
            }
            val overviews = getPatientOverviewsForDoctor(requestingAccountId)
            return overviews
                .filter { overview ->
                    val patient = overview.patient
                    val matchesQuery = trimmedQuery.isBlank() ||
                        patient.medicalRecordCode.contains(trimmedQuery, ignoreCase = true) ||
                        patient.identityCard.orEmpty().contains(trimmedQuery, ignoreCase = true) ||
                        patient.fullName.contains(trimmedQuery, ignoreCase = true) ||
                        patient.phone.orEmpty().contains(trimmedQuery, ignoreCase = true)
                    val matchesEncounterType = overview.latestEncounter?.encounterType == encounterType ||
                        encounterType == EncounterType.OUTPATIENT
                    matchesQuery && matchesEncounterType
                }
                .map { it.patient }
        }
        val db = database.readableDatabase
        val conditions = mutableListOf<String>()
        val args = mutableListOf<String>()
        encounterType?.let {
            conditions += """
                EXISTS (
                    SELECT 1
                    FROM encounters e
                    WHERE e.patient_id = p.id AND e.encounter_type = ?
                )
            """.trimIndent()
            args += it.code
        }
        if (trimmedQuery.isNotEmpty()) {
            conditions += """
                (
                    p.medical_record_code LIKE ?
                    OR p.identity_card LIKE ?
                    OR p.full_name LIKE ?
                    OR p.phone LIKE ?
                )
            """.trimIndent()
            val pattern = "%$trimmedQuery%"
            args.addAll(listOf(pattern, pattern, pattern, pattern))
        }
        val whereClause = conditions.takeIf { it.isNotEmpty() }
            ?.joinToString(separator = " AND ", prefix = "WHERE ")
            .orEmpty()
        val sql = """
            SELECT p.id, p.account_id, p.medical_record_code, p.full_name,
                   p.identity_card, p.date_of_birth, p.gender, p.phone, p.address
            FROM patients p
            $whereClause
            ORDER BY p.full_name ASC
        """.trimIndent()

        val list = mutableListOf<Patient>()
        db.rawQuery(sql, args.toTypedArray()).use { cursor ->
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

    fun getPatientAccountOptionsForDoctor(requestingAccountId: Long): List<PatientAccountOption> {
        if (useRemoteApi) {
            val arr = runBlocking { apiClient!!.fetchJsonArray("/doctors/patient-accounts") }
            return arr.mapObjects { it.toPatientAccountOption() }
        }
        if (!canManagePatients(requestingAccountId)) return emptyList()

        return queryList(
            """
            SELECT a.id AS user_account_id, a.username,
                   COALESCE(p.full_name, a.username) AS display_name,
                   p.id AS patient_id, p.account_id, p.medical_record_code,
                   p.full_name, p.identity_card, p.date_of_birth, p.gender,
                   p.phone, p.address
            FROM accounts a
            JOIN roles r ON r.id = a.role_id
            LEFT JOIN patients p ON p.account_id = a.id
            WHERE r.code = 'PATIENT' AND a.active = 1
            ORDER BY display_name ASC
            """.trimIndent(),
            emptyArray()
        ) { cursor ->
            val accountId = cursor.getLong(cursor.getColumnIndexOrThrow("user_account_id"))
            val patient = cursor.getNullableLong("patient_id")?.let { patientId ->
                Patient(
                    id = patientId,
                    accountId = accountId,
                    medicalRecordCode = cursor.getString(cursor.getColumnIndexOrThrow("medical_record_code")),
                    fullName = cursor.getString(cursor.getColumnIndexOrThrow("full_name")),
                    identityCard = cursor.getNullableString("identity_card"),
                    dateOfBirth = cursor.getNullableString("date_of_birth"),
                    gender = cursor.getNullableString("gender"),
                    phone = cursor.getNullableString("phone"),
                    address = cursor.getNullableString("address")
                )
            }
            PatientAccountOption(
                accountId = accountId,
                username = cursor.getString(cursor.getColumnIndexOrThrow("username")),
                displayName = cursor.getString(cursor.getColumnIndexOrThrow("display_name")),
                patient = patient
            )
        }
    }

    fun createPatientForAccount(
        requestingAccountId: Long,
        patientAccountId: Long,
        fullName: String,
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
        val trimmedCard = identityCard?.trim()?.ifEmpty { null }
        val trimmedDob = dateOfBirth?.trim()?.ifEmpty { null }
        val trimmedGender = gender?.trim()?.ifEmpty { null }
        val trimmedPhone = phone?.trim()?.ifEmpty { null }
        val trimmedAddress = address?.trim()?.ifEmpty { null }
        ProfileValidation.validatePatientProfile(
            fullName = trimmedName,
            identityCard = trimmedCard,
            dateOfBirth = trimmedDob,
            gender = trimmedGender,
            phone = trimmedPhone,
            address = trimmedAddress
        )?.let { return PatientOperationResult.Error(it) }
        val normalizedDob = trimmedDob?.let { ProfileValidation.toIsoDate(it) }

        if (useRemoteApi) {
            val body = JSONObject().apply {
                put("full_name", trimmedName)
                put("identity_card", trimmedCard)
                put("date_of_birth", normalizedDob)
                put("gender", trimmedGender)
                put("phone", trimmedPhone)
                put("address", trimmedAddress)
            }
            return try {
                val response = runBlocking {
                    apiClient!!.postJsonObject(
                        "/doctors/patient-accounts/$patientAccountId/profile",
                        body
                    )
                }
                val data = response.optJSONObject("data") ?: response
                PatientOperationResult.Success(data.toPatient())
            } catch (exception: ApiException) {
                PatientOperationResult.Error(exception.message ?: "Không thể liên kết hồ sơ với tài khoản.")
            }
        }

        val db = database.writableDatabase
        val accountExists = db.rawQuery(
            """
            SELECT a.id
            FROM accounts a
            JOIN roles r ON r.id = a.role_id
            WHERE a.id = ? AND a.active = 1 AND r.code = 'PATIENT'
            """.trimIndent(),
            arrayOf(patientAccountId.toString())
        ).use { it.moveToFirst() }
        if (!accountExists) {
            return PatientOperationResult.Error("Không tìm thấy tài khoản bệnh nhân đang hoạt động.")
        }

        val existingPatient = queryList(
            """
            SELECT id, account_id, medical_record_code, full_name,
                   identity_card, date_of_birth, gender, phone, address
            FROM patients
            WHERE account_id = ?
            """.trimIndent(),
            arrayOf(patientAccountId.toString())
        ) { it.toPatient() }.firstOrNull()
        if (existingPatient != null) {
            return PatientOperationResult.Success(existingPatient)
        }

        if (trimmedCard != null) {
            val cardExists = db.rawQuery(
                "SELECT 1 FROM patients WHERE identity_card = ? LIMIT 1",
                arrayOf(trimmedCard)
            ).use { it.moveToFirst() }
            if (cardExists) {
                return PatientOperationResult.Error("Số CCCD đã tồn tại trên hệ thống.")
            }
        }

        val medicalRecordCode = "MR-${java.util.UUID.randomUUID().toString().take(8).uppercase(Locale.ROOT)}"
        val values = ContentValues().apply {
            put("account_id", patientAccountId)
            put("medical_record_code", medicalRecordCode)
            put("full_name", trimmedName)
            trimmedCard?.let { put("identity_card", it) }
            normalizedDob?.let { put("date_of_birth", it) }
            trimmedGender?.let { put("gender", it) }
            trimmedPhone?.let { put("phone", it) }
            trimmedAddress?.let { put("address", it) }
        }
        val patientId = db.insert("patients", null, values)
        if (patientId == -1L) {
            return PatientOperationResult.Error("Không thể liên kết hồ sơ với tài khoản bệnh nhân.")
        }

        return PatientOperationResult.Success(
            Patient(
                id = patientId,
                accountId = patientAccountId,
                medicalRecordCode = medicalRecordCode,
                fullName = trimmedName,
                identityCard = trimmedCard,
                dateOfBirth = normalizedDob,
                gender = trimmedGender,
                phone = trimmedPhone,
                address = trimmedAddress
            )
        )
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
        if (useRemoteApi) {
            return PatientOperationResult.Error("Máy chủ chưa hỗ trợ tạo hồ sơ từ ứng dụng. Hãy cấp tài khoản bệnh nhân ở trang Quản trị.")
        }

        val trimmedName = fullName.trim()
        val trimmedCode = medicalRecordCode?.trim()?.ifEmpty { null }
        val trimmedCard = identityCard?.trim()?.ifEmpty { null }
        val trimmedDob = dateOfBirth?.trim()?.ifEmpty { null }
        val trimmedGender = gender?.trim()?.ifEmpty { null }
        val trimmedPhone = phone?.trim()?.ifEmpty { null }
        val trimmedAddress = address?.trim()?.ifEmpty { null }

        ProfileValidation.validatePatientProfile(
            fullName = trimmedName,
            identityCard = trimmedCard,
            dateOfBirth = trimmedDob,
            gender = trimmedGender,
            phone = trimmedPhone,
            medicalRecordCode = trimmedCode,
            address = trimmedAddress
        )?.let { return PatientOperationResult.Error(it) }
        val normalizedDob = trimmedDob?.let { ProfileValidation.toIsoDate(it) }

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

        val finalCode = trimmedCode ?: run {
            newRecordCode("BN")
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
            normalizedDob?.let { put("date_of_birth", it) }
            trimmedGender?.let { put("gender", it) }
            trimmedPhone?.let { put("phone", it) }
            trimmedAddress?.let { put("address", it) }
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
            dateOfBirth = normalizedDob,
            gender = trimmedGender,
            phone = trimmedPhone,
            address = trimmedAddress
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
        val canManage = canManagePatients(requestingAccountId)
        if (!canManage && getPatientByAccountId(requestingAccountId)?.id != patientId) {
            return PatientOperationResult.Error("Tài khoản không có quyền cập nhật hồ sơ bệnh nhân")
        }

        val existing = getPatientForRequest(requestingAccountId, patientId)
            ?: return PatientOperationResult.Error("Không tìm thấy hồ sơ bệnh nhân cần cập nhật")

        val trimmedName = fullName.trim()
        val trimmedCard = identityCard?.trim()?.ifEmpty { null }
        val trimmedDob = dateOfBirth?.trim()?.ifEmpty { null }
        val trimmedGender = gender?.trim()?.ifEmpty { null }
        val trimmedPhone = phone?.trim()?.ifEmpty { null }
        val trimmedAddress = address?.trim()?.ifEmpty { null }

        ProfileValidation.validatePatientProfile(
            fullName = trimmedName,
            identityCard = trimmedCard,
            dateOfBirth = trimmedDob,
            gender = trimmedGender,
            phone = trimmedPhone,
            address = trimmedAddress
        )?.let { return PatientOperationResult.Error(it) }
        val normalizedDob = trimmedDob?.let { ProfileValidation.toIsoDate(it) }

        if (useRemoteApi) {
            val body = JSONObject().apply {
                put("full_name", trimmedName)
                put("identity_card", trimmedCard ?: JSONObject.NULL)
                put("date_of_birth", normalizedDob ?: JSONObject.NULL)
                put("gender", trimmedGender ?: JSONObject.NULL)
                put("phone", trimmedPhone ?: JSONObject.NULL)
                put("address", trimmedAddress ?: JSONObject.NULL)
            }
            val response = runBlocking {
                apiClient!!.putJsonObject("/patients/$patientId", body)
            }
            val data = response.optJSONObject("data") ?: response
            return if (data.has("id")) {
                PatientOperationResult.Success(data.toPatient())
            } else {
                PatientOperationResult.Error("Cập nhật thất bại")
            }
        }

        val db = database.writableDatabase

        if (trimmedCard != null && trimmedCard != existing.identityCard) {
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
            put("date_of_birth", normalizedDob)
            put("gender", trimmedGender)
            put("phone", trimmedPhone)
            put("address", trimmedAddress)
        }

        val rows = db.update("patients", cv, "id = ?", arrayOf(patientId.toString()))
        if (rows == 0) {
            return PatientOperationResult.Error("Cập nhật thất bại")
        }

        val updated = existing.copy(
            fullName = trimmedName,
            identityCard = trimmedCard,
            dateOfBirth = normalizedDob,
            gender = trimmedGender,
            phone = trimmedPhone,
            address = trimmedAddress
        )

        return PatientOperationResult.Success(updated)
    }

    fun findPotentialDuplicates(requestingAccountId: Long): List<DuplicatePatientGroup> {
        if (useRemoteApi) return emptyList()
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
        if (useRemoteApi) {
            return MergePatientResult.Error("Máy chủ chưa hỗ trợ gộp hồ sơ từ ứng dụng.")
        }

        val primary = getPatientForRequest(requestingAccountId, primaryPatientId)
            ?: return MergePatientResult.Error("Không tìm thấy hồ sơ chính (ID: $primaryPatientId)")
        val duplicate = getPatientForRequest(requestingAccountId, duplicatePatientId)
            ?: return MergePatientResult.Error("Không tìm thấy hồ sơ trùng (ID: $duplicatePatientId)")
        if (primary.accountId != null && duplicate.accountId != null) {
            return MergePatientResult.Error("Cả hai hồ sơ đều có tài khoản đăng nhập. Hãy khóa và tách tài khoản ở trang Quản trị trước khi gộp.")
        }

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
            db.update("doctor_reviews", chgCv, "patient_id = ?", arrayOf(dupIdStr))

            // Dòng "chưa rõ/không có dị ứng" của hồ sơ trùng không được che dị ứng đã xác nhận.
            val placeholder = "patient_id = ? AND status != ? AND IFNULL(source, '') != ?"
            db.delete("allergies", placeholder, arrayOf(dupIdStr, ALLERGY_CONFIRMED, PATIENT_DECLARED))
            val algCv = ContentValues().apply { put("patient_id", primaryPatientId) }
            if (db.update("allergies", algCv, "patient_id = ?", arrayOf(dupIdStr)) > 0) {
                db.delete("allergies", placeholder, arrayOf(priIdStr, ALLERGY_CONFIRMED, PATIENT_DECLARED))
            }

            db.update("relative_profiles", algCv, "patient_id = ?", arrayOf(dupIdStr))
            db.update(
                "relative_profiles",
                ContentValues().apply { put("linked_patient_id", primaryPatientId) },
                "linked_patient_id = ?",
                arrayOf(dupIdStr)
            )
            db.update(
                "relative_profiles",
                ContentValues().apply { put("active", 0) },
                "patient_id = ? AND linked_patient_id = ?",
                arrayOf(priIdStr, priIdStr)
            )
            val primaryHasInsurance = db.rawQuery(
                "SELECT 1 FROM health_insurance WHERE patient_id = ?", arrayOf(priIdStr)
            ).use { it.moveToFirst() }
            if (!primaryHasInsurance) db.update("health_insurance", algCv, "patient_id = ?", arrayOf(dupIdStr))

            db.delete("patients", "id = ?", arrayOf(dupIdStr))

            // Giữ thông tin hồ sơ chính, chỉ điền chỗ còn trống từ hồ sơ trùng.
            val filled = ContentValues().apply {
                if (primary.accountId == null) duplicate.accountId?.let { put("account_id", it) }
                if (primary.identityCard.isNullOrBlank()) duplicate.identityCard?.let { put("identity_card", it) }
                if (primary.dateOfBirth.isNullOrBlank()) duplicate.dateOfBirth?.let { put("date_of_birth", it) }
                if (primary.gender.isNullOrBlank()) duplicate.gender?.let { put("gender", it) }
                if (primary.phone.isNullOrBlank()) duplicate.phone?.let { put("phone", it) }
                if (primary.address.isNullOrBlank()) duplicate.address?.let { put("address", it) }
            }
            if (filled.size() > 0) db.update("patients", filled, "id = ?", arrayOf(priIdStr))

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
        if (trimmedCat != null && !trimmedCat.equals("Tất cả", ignoreCase = true)) {
            val catPattern = when {
                trimmedCat.contains("Kháng sinh", ignoreCase = true) -> "%Kháng sinh%"
                trimmedCat.contains("Giảm đau", ignoreCase = true) || trimmedCat.contains("Hạ sốt", ignoreCase = true) -> "%Giảm đau%"
                trimmedCat.contains("NSAID", ignoreCase = true) || trimmedCat.contains("Kháng viêm", ignoreCase = true) -> "%NSAID%"
                trimmedCat.contains("Tiêu hóa", ignoreCase = true) -> "%Tiêu hóa%"
                trimmedCat.contains("Hô hấp", ignoreCase = true) || trimmedCat.contains("Dị ứng", ignoreCase = true) -> "%Hô hấp%"
                trimmedCat.contains("Vitamin", ignoreCase = true) || trimmedCat.contains("Bổ sung", ignoreCase = true) -> "%vitamin%"
                else -> "%$trimmedCat%"
            }
            clauses.add("category LIKE ?")
            args.add(catPattern)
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
        if (useRemoteApi) {
            // Máy chủ chỉ trả dị ứng đã xác nhận; không được đọc dữ liệu mẫu trên máy cho bệnh nhân thật.
            return getAllergiesForPatient(patientId, requestingAccountId).map {
                PatientAllergy(
                    id = it.id,
                    patientId = patientId,
                    substance = it.substance,
                    reaction = it.reaction,
                    severity = it.severity,
                    status = AllergyStatus.DA_XAC_NHAN_DI_UNG
                )
            }
        }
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
        if (useRemoteApi) {
            return AllergyOperationResult.Error("Máy chủ chưa hỗ trợ ghi nhận dị ứng từ ứng dụng.")
        }

        val trimmedSubstance = substance.trim()
        if (trimmedSubstance.isEmpty()) {
            return AllergyOperationResult.Error("Tên tác nhân dị ứng không được để trống")
        }

        val db = database.writableDatabase
        if (status == AllergyStatus.DA_XAC_NHAN_DI_UNG) {
            val alreadyRecorded = db.rawQuery(
                "SELECT substance FROM allergies WHERE patient_id = ? AND status = ?",
                arrayOf(patientId.toString(), ALLERGY_CONFIRMED)
            ).use { cursor ->
                generateSequence { if (cursor.moveToNext()) cursor.getString(0) else null }
                    .any { it.trim().equals(trimmedSubstance, ignoreCase = true) }
            }
            if (alreadyRecorded) return AllergyOperationResult.Error("Dị ứng $trimmedSubstance đã có trong hồ sơ.")
        }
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
        if (status == AllergyStatus.DA_XAC_NHAN_DI_UNG) {
            // Xóa dòng giữ chỗ và khai báo trùng chất; khai báo khác của bệnh nhân vẫn chờ xác nhận.
            db.delete(
                "allergies",
                "patient_id = ? AND status != ? AND (IFNULL(source, '') != ? OR substance = ? COLLATE NOCASE)",
                arrayOf(patientId.toString(), ALLERGY_CONFIRMED, PATIENT_DECLARED, trimmedSubstance)
            )
        }
        insertAuditLog(
            requestingAccountId, "SAVE_ALLERGY", "ALLERGY", newId.toString(),
            "Ghi nhận dị ứng $trimmedSubstance cho BN #$patientId"
        )
        notifyPatient(
            patientId, requestingAccountId, "Hồ sơ dị ứng được cập nhật",
            "Đã ghi nhận: $trimmedSubstance. Hãy báo thông tin này mỗi khi khám hoặc mua thuốc.",
            NotificationType.ALLERGY
        )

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

    /** Khai báo của bệnh nhân mà bác sĩ chưa xác nhận. */
    fun getPendingAllergyDeclarations(patientId: Long, requestingAccountId: Long): List<PatientAllergy> =
        getPatientAllergies(patientId, requestingAccountId)
            .filter { it.isPendingDeclaration }

    fun submitPatientAllergyDeclaration(
        requestingAccountId: Long,
        patientId: Long,
        substance: String,
        reaction: String? = null
    ): AllergyOperationResult {
        if (useRemoteApi) {
            return AllergyOperationResult.Error("Máy chủ chưa hỗ trợ khai báo dị ứng. Hãy báo trực tiếp cho bác sĩ khi khám.")
        }
        val patient = getPatientByAccountId(requestingAccountId)
        if (patient?.id != patientId) {
            return AllergyOperationResult.Error("Bạn chỉ có thể khai báo dị ứng cho hồ sơ cá nhân")
        }

        val trimmedSubstance = substance.trim()
        if (trimmedSubstance.isEmpty()) {
            return AllergyOperationResult.Error("Tên tác nhân dị ứng không được để trống")
        }
        if (getPatientAllergies(patientId, requestingAccountId).any { it.substance.trim().equals(trimmedSubstance, true) }) {
            return AllergyOperationResult.Error("$trimmedSubstance đã có trong hồ sơ hoặc đang chờ bác sĩ xác nhận.")
        }

        val db = database.writableDatabase
        val cv = ContentValues().apply {
            put("patient_id", patientId)
            put("substance", trimmedSubstance)
            put("reaction", reaction?.trim()?.ifEmpty { null })
            put("severity", "Chưa xác định")
            put("source", PATIENT_DECLARED)
            put("status", AllergyStatus.CHUA_RO_TIEN_SU.code)
        }

        val newId = db.insert("allergies", null, cv)
        if (newId == -1L) {
            return AllergyOperationResult.Error("Không thể gửi khai báo dị ứng")
        }
        insertAuditLog(
            requestingAccountId, "DECLARE_ALLERGY", "ALLERGY", newId.toString(),
            "Bệnh nhân #$patientId khai báo dị ứng $trimmedSubstance"
        )
        db.rawQuery(
            "SELECT DISTINCT doctor_id FROM appointments WHERE patient_id = ? AND status != 'DA_HUY'",
            arrayOf(patientId.toString())
        ).use { cursor -> generateSequence { if (cursor.moveToNext()) cursor.getLong(0) else null }.toList() }
            .forEach { doctorId ->
                notifyDoctor(
                    doctorId, requestingAccountId, "Khai báo dị ứng cần xác nhận",
                    "${patient.fullName} khai báo dị ứng $trimmedSubstance. Mở bệnh án để xác nhận.",
                    NotificationType.ALLERGY
                )
            }

        return AllergyOperationResult.Success(
            PatientAllergy(
                id = newId,
                patientId = patientId,
                substance = trimmedSubstance,
                reaction = reaction?.trim()?.ifEmpty { null },
                severity = "Chưa xác định",
                source = PATIENT_DECLARED,
                status = AllergyStatus.CHUA_RO_TIEN_SU
            )
        )
    }

    fun confirmPatientAllergy(
        requestingAccountId: Long,
        allergyId: Long,
        reaction: String?,
        severity: String
    ): AllergyOperationResult {
        if (!canManagePatients(requestingAccountId)) {
            return AllergyOperationResult.Error("Tài khoản không có quyền xác nhận tiền sử dị ứng")
        }
        if (useRemoteApi) {
            return AllergyOperationResult.Error("Máy chủ chưa hỗ trợ xác nhận dị ứng từ ứng dụng.")
        }

        val db = database.writableDatabase
        var patientId: Long? = null
        var substance: String? = null
        db.rawQuery(
            "SELECT patient_id, substance FROM allergies WHERE id = ?",
            arrayOf(allergyId.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                patientId = cursor.getLong(0)
                substance = cursor.getString(1)
            }
        }
        if (patientId == null || substance == null) {
            return AllergyOperationResult.Error("Không tìm thấy khai báo dị ứng")
        }

        var doctorId: Long? = null
        db.rawQuery(
            "SELECT id FROM doctors WHERE account_id = ?",
            arrayOf(requestingAccountId.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) doctorId = cursor.getLong(0)
        }

        val cv = ContentValues().apply {
            put("reaction", reaction?.trim()?.ifEmpty { null })
            put("severity", severity)
            put("source", "Bệnh nhân khai báo - bác sĩ xác nhận")
            put("status", AllergyStatus.DA_XAC_NHAN_DI_UNG.code)
            doctorId?.let { put("confirmed_by_doctor_id", it) }
        }
        val updated = db.update("allergies", cv, "id = ?", arrayOf(allergyId.toString()))
        if (updated != 1) {
            return AllergyOperationResult.Error("Không thể xác nhận dị ứng")
        }
        insertAuditLog(
            requestingAccountId, "CONFIRM_ALLERGY", "ALLERGY", allergyId.toString(),
            "Xác nhận dị ứng $substance cho BN #$patientId"
        )
        notifyPatient(
            patientId!!, requestingAccountId, "Bác sĩ đã xác nhận dị ứng",
            "Dị ứng $substance đã vào hồ sơ và sẽ được đối chiếu mỗi khi kê đơn.",
            NotificationType.ALLERGY
        )

        return AllergyOperationResult.Success(
            PatientAllergy(
                id = allergyId,
                patientId = patientId!!,
                substance = substance!!,
                reaction = reaction?.trim()?.ifEmpty { null },
                severity = severity,
                source = "Bệnh nhân khai báo - bác sĩ xác nhận",
                status = AllergyStatus.DA_XAC_NHAN_DI_UNG
            )
        )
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

        val ingredient = searchMedicines().firstOrNull { it.name.equals(target, ignoreCase = true) }?.activeIngredient
        val matchedAllergy = confirmedAllergies.firstOrNull { allergy ->
            MedicationSafety.allergyAlerts(
                target, ingredient,
                listOf(Allergy(allergy.id, patientId, allergy.substance, allergy.reaction, allergy.severity))
            ).isNotEmpty()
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
            list += Facility(1L, "FAC-001", "Bệnh viện MedCare Cơ sở 1 - Quận 1", "123 Nguyễn Huệ, Quận 1, TP.HCM", "028 1234 5678")
            list += Facility(2L, "FAC-002", "Bệnh viện MedCare Cơ sở 2 - Thủ Đức", "456 Võ Văn Ngân, TP. Thủ Đức", "028 8765 4321")
        }
        return list
    }

    fun getDepartments(facilityId: Long? = null): List<Department> {
        val sql = if (facilityId == null) {
            "SELECT id, facility_id, dept_code, name, description FROM departments ORDER BY name ASC"
        } else {
            "SELECT id, facility_id, dept_code, name, description FROM departments WHERE facility_id = ? ORDER BY name ASC"
        }
        val args = facilityId?.let { arrayOf(it.toString()) }
        val list = mutableListOf<Department>()
        database.readableDatabase.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) {
                list += Department(
                    id = cursor.getLong(0),
                    facilityId = cursor.getLong(1),
                    code = cursor.getString(2),
                    name = cursor.getString(3),
                    description = cursor.getNullableString("description")
                )
            }
        }
        if (list.isEmpty()) {
            list += Department(1L, 1L, "DEP-001", "Nội Hô hấp", "Khám và điều trị các bệnh lý đường hô hấp")
            list += Department(2L, 1L, "DEP-002", "Tim mạch", "Khám và điều trị các bệnh lý tim mạch, huyết áp")
            list += Department(3L, 1L, "DEP-003", "Nhi khoa", "Khám và chăm sóc sức khỏe trẻ em")
            list += Department(4L, 1L, "DEP-004", "Tai Mũi Họng", "Khám và điều trị tai mũi họng")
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
                list += HealthArticle(
                    id = cursor.getLong(0),
                    title = cursor.getString(1),
                    category = cursor.getString(2),
                    summary = cursor.getString(3),
                    content = cursor.getString(4),
                    author = cursor.getString(5),
                    publishedDate = cursor.getString(6)
                )
            }
        }
        if (list.isEmpty()) {
            list += HealthArticle(1L, "Hướng dẫn phòng ngừa cúm mùa hiệu quả cho cả gia đình", "Sức khỏe thường thức", "Các giải pháp phòng bệnh cúm mùa đơn giản và khoa học.", "Giữ vệ sinh tay, đeo khẩu trang nơi đông người, tiêm vắc xin định kỳ...", "ThS. BS. Nguyễn Văn A", "2026-12-01")
            list += HealthArticle(2L, "Chế độ dinh dưỡng hợp lý cho người bệnh cao huyết áp", "Dinh dưỡng y học", "Những thực phẩm nên ăn và nên tránh để kiểm soát huyết áp.", "Giảm muối trong bữa ăn, tăng cường rau xanh, trái cây và vận động nhẹ nhàng...", "BS CKI. Lê Thu Hà", "2026-12-05")
        }
        return list
    }

    fun getPatientHealthInsurance(patientId: Long, requestingAccountId: Long): HealthInsurance? {
        if (!canAccessPatientProfile(requestingAccountId, patientId)) return null
        if (useRemoteApi) {
            val response = runBlocking {
                apiClient!!.fetchJsonObject("/patients/$patientId/health-insurance")
            }
            val data = response.optJSONObject("data") ?: response
            return if (!data.has("card_number")) null else data.toHealthInsurance()
        }

        database.readableDatabase.rawQuery(
            """
            SELECT card_number, valid_from, valid_until, registered_facility
            FROM health_insurance
            WHERE patient_id = ?
            """.trimIndent(),
            arrayOf(patientId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) {
                HealthInsurance(
                    cardNumber = cursor.getString(0),
                    validFrom = cursor.getNullableString("valid_from"),
                    validUntil = cursor.getNullableString("valid_until"),
                    registeredFacility = cursor.getNullableString("registered_facility")
                )
            } else null
        }
    }

    fun savePatientHealthInsurance(
        patientId: Long,
        requestingAccountId: Long,
        cardNumber: String,
        validFrom: String?,
        validUntil: String?,
        registeredFacility: String?
    ): Boolean {
        val normalizedCardNumber = cardNumber.trim()
        if (normalizedCardNumber.isEmpty() || !canAccessPatientProfile(requestingAccountId, patientId)) {
            return false
        }
        val insurance = HealthInsurance(
            cardNumber = normalizedCardNumber,
            validFrom = validFrom?.trim()?.ifEmpty { null },
            validUntil = validUntil?.trim()?.ifEmpty { null },
            registeredFacility = registeredFacility?.trim()?.ifEmpty { null }
        )
        if (useRemoteApi) {
            runBlocking {
                apiClient!!.putJsonObject(
                    "/patients/$patientId/health-insurance",
                    JSONObject()
                        .put("card_number", insurance.cardNumber)
                        .put("valid_from", insurance.validFrom)
                        .put("valid_until", insurance.validUntil)
                        .put("registered_facility", insurance.registeredFacility)
                )
            }
            return true
        }

        val values = ContentValues().apply {
            put("card_number", insurance.cardNumber)
            insurance.validFrom?.let { put("valid_from", it) } ?: putNull("valid_from")
            insurance.validUntil?.let { put("valid_until", it) } ?: putNull("valid_until")
            insurance.registeredFacility?.let { put("registered_facility", it) }
                ?: putNull("registered_facility")
        }
        return database.writableDatabase.insertWithOnConflict(
            "health_insurance",
            null,
            values.apply { put("patient_id", patientId) },
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
        ) != -1L
    }

    fun resolvePatientIdByMedicalRecordCode(
        requestingAccountId: Long,
        medicalRecordCode: String
    ): Long? {
        val code = medicalRecordCode.trim()
        if (code.isEmpty()) return null
        if (useRemoteApi) {
            val encodedCode = URLEncoder.encode(code, Charsets.UTF_8.name())
            val response = runBlocking {
                apiClient!!.fetchJsonObject("/patients/lookup/by-medical-record-code?code=$encodedCode")
            }
            val data = response.optJSONObject("data") ?: response
            return data.optLong("id").takeIf { it > 0L }
        }

        if (!canManagePatients(requestingAccountId) &&
            !hasPermission(requestingAccountId, Permission.VIEW_OWN_PATIENT_DATA)
        ) {
            return null
        }
        database.readableDatabase.rawQuery(
            "SELECT id FROM patients WHERE medical_record_code = ?",
            arrayOf(code)
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getLong(0) else null
        }
    }

    fun getPatientRelatives(patientId: Long, requestingAccountId: Long): List<RelativeProfile> {
        if (!canAccessPatientProfile(requestingAccountId, patientId)) return emptyList()
        if (useRemoteApi) {
            val relatives = runBlocking {
                apiClient!!.fetchJsonArray("/patients/$patientId/relatives")
            }
            return (0 until relatives.length()).mapNotNull { index ->
                val item = relatives.optJSONObject(index) ?: return@mapNotNull null
                RelativeProfile(
                    id = item.optLong("id"),
                    patientId = item.optLong("patient_id", patientId),
                    fullName = item.optString("full_name"),
                    relationship = item.optString("relationship"),
                    phone = item.optString("phone").takeIf(String::isNotBlank),
                    dateOfBirth = item.optString("date_of_birth").takeIf(String::isNotBlank),
                    gender = item.optString("gender").takeIf(String::isNotBlank),
                    identityCard = item.optString("identity_card").takeIf(String::isNotBlank),
                    linkedPatientId = item.optLong("linked_patient_id").takeIf { it > 0L },
                    linkedPatientMedicalRecordCode = item.optString("linked_patient_medical_record_code")
                        .takeIf(String::isNotBlank)
                )
            }
        }

        val list = mutableListOf<RelativeProfile>()
        database.readableDatabase.rawQuery(
            """
            SELECT r.id, r.patient_id, r.full_name, r.relationship, r.phone, r.date_of_birth,
                   r.gender, r.identity_card, r.linked_patient_id,
                   p.medical_record_code AS linked_patient_medical_record_code
            FROM relative_profiles r
            LEFT JOIN patients p ON p.id = r.linked_patient_id
            WHERE r.patient_id = ? AND r.active = 1
            ORDER BY r.id DESC
            """.trimIndent(),
            arrayOf(patientId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list += RelativeProfile(
                    id = cursor.getLong(0),
                    patientId = cursor.getLong(1),
                    fullName = cursor.getString(2),
                    relationship = cursor.getString(3),
                    phone = cursor.getNullableString("phone"),
                    dateOfBirth = cursor.getNullableString("date_of_birth"),
                    gender = cursor.getNullableString("gender"),
                    identityCard = cursor.getNullableString("identity_card"),
                    linkedPatientId = cursor.getNullableLong("linked_patient_id"),
                    linkedPatientMedicalRecordCode = cursor.getNullableString("linked_patient_medical_record_code")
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
        identityCard: String? = null,
        linkedPatientId: Long? = null
    ): Boolean {
        if (!canAccessPatientProfile(requestingAccountId, patientId) ||
            relationship.isBlank() ||
            (!useRemoteApi && fullName.isBlank()) ||
            (useRemoteApi && (linkedPatientId == null || linkedPatientId <= 0L))
        ) {
            return false
        }
        if (useRemoteApi) {
            runBlocking {
                apiClient!!.postJsonObject(
                    "/patients/$patientId/relatives",
                    JSONObject()
                        .put("linked_patient_id", linkedPatientId)
                        .put("relationship", relationship.trim())
                )
            }
            return true
        }
        val values = ContentValues().apply {
            put("patient_id", patientId)
            put("full_name", fullName.trim())
            put("relationship", relationship.trim())
            put("active", 1)
            linkedPatientId?.let { put("linked_patient_id", it) }
            phone?.trim()?.takeIf(String::isNotEmpty)?.let { put("phone", it) }
            dateOfBirth?.trim()?.takeIf(String::isNotEmpty)?.let { put("date_of_birth", it) }
            gender?.trim()?.takeIf(String::isNotEmpty)?.let { put("gender", it) }
            identityCard?.trim()?.takeIf(String::isNotEmpty)?.let { put("identity_card", it) }
        }
        return database.writableDatabase.insert("relative_profiles", null, values) != -1L
    }

    fun updateRelativeProfile(
        requestingAccountId: Long,
        relative: RelativeProfile
    ): Boolean {
        if (!canAccessPatientProfile(requestingAccountId, relative.patientId) ||
            relative.relationship.isBlank() ||
            (!useRemoteApi && relative.fullName.isBlank()) ||
            (useRemoteApi && (relative.linkedPatientId == null || relative.linkedPatientId <= 0L))
        ) {
            return false
        }
        if (useRemoteApi) {
            runBlocking {
                apiClient!!.putJsonObject(
                    "/patients/${relative.patientId}/relatives/${relative.id}",
                    JSONObject()
                        .put("linked_patient_id", relative.linkedPatientId)
                        .put("relationship", relative.relationship.trim())
                )
            }
            return true
        }
        val contentValues = ContentValues().apply {
            put("full_name", relative.fullName.trim())
            put("relationship", relative.relationship.trim())
            relative.phone?.trim()?.takeIf(String::isNotEmpty)?.let { put("phone", it) } ?: putNull("phone")
            relative.dateOfBirth?.trim()?.takeIf(String::isNotEmpty)?.let { put("date_of_birth", it) }
                ?: putNull("date_of_birth")
            relative.gender?.trim()?.takeIf(String::isNotEmpty)?.let { put("gender", it) } ?: putNull("gender")
            relative.identityCard?.trim()?.takeIf(String::isNotEmpty)?.let { put("identity_card", it) }
                ?: putNull("identity_card")
            relative.linkedPatientId?.let { put("linked_patient_id", it) } ?: putNull("linked_patient_id")
        }
        return database.writableDatabase.update(
            "relative_profiles",
            contentValues,
            "id = ? AND patient_id = ? AND active = 1",
            arrayOf(relative.id.toString(), relative.patientId.toString())
        ) > 0
    }

    fun deleteRelativeProfile(requestingAccountId: Long, relative: RelativeProfile): Boolean {
        if (!canAccessPatientProfile(requestingAccountId, relative.patientId)) return false
        if (useRemoteApi) {
            runBlocking {
                apiClient!!.deleteJsonObject(
                    "/patients/${relative.patientId}/relatives/${relative.id}"
                )
            }
            return true
        }
        return database.writableDatabase.update(
            "relative_profiles",
            ContentValues().apply { put("active", 0) },
            "id = ? AND patient_id = ? AND active = 1",
            arrayOf(relative.id.toString(), relative.patientId.toString())
        ) > 0
    }

    private fun canAccessPatientProfile(requestingAccountId: Long, patientId: Long): Boolean {
        if (canManagePatients(requestingAccountId)) return true
        return getPatientByAccountId(requestingAccountId)?.id == patientId
    }

    private fun JSONObject.toHealthInsurance() = HealthInsurance(
        cardNumber = optString("card_number"),
        validFrom = optString("valid_from").takeIf(String::isNotBlank),
        validUntil = optString("valid_until").takeIf(String::isNotBlank),
        registeredFacility = optString("registered_facility").takeIf(String::isNotBlank)
    )

    fun updateAppointmentStatus(
        requestingAccountId: Long,
        appointmentId: Long,
        newStatus: String
    ): Boolean {
        if (useRemoteApi) {
            runBlocking {
                apiClient!!.putJsonObject(
                    "/appointments/$appointmentId/status",
                    JSONObject().put("status", newStatus)
                )
            }
            return true
        }
        return changeAppointmentStatus(requestingAccountId, appointmentId, newStatus)
    }

    /** Ca khám chỉ được đóng khi đã có phiếu khám kèm chẩn đoán. */
    internal fun hasConclusion(appointmentId: Long): Boolean = database.readableDatabase.rawQuery(
        "SELECT 1 FROM encounters WHERE appointment_id = ? AND status = 'COMPLETED' AND TRIM(COALESCE(diagnosis, '')) != ''",
        arrayOf(appointmentId.toString())
    ).use { it.moveToFirst() }

    /** Một cửa đổi trạng thái lịch hẹn cho cả hai phía, để hàng đợi và thông báo luôn khớp. */
    internal fun changeAppointmentStatus(
        requestingAccountId: Long,
        appointmentId: Long,
        newStatus: String
    ): Boolean {
        val db = database.writableDatabase
        val row = db.rawQuery(
            """
            SELECT a.status, a.patient_id, a.doctor_id, a.appointment_time, a.appointment_code,
                   p.full_name, d.full_name, COALESCE(a.room_name, '')
            FROM appointments a
            JOIN patients p ON p.id = a.patient_id
            JOIN doctors d ON d.id = a.doctor_id
            WHERE a.id = ?
            """.trimIndent(),
            arrayOf(appointmentId.toString())
        ).use { cursor ->
            if (!cursor.moveToFirst()) return false
            List(8) { cursor.getString(it) }
        }
        val currentStatus = row[0]
        val patientId = row[1].toLong()
        val doctorId = row[2].toLong()
        val byPatient = getRoleCode(requestingAccountId) == UserRole.PATIENT.code
        val allowed = if (byPatient) {
            getPatientByAccountId(requestingAccountId)?.id == patientId &&
                newStatus == AppointmentStatus.CANCELLED &&
                AppointmentStatus.canPatientCancel(currentStatus, row[3], LocalDate.now())
        } else {
            hasPermission(requestingAccountId, Permission.MANAGE_APPOINTMENTS) &&
                getDoctorByAccountId(requestingAccountId)?.id == doctorId &&
                AppointmentStatus.canAdvance(currentStatus, newStatus) &&
                (newStatus != AppointmentStatus.COMPLETED || hasConclusion(appointmentId))
        }
        if (!allowed) return false
        val updated = db.update(
            "appointments",
            ContentValues().apply {
                put("status", newStatus)
                putNull("absent_until")
                if (newStatus == AppointmentStatus.CANCELLED) {
                    putNull("queue_number")
                    putNull("checkin_qr_token")
                    putNull("checkin_qr_expires_at")
                }
            },
            "id = ? AND status = ?",
            arrayOf(appointmentId.toString(), currentStatus)
        )
        if (updated != 1) return false
        val time = ClinicSchedule.formatDateTime(row[3])
        insertAuditLog(
            requestingAccountId, "UPDATE_APPOINTMENT", "APPOINTMENT", row[4],
            "${AppointmentStatus.label(currentStatus)} -> ${AppointmentStatus.label(newStatus)}"
        )
        if (byPatient) {
            notifyDoctor(
                doctorId, requestingAccountId, "Bệnh nhân hủy lịch",
                "${row[5]} đã hủy lịch $time (${row[4]}).", NotificationType.APPOINTMENT
            )
        } else {
            when (newStatus) {
                AppointmentStatus.CANCELLED ->
                    "Lịch khám đã bị hủy" to "${row[6]} đã hủy lịch $time (${row[4]}). Bạn có thể đặt lại lịch khác."
                AppointmentStatus.IN_PROGRESS ->
                    "Đến lượt khám của bạn" to "Mời bạn vào ${row[7].ifBlank { "phòng khám" }} gặp ${row[6]}."
                AppointmentStatus.COMPLETED ->
                    "Đã hoàn thành lượt khám" to "Lượt khám $time với ${row[6]} đã kết thúc."
                else -> null
            }?.let { (title, message) ->
                notifyPatient(
                    patientId, requestingAccountId, title, message,
                    if (newStatus == AppointmentStatus.CANCELLED) NotificationType.APPOINTMENT else NotificationType.QUEUE
                )
            }
        }
        return true
    }
    fun updateEncounterVitals(
        requestingAccountId: Long,
        encounterId: Long,
        vitals: Vitals
    ): Boolean {
        if (useRemoteApi) {
            val response = runBlocking {
                apiClient!!.putJsonObject(
                    "/encounters/$encounterId/vitals",
                    vitals.toJson()
                )
            }
            return response.optBoolean("success")
        }
        if (!hasPermission(requestingAccountId, Permission.MANAGE_PRESCRIPTIONS) &&
            !hasPermission(requestingAccountId, Permission.VIEW_PATIENT_RECORDS)
        ) return false

        val patientId = database.readableDatabase.rawQuery(
            "SELECT patient_id FROM encounters WHERE id = ?",
            arrayOf(encounterId.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else null
        } ?: return false
        if (getPatientForRequest(requestingAccountId, patientId) == null) return false

        val cv = ContentValues().apply {
            putVitals(vitals)
            put("updated_at", currentIsoTimestamp())
        }
        val rows = database.writableDatabase.update(
            "encounters",
            cv,
            "id = ?",
            arrayOf(encounterId.toString())
        )
        return rows > 0
    }

    fun recordEncounterVitals(
        requestingAccountId: Long,
        patientId: Long,
        encounterId: Long?,
        vitals: Vitals
    ): Boolean {
        if (encounterId != null) {
            return updateEncounterVitals(requestingAccountId, encounterId, vitals)
        }
        return saveEncounterDraft(
            requestingAccountId = requestingAccountId,
            patientId = patientId,
            symptoms = "",
            diagnosis = "",
            notes = "",
            vitalSigns = vitals.toJson().toString()
        ) != null
    }

    private fun parseVitals(value: String?): Vitals? {
        if (value.isNullOrBlank()) return null
        val json = try {
            JSONObject(value)
        } catch (_: JSONException) {
            return null
        }
        val keys = listOf(
            "bp_systolic", "bp_diastolic", "pulse", "temperature",
            "blood_glucose", "weight", "height", "spo2"
        )
        if (keys.none { json.has(it) }) return null
        return Vitals(
            bpSystolic = json.optInt("bp_systolic").takeIf { json.has("bp_systolic") && !json.isNull("bp_systolic") },
            bpDiastolic = json.optInt("bp_diastolic").takeIf { json.has("bp_diastolic") && !json.isNull("bp_diastolic") },
            pulse = json.optInt("pulse").takeIf { json.has("pulse") && !json.isNull("pulse") },
            temperature = json.optDouble("temperature").takeIf { json.has("temperature") && !json.isNull("temperature") },
            bloodGlucose = json.optDouble("blood_glucose").takeIf { json.has("blood_glucose") && !json.isNull("blood_glucose") },
            weight = json.optDouble("weight").takeIf { json.has("weight") && !json.isNull("weight") },
            height = json.optDouble("height").takeIf { json.has("height") && !json.isNull("height") },
            spo2 = json.optInt("spo2").takeIf { json.has("spo2") && !json.isNull("spo2") }
        )
    }

    fun deletePatientWithPasswordCheck(
        requestingAccountId: Long,
        patientId: Long,
        doctorPassword: String
    ): PatientOperationResult {
        if (!canManagePatients(requestingAccountId)) {
            return PatientOperationResult.Error("Tài khoản không có quyền xóa hồ sơ bệnh nhân")
        }

        val patient = getPatientForRequest(requestingAccountId, patientId)
            ?: return PatientOperationResult.Error("Không tìm thấy hồ sơ bệnh nhân cần xóa")
        if (useRemoteApi) {
            return PatientOperationResult.Error("Máy chủ chưa hỗ trợ xóa hồ sơ từ ứng dụng.")
        }

        val db = database.readableDatabase
        var passwordHash: String? = null
        var passwordSalt: String? = null
        db.rawQuery(
            "SELECT password_hash, password_salt FROM accounts WHERE id = ?",
            arrayOf(requestingAccountId.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                passwordHash = cursor.getString(0)
                val saltIndex = cursor.getColumnIndex("password_salt")
                passwordSalt = if (saltIndex >= 0 && !cursor.isNull(saltIndex)) cursor.getString(saltIndex) else null
            }
        }

        val isValidPassword = matchesPassword(doctorPassword, passwordHash, passwordSalt)
        if (!isValidPassword) {
            return PatientOperationResult.Error("Mật khẩu xác nhận bác sĩ không chính xác")
        }

        val wdb = database.writableDatabase
        val inClinic = wdb.rawQuery(
            "SELECT 1 FROM appointments WHERE patient_id = ? AND status IN ('DA_CHECK_IN', 'DANG_KHAM')",
            arrayOf(patientId.toString())
        ).use { it.moveToFirst() }
        if (inClinic) {
            return PatientOperationResult.Error("Bệnh nhân đang trong hàng đợi khám. Hãy hoàn tất hoặc hủy lượt khám trước khi xóa.")
        }
        val deletedRows: Int
        wdb.beginTransaction()
        try {
            wdb.update(
                "relative_profiles",
                ContentValues().apply { putNull("linked_patient_id") },
                "linked_patient_id = ?",
                arrayOf(patientId.toString())
            )
            deletedRows = wdb.delete("patients", "id = ?", arrayOf(patientId.toString()))
            // Hồ sơ đã xóa thì tài khoản đăng nhập của nó không còn dùng được.
            patient.accountId?.let {
                wdb.update("accounts", ContentValues().apply { put("active", 0) }, "id = ?", arrayOf(it.toString()))
            }
            wdb.setTransactionSuccessful()
        } finally {
            wdb.endTransaction()
        }
        if (deletedRows == 0) {
            return PatientOperationResult.Error("Xóa hồ sơ bệnh nhân thất bại")
        }

        val auditCv = ContentValues().apply {
            put("account_id", requestingAccountId)
            put("action", "DELETE_PATIENT_RECORD")
            put("entity_type", "patients")
            put("entity_id", patientId.toString())
            put("details", "Bác sĩ đã xóa hồ sơ bệnh nhân ID $patientId (${patient.fullName}, Mã: ${patient.medicalRecordCode})")
            put("created_at", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()))
        }
        wdb.insert("audit_logs", null, auditCv)

        return PatientOperationResult.Success(patient)
    }

    private fun notifyPatient(patientId: Long, senderAccountId: Long, title: String, message: String, type: String) =
        notifyOwner("patients", patientId, senderAccountId, title, message, type)

    private fun notifyDoctor(doctorId: Long, senderAccountId: Long, title: String, message: String, type: String) =
        notifyOwner("doctors", doctorId, senderAccountId, title, message, type)

    /** Bệnh nhân chưa có tài khoản thì không có nơi nhận, nên bỏ qua. */
    private fun notifyOwner(
        table: String,
        id: Long,
        senderAccountId: Long,
        title: String,
        message: String,
        type: String
    ) {
        val recipient = database.readableDatabase.rawQuery(
            "SELECT account_id FROM $table WHERE id = ?",
            arrayOf(id.toString())
        ).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null } ?: return
        sendNotification(recipient, senderAccountId, title, message, type)
    }

    internal fun notifyDoctorAbout(appointmentId: Long, senderAccountId: Long, title: String, message: String) {
        if (useRemoteApi) return
        val doctorId = database.readableDatabase.rawQuery(
            "SELECT doctor_id FROM appointments WHERE id = ?",
            arrayOf(appointmentId.toString())
        ).use { if (it.moveToFirst()) it.getLong(0) else null } ?: return
        notifyDoctor(doctorId, senderAccountId, title, message, NotificationType.APPOINTMENT)
    }

    internal fun notifyPatientAbout(
        patientId: Long,
        senderAccountId: Long,
        title: String,
        message: String,
        type: String = NotificationType.APPOINTMENT
    ) {
        if (!useRemoteApi) notifyPatient(patientId, senderAccountId, title, message, type)
    }

    internal fun notifyPatientFromSystem(patientId: Long, title: String, message: String) {
        val account = database.readableDatabase.rawQuery(
            "SELECT account_id FROM patients WHERE id = ?", arrayOf(patientId.toString())
        ).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null } ?: return
        sendNotification(account, null, title, message, NotificationType.QUEUE)
    }

    internal fun audit(accountId: Long, action: String, entityType: String, entityId: String?, details: String) {
        if (!useRemoteApi) insertAuditLog(accountId, action, entityType, entityId, details)
    }

    fun sendNotification(
        recipientAccountId: Long,
        senderAccountId: Long?,
        title: String,
        message: String,
        type: String = "SYSTEM_ALERT"
    ): Boolean {
        if (useRemoteApi) return false
        val cv = ContentValues().apply {
            put("recipient_account_id", recipientAccountId)
            senderAccountId?.let { put("sender_account_id", it) }
            put("title", title.trim())
            put("message", message.trim())
            put("type", type)
            put("is_read", 0)
            put("created_at", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()).format(Date()))
        }
        val id = database.writableDatabase.insert("notifications", null, cv)
        return id != -1L
    }

    fun getNotificationsForAccount(accountId: Long): List<AppNotification> {
        if (useRemoteApi) return emptyList()
        val list = mutableListOf<AppNotification>()
        database.readableDatabase.rawQuery(
            """
            SELECT id, recipient_account_id, sender_account_id, title, message, type, is_read, created_at
            FROM notifications
            WHERE recipient_account_id = ?
            ORDER BY id DESC
            LIMIT 100
            """.trimIndent(),
            arrayOf(accountId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    AppNotification(
                        id = cursor.getLong(0),
                        recipientAccountId = cursor.getLong(1),
                        senderAccountId = if (cursor.isNull(2)) null else cursor.getLong(2),
                        title = cursor.getString(3),
                        message = cursor.getString(4),
                        type = cursor.getString(5),
                        isRead = cursor.getInt(6) == 1,
                        createdAt = cursor.getString(7)
                    )
                )
            }
        }
        return list
    }

    suspend fun getDoctorNotifications(accountId: Long): List<AppNotification> {
        if (!useRemoteApi) return getNotificationsForAccount(accountId)
        val items = requireNotNull(apiClient).fetchDoctorNotifications()
        return (0 until items.length()).map { index ->
            val item = items.getJSONObject(index)
            AppNotification(
                id = item.getLong("id"),
                recipientAccountId = accountId,
                senderAccountId = null,
                title = "Lịch khám mới: ${item.getString("patient_name")}",
                message = "Mã hẹn: ${item.getString("appointment_code")} · ${item.getString("appointment_time").replace("T", " ")}",
                type = "NEW_APPOINTMENT",
                isRead = item.getBoolean("is_read"),
                createdAt = item.getString("created_at")
            )
        }
    }

    suspend fun markDoctorNotificationsRead(accountId: Long, throughId: Long) {
        require(throughId > 0)
        if (useRemoteApi) {
            requireNotNull(apiClient).putJsonObject(
                "/doctor/notifications/read", JSONObject().put("through_id", throughId)
            )
        } else {
            val values = ContentValues().apply { put("is_read", 1) }
            database.writableDatabase.update(
                "notifications", values, "recipient_account_id = ? AND id <= ?",
                arrayOf(accountId.toString(), throughId.toString())
            )
        }
    }

    fun getUnreadNotificationCount(accountId: Long): Int {
        if (useRemoteApi) return 0
        database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM notifications WHERE recipient_account_id = ? AND is_read = 0",
            arrayOf(accountId.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) return cursor.getInt(0)
        }
        return 0
    }

    fun markNotificationsAsRead(accountId: Long) {
        if (useRemoteApi) return
        val cv = ContentValues().apply { put("is_read", 1) }
        database.writableDatabase.update(
            "notifications", cv, "recipient_account_id = ? AND is_read = 0", arrayOf(accountId.toString())
        )
    }

    fun deleteNotificationsForAccount(accountId: Long) {
        if (useRemoteApi) return
        database.writableDatabase.delete("notifications", "recipient_account_id = ?", arrayOf(accountId.toString()))
    }

    /** Số liệu thật của bác sĩ trong kỳ; [filterType] 0: hôm nay, 1: tháng này, 2: quý này. */
    fun getDoctorReportMetrics(
        requestingAccountId: Long,
        filterType: Int = 0,
        today: LocalDate = LocalDate.now()
    ): DoctorReportMetrics {
        val (from, until) = when (filterType) {
            1 -> today.withDayOfMonth(1) to today.withDayOfMonth(1).plusMonths(1)
            2 -> today.withMonth((today.monthValue - 1) / 3 * 3 + 1).withDayOfMonth(1).let { it to it.plusMonths(3) }
            else -> today to today.plusDays(1)
        }
        val period = "Từ ${from.format(ClinicSchedule.DISPLAY_DATE)} đến ${until.minusDays(1).format(ClinicSchedule.DISPLAY_DATE)}"
        fun inPeriod(time: String?): Boolean =
            ClinicSchedule.parse(time?.take(16))?.date?.let { !it.isBefore(from) && it.isBefore(until) } == true

        if (useRemoteApi) {
            val appointments = getAppointmentsForDoctor(requestingAccountId).map { it.appointment }
                .filter { inPeriod(it.time) }
            return DoctorReportMetrics(
                filterType = filterType,
                examinedPatientsCount = appointments.filter { it.status == AppointmentStatus.COMPLETED }
                    .map { it.patientId }.distinct().size,
                bookedAppointmentsCount = appointments.count { it.status != AppointmentStatus.CANCELLED },
                prescriptionsIssuedCount = 0,
                labOrdersRequestedCount = 0,
                totalRevenueMinor = 0,
                calculationFormulaText = "$period. Chế độ trực tuyến chỉ thống kê được lịch hẹn."
            )
        }
        val doctor = getDoctorByAccountId(requestingAccountId)
        fun count(sql: String): Int {
            if (doctor == null) return 0
            return database.readableDatabase.rawQuery(
                sql, arrayOf(doctor.id.toString(), from.toString(), until.toString())
            ).use { if (it.moveToFirst() && !it.isNull(0)) it.getInt(0) else 0 }
        }
        return DoctorReportMetrics(
            filterType = filterType,
            examinedPatientsCount = count(
                "SELECT COUNT(DISTINCT patient_id) FROM encounters WHERE doctor_id = ? AND status = 'COMPLETED' AND encounter_time >= ? AND encounter_time < ?"
            ),
            bookedAppointmentsCount = count(
                "SELECT COUNT(*) FROM appointments WHERE doctor_id = ? AND status != 'DA_HUY' AND appointment_time >= ? AND appointment_time < ?"
            ),
            prescriptionsIssuedCount = count(
                "SELECT COUNT(*) FROM prescriptions p JOIN encounters e ON e.id = p.encounter_id WHERE p.doctor_id = ? AND e.encounter_time >= ? AND e.encounter_time < ?"
            ),
            labOrdersRequestedCount = count(
                "SELECT COUNT(*) FROM orders o JOIN encounters e ON e.id = o.encounter_id WHERE o.doctor_id = ? AND o.status != 'DA_HUY' AND e.encounter_time >= ? AND e.encounter_time < ?"
            ),
            totalRevenueMinor = count(
                "SELECT SUM(c.amount_minor) FROM charges c JOIN encounters e ON e.id = c.encounter_id WHERE e.doctor_id = ? AND c.status = 'DA_THANH_TOAN' AND e.encounter_time >= ? AND e.encounter_time < ?"
            ),
            calculationFormulaText = "$period. Đếm trực tiếp từ lịch hẹn, phiếu khám, đơn thuốc và khoản đã thanh toán của bạn."
        )
    }

    private companion object {
        val ALLERGY_CONFIRMED = AllergyStatus.DA_XAC_NHAN_DI_UNG.code
        const val PATIENT_DECLARED = PatientAllergy.PATIENT_DECLARED
    }
}
