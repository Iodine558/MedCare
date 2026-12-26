package com.example

import com.auth0.jwt.interfaces.Payload
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Statement
import java.sql.Timestamp
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.format.DateTimeFormatter
import java.net.HttpURLConnection
import java.util.UUID

@Serializable
data class PatientDto(
    val id: Long,
    @SerialName("account_id") val accountId: Long? = null,
    @SerialName("medical_record_code") val medicalRecordCode: String,
    @SerialName("full_name") val fullName: String,
    @SerialName("identity_card") val identityCard: String? = null,
    @SerialName("date_of_birth") val dateOfBirth: String? = null,
    val gender: String? = null,
    val phone: String? = null,
    val address: String? = null
)

@Serializable
data class DoctorPatientAccountDto(
    @SerialName("account_id") val accountId: Long,
    val username: String,
    @SerialName("display_name") val displayName: String,
    val patient: PatientDto? = null
)

@Serializable
data class DoctorDto(
    val id: Long,
    @SerialName("account_id") val accountId: Long,
    @SerialName("license_code") val licenseCode: String,
    @SerialName("full_name") val fullName: String,
    val specialty: String? = null
)

@Serializable
data class AppointmentDto(
    val id: Long,
    @SerialName("appointment_code") val code: String,
    @SerialName("patient_id") val patientId: Long,
    @SerialName("doctor_id") val doctorId: Long,
    @SerialName("appointment_time") val time: String,
    val status: String,
    val reason: String? = null,
    @SerialName("queue_number") val queueNumber: Int? = null,
    @SerialName("room_name") val roomName: String? = null,
    @SerialName("checked_in_at") val checkedInAt: String? = null,
    @SerialName("checkin_qr_token") val checkinQrToken: String? = null,
    @SerialName("checkin_qr_expires_at") val checkinQrExpiresAt: String? = null,
    @SerialName("patient_name") val patientName: String? = null,
    @SerialName("doctor_name") val doctorName: String? = null,
    @SerialName("doctor_specialty") val doctorSpecialty: String? = null,
    @SerialName("use_insurance") val useInsurance: Boolean = false,
    @SerialName("xray_suggested") val xraySuggested: Boolean = false,
    @SerialName("absent_until") val absentUntil: Long? = null,
    @SerialName("queue_order") val queueOrder: Double? = null,
    @SerialName("skip_count") val skipCount: Int = 0
)

@Serializable
data class AppointmentDetailsDto(
    val appointment: AppointmentDto,
    @SerialName("patient_name") val patientName: String,
    @SerialName("doctor_name") val doctorName: String,
    @SerialName("doctor_specialty") val doctorSpecialty: String? = null
)

@Serializable
enum class EncounterType {
    INPATIENT,
    OUTPATIENT,
    EMERGENCY;

    companion object {
        fun fromCode(code: String?): EncounterType =
            entries.firstOrNull { it.name.equals(code, ignoreCase = true) } ?: OUTPATIENT
    }
}

@Serializable
data class EncounterDto(
    val id: Long,
    @SerialName("encounter_code") val code: String,
    @SerialName("appointment_id") val appointmentId: Long? = null,
    @SerialName("patient_id") val patientId: Long,
    @SerialName("doctor_id") val doctorId: Long,
    @SerialName("encounter_time") val time: String,
    val diagnosis: String? = null,
    val notes: String? = null,
    val status: String,
    val symptoms: String? = null,
    @SerialName("vital_signs") val vitalSigns: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("encounter_type") val encounterType: EncounterType = EncounterType.OUTPATIENT
)

@Serializable
data class PrescriptionDto(
    val id: Long,
    @SerialName("prescription_code") val code: String,
    @SerialName("encounter_id") val encounterId: Long,
    @SerialName("patient_id") val patientId: Long,
    @SerialName("doctor_id") val doctorId: Long,
    val medicine: String,
    val dosage: String? = null,
    val instructions: String? = null,
    @SerialName("doctor_name") val doctorName: String? = null,
    @SerialName("prescribed_at") val prescribedAt: String? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("duration_days") val durationDays: Int? = null
)

@Serializable
data class AllergyDto(
    val id: Long,
    @SerialName("patient_id") val patientId: Long,
    val substance: String,
    val reaction: String? = null,
    val severity: String,
    val source: String? = null,
    @SerialName("confirmed_by_doctor_name") val confirmedByDoctorName: String? = null,
    val status: String? = null
)

@Serializable
data class DoctorPatientOverviewDto(
    val patient: PatientDto,
    val allergies: List<AllergyDto>,
    @SerialName("latest_appointment") val latestAppointment: AppointmentDto?,
    @SerialName("latest_encounter") val latestEncounter: EncounterDto?
)

@Serializable
data class LabResultDto(
    val id: Long,
    @SerialName("result_code") val code: String,
    @SerialName("order_id") val orderId: Long,
    @SerialName("patient_id") val patientId: Long,
    @SerialName("result_value") val value: String? = null,
    val unit: String? = null,
    @SerialName("reference_range") val referenceRange: String? = null,
    val status: String,
    @SerialName("result_time") val time: String? = null,
    @SerialName("image_ref") val imageRef: String? = null
)

@Serializable
data class LabOrderDto(
    @SerialName("order_id") val orderId: Long,
    @SerialName("order_code") val orderCode: String,
    @SerialName("order_type") val orderType: String,
    val description: String,
    @SerialName("order_status") val orderStatus: String,
    @SerialName("doctor_name") val doctorName: String,
    val result: LabResultDto? = null,
    @SerialName("encounter_id") val encounterId: Long? = null
)

@Serializable
data class ChargeDto(
    val id: Long,
    @SerialName("charge_code") val code: String,
    @SerialName("encounter_id") val encounterId: Long? = null,
    @SerialName("patient_id") val patientId: Long,
    val description: String,
    @SerialName("amount_minor") val amountMinor: Int,
    val status: String,
    @SerialName("insurance_minor") val insuranceMinor: Int = 0,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("paid_at") val paidAt: String? = null,
    @SerialName("patient_name") val patientName: String? = null
)

@Serializable
data class HealthInsuranceDto(
    @SerialName("card_number") val cardNumber: String,
    @SerialName("valid_from") val validFrom: String? = null,
    @SerialName("valid_until") val validUntil: String? = null,
    @SerialName("registered_facility") val registeredFacility: String? = null
)

@Serializable
data class HealthInsuranceRequest(
    @SerialName("card_number") val cardNumber: String,
    @SerialName("valid_from") val validFrom: String? = null,
    @SerialName("valid_until") val validUntil: String? = null,
    @SerialName("registered_facility") val registeredFacility: String? = null
)

@Serializable
data class RelativeProfileDto(
    val id: Long,
    @SerialName("patient_id") val patientId: Long,
    @SerialName("linked_patient_id") val linkedPatientId: Long,
    @SerialName("linked_patient_medical_record_code") val linkedPatientMedicalRecordCode: String,
    @SerialName("full_name") val fullName: String,
    val relationship: String,
    val phone: String? = null,
    @SerialName("date_of_birth") val dateOfBirth: String? = null,
    val gender: String? = null,
    @SerialName("identity_card") val identityCard: String? = null
)

@Serializable
data class RelativeProfileRequest(
    @SerialName("linked_patient_id") val linkedPatientId: Long,
    val relationship: String
)

@Serializable
data class AccountDto(
    @SerialName("account_id") val accountId: Long,
    val username: String,
    val identifier: String,
    @SerialName("role_code") val roleCode: String,
    @SerialName("role_name") val roleName: String,
    @SerialName("display_name") val displayName: String,
    val active: Boolean
)

@Serializable
data class AccountRequest(
    val username: String,
    val identifier: String,
    val password: String,
    val role: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("profile_code") val profileCode: String? = null,
    val specialty: String? = null
)

@Serializable
data class PatientUpdateRequest(
    @SerialName("full_name") val fullName: String,
    @SerialName("identity_card") val identityCard: String? = null,
    @SerialName("date_of_birth") val dateOfBirth: String? = null,
    val gender: String? = null,
    val phone: String? = null,
    val address: String? = null
)

@Serializable
data class AppointmentRequest(
    @SerialName("doctor_id") val doctorId: Long,
    @SerialName("appointment_time") val appointmentTime: String,
    val reason: String? = null,
    @SerialName("use_insurance") val useInsurance: Boolean = false,
    @SerialName("xray_suggested") val xraySuggested: Boolean = false
)

@Serializable
data class DoctorBookingNotificationDto(
    val id: Long,
    @SerialName("patient_name") val patientName: String,
    @SerialName("appointment_code") val appointmentCode: String,
    @SerialName("appointment_time") val appointmentTime: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("is_read") val isRead: Boolean
)

@Serializable
data class DoctorNotificationsReadRequest(@SerialName("through_id") val throughId: Long)

@Serializable
data class AvailabilityRequest(
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val capacity: Int
)

@Serializable
data class AvailabilityDto(
    val id: Long,
    @SerialName("doctor_id") val doctorId: Long,
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val capacity: Int,
    val remaining: Int
)

@Serializable
data class AvailabilityResponse(
    val items: List<AvailabilityDto>,
    @SerialName("time_zone") val timeZone: String
)

@Serializable
data class AppointmentStatusRequest(val status: String)

@Serializable
data class AppointmentCheckInRequest(@SerialName("qr_payload") val qrPayload: String)

@Serializable
data class EncounterRequest(
    val diagnosis: String? = null,
    val notes: String? = null,
    val symptoms: String? = null,
    @SerialName("vital_signs") val vitalSigns: String? = null,
    val status: String = "COMPLETED",
    @SerialName("encounter_type") val encounterType: EncounterType = EncounterType.OUTPATIENT,
    @SerialName("encounter_id") val encounterId: Long? = null,
    @SerialName("appointment_id") val appointmentId: Long? = null
)

@Serializable
data class EncounterVitalsRequest(
    @SerialName("bp_systolic") val bpSystolic: Int? = null,
    @SerialName("bp_diastolic") val bpDiastolic: Int? = null,
    val pulse: Int? = null,
    val temperature: Double? = null,
    @SerialName("blood_glucose") val bloodGlucose: Double? = null,
    val weight: Double? = null,
    val height: Double? = null,
    val spo2: Int? = null
)

@Serializable
data class PrescriptionRequest(
    val medicine: String,
    val dosage: String? = null,
    val instructions: String? = null,
    @SerialName("patient_id") val patientId: Long? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("duration_days") val durationDays: Int? = null,
    @SerialName("appointment_id") val appointmentId: Long? = null
)

@Serializable
data class OrderRequest(
    @SerialName("encounter_id") val encounterId: Long,
    @SerialName("order_type") val orderType: String,
    val description: String
)

@Serializable
data class LabResultRequest(
    @SerialName("result_value") val value: String,
    @SerialName("patient_id") val patientId: Long? = null,
    val unit: String? = null,
    @SerialName("reference_range") val referenceRange: String? = null,
    val status: String = "DA_KET_THUC",
    @SerialName("image_ref") val imageRef: String? = null
)

@Serializable
data class AuditLogDto(
    val id: Long,
    @SerialName("account_id") val accountId: Long?,
    @SerialName("actor_name") val actorName: String?,
    val action: String,
    @SerialName("entity_type") val entityType: String,
    @SerialName("entity_id") val entityId: String?,
    val details: String?,
    @SerialName("created_at") val createdAt: String
)

@Serializable
data class LinkedPatientResponse(val data: PatientDto, val created: Boolean)

@Serializable
data class StatusRequest(val active: Boolean)

internal fun io.ktor.server.application.ApplicationCall.accountId(): Long =
    principal<JWTPrincipal>()?.payload?.getClaim("account_id")?.asLong()
        ?: error("Missing authenticated account")

internal fun io.ktor.server.application.ApplicationCall.role(): String =
    principal<JWTPrincipal>()?.payload?.getClaim("role")?.asString()
        ?: error("Missing authenticated role")

internal suspend fun io.ktor.server.application.ApplicationCall.requireRole(vararg allowed: String): Boolean {
    if (role() !in allowed) {
        respond(HttpStatusCode.Forbidden, ApiError("Insufficient permissions"))
        return false
    }
    return true
}

private suspend fun io.ktor.server.application.ApplicationCall.requirePatientAccess(
    database: Database,
    patientId: Long
): Boolean {
    if (!requireRole("PATIENT", "DOCTOR", "ADMIN")) return false
    if (role() != "PATIENT") return true

    val ownsPatient = database.query { connection ->
        connection.prepareStatement(
            "SELECT 1 FROM dbo.patients WHERE id = ? AND account_id = ?"
        ).use { statement ->
            statement.setLong(1, patientId)
            statement.setLong(2, accountId())
            statement.executeQuery().use { it.next() }
        }
    }
    if (!ownsPatient) {
        respond(HttpStatusCode.Forbidden, ApiError("Cannot access another patient's profile"))
    }
    return ownsPatient
}

private fun ResultSet.patient(): PatientDto = PatientDto(
    id = getLong("id"),
    accountId = optionalLong("account_id"),
    medicalRecordCode = getString("medical_record_code"),
    fullName = getString("full_name"),
    identityCard = optionalString("identity_card"),
    dateOfBirth = optionalString("date_of_birth"),
    gender = optionalString("gender"),
    phone = optionalString("phone"),
    address = optionalString("address")
)

private fun ResultSet.healthInsurance(): HealthInsuranceDto = HealthInsuranceDto(
    cardNumber = getString("card_number"),
    validFrom = optionalString("valid_from"),
    validUntil = optionalString("valid_until"),
    registeredFacility = optionalString("registered_facility")
)

private fun ResultSet.relativeProfile(): RelativeProfileDto = RelativeProfileDto(
    id = getLong("id"),
    patientId = getLong("patient_id"),
    linkedPatientId = getLong("linked_patient_id"),
    linkedPatientMedicalRecordCode = getString("medical_record_code"),
    fullName = getString("full_name"),
    relationship = getString("relationship"),
    phone = optionalString("phone"),
    dateOfBirth = optionalString("date_of_birth"),
    gender = optionalString("gender"),
    identityCard = optionalString("identity_card")
)

private fun parseInsuranceDate(value: String?): java.sql.Date? =
    value?.trim()?.takeIf(String::isNotEmpty)?.let { date ->
        runCatching { java.sql.Date.valueOf(date) }.getOrNull()
    }

private fun Connection.relativeProfile(patientId: Long, relativeId: Long): RelativeProfileDto? =
    prepareStatement(
        """
        SELECT r.id, r.patient_id, r.linked_patient_id, p.medical_record_code,
               r.relationship,
               p.full_name, p.phone, p.date_of_birth, p.gender, p.identity_card
        FROM dbo.relative_profiles r
        JOIN dbo.patients p ON p.id = r.linked_patient_id
        WHERE r.id = ? AND r.patient_id = ? AND r.active = 1
        """.trimIndent()
    ).use { statement ->
        statement.setLong(1, relativeId)
        statement.setLong(2, patientId)
        statement.executeQuery().use { rows ->
            if (rows.next()) rows.relativeProfile() else null
        }
    }

private fun ResultSet.doctor(): DoctorDto = DoctorDto(
    id = getLong("id"),
    accountId = getLong("account_id"),
    licenseCode = getString("license_code"),
    fullName = getString("full_name"),
    specialty = optionalString("specialty")
)

internal const val APPOINTMENT_COLUMNS =
    "id, appointment_code, patient_id, doctor_id, appointment_time, status, reason, queue_number, room_name, " +
        "checked_in_at, checkin_qr_token, checkin_qr_expires_at, use_insurance, xray_suggested, absent_until, queue_order, skip_count"

internal const val APPOINTMENT_COLUMNS_A =
    "a.id, a.appointment_code, a.patient_id, a.doctor_id, a.appointment_time, a.status, a.reason, a.queue_number, " +
        "a.room_name, a.checked_in_at, a.checkin_qr_token, a.checkin_qr_expires_at, a.use_insurance, " +
        "a.xray_suggested, a.absent_until, a.queue_order, a.skip_count"

internal fun ResultSet.appointment(): AppointmentDto = AppointmentDto(
    id = getLong("id"),
    code = getString("appointment_code"),
    patientId = getLong("patient_id"),
    doctorId = getLong("doctor_id"),
    time = isoDateTime("appointment_time") ?: getString("appointment_time"),
    status = getString("status"),
    reason = optionalString("reason"),
    queueNumber = optionalInt("queue_number"),
    roomName = optionalString("room_name"),
    checkedInAt = isoDateTime("checked_in_at"),
    checkinQrToken = optionalString("checkin_qr_token"),
    checkinQrExpiresAt = isoDateTime("checkin_qr_expires_at"),
    useInsurance = optionalInt("use_insurance") == 1,
    xraySuggested = optionalInt("xray_suggested") == 1,
    absentUntil = optionalLong("absent_until"),
    queueOrder = optionalDouble("queue_order"),
    skipCount = optionalInt("skip_count") ?: 0
)

internal fun ResultSet.encounter(): EncounterDto = EncounterDto(
    id = getLong("id"),
    code = getString("encounter_code"),
    appointmentId = optionalLong("appointment_id"),
    patientId = getLong("patient_id"),
    doctorId = getLong("doctor_id"),
    time = isoDateTime("encounter_time") ?: getString("encounter_time"),
    diagnosis = optionalString("diagnosis"),
    notes = optionalString("notes"),
    status = getString("status"),
    symptoms = optionalString("symptoms"),
    vitalSigns = optionalString("vital_signs"),
    completedAt = isoDateTime("completed_at"),
    updatedAt = isoDateTime("updated_at"),
    encounterType = EncounterType.fromCode(optionalString("encounter_type"))
)

private fun ResultSet.prescription(): PrescriptionDto = PrescriptionDto(
    id = getLong("id"),
    code = getString("prescription_code"),
    encounterId = getLong("encounter_id"),
    patientId = getLong("patient_id"),
    doctorId = getLong("doctor_id"),
    medicine = getString("medicine"),
    dosage = optionalString("dosage"),
    instructions = optionalString("instructions"),
    doctorName = optionalString("doctor_name"),
    prescribedAt = isoDateTime("prescribed_at"),
    startDate = optionalString("start_date"),
    durationDays = optionalInt("duration_days")
)

private fun ResultSet.labResult(): LabResultDto = LabResultDto(
    id = getLong("id"),
    code = getString("result_code"),
    orderId = getLong("order_id"),
    patientId = getLong("patient_id"),
    value = optionalString("result_value"),
    unit = optionalString("unit"),
    referenceRange = optionalString("reference_range"),
    status = getString("status"),
    time = isoDateTime("result_time"),
    imageRef = optionalString("image_ref")
)

internal fun ResultSet.charge() = ChargeDto(
    id = getLong("id"),
    code = getString("charge_code"),
    encounterId = optionalLong("encounter_id"),
    patientId = getLong("patient_id"),
    description = getString("description"),
    amountMinor = getInt("amount_minor"),
    status = getString("status"),
    insuranceMinor = optionalInt("insurance_minor") ?: 0,
    createdAt = isoDateTime("created_at"),
    paidAt = isoDateTime("paid_at"),
    patientName = optionalString("patient_name")
)

internal fun newCode(prefix: String) = "$prefix-${UUID.randomUUID().toString().replace("-", "").take(12).uppercase()}"

private fun ResultSet.account(): AccountDto = AccountDto(
    accountId = getLong("account_id"),
    username = getString("username"),
    identifier = getString("identifier"),
    roleCode = getString("role_code"),
    roleName = getString("role_name"),
    displayName = getString("display_name"),
    active = getBoolean("active")
)

internal fun Connection.generatedId(sql: String, bind: (java.sql.PreparedStatement) -> Unit): Long {
    prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { statement ->
        bind(statement)
        statement.executeUpdate()
        statement.generatedKeys.use { keys ->
            if (!keys.next()) error("Insert did not return an id")
            return keys.getLong(1)
        }
    }
}

internal fun Connection.lockCheckInQueue() {
    when {
        metaData.databaseProductName.contains("PostgreSQL", ignoreCase = true) ->
            createStatement().use { it.execute("LOCK TABLE dbo.appointments IN SHARE ROW EXCLUSIVE MODE") }
        metaData.databaseProductName.contains("Microsoft SQL Server", ignoreCase = true) ->
            prepareCall("{? = call sp_getapplock(?, ?, ?, ?)}").use { statement ->
                statement.registerOutParameter(1, java.sql.Types.INTEGER)
                statement.setString(2, "medcare-checkin-queue")
                statement.setString(3, "Exclusive")
                statement.setString(4, "Transaction")
                statement.setInt(5, 10_000)
                statement.execute()
                check(statement.getInt(1) >= 0) { "Could not lock check-in queue" }
            }
        else -> error("Check-in queue locking is not supported by this database")
    }
}

private fun Connection.lockAvailability() {
    when {
        metaData.databaseProductName.contains("PostgreSQL", ignoreCase = true) -> {
            createStatement().use { it.execute("LOCK TABLE dbo.doctor_availability_slots IN SHARE ROW EXCLUSIVE MODE") }
            createStatement().use { it.execute("LOCK TABLE dbo.appointments IN SHARE ROW EXCLUSIVE MODE") }
        }
        metaData.databaseProductName.contains("Microsoft SQL Server", ignoreCase = true) ->
            prepareCall("{? = call sp_getapplock(?, ?, ?, ?)}").use { statement ->
                statement.registerOutParameter(1, java.sql.Types.INTEGER)
                statement.setString(2, "medcare-availability")
                statement.setString(3, "Exclusive")
                statement.setString(4, "Transaction")
                statement.setInt(5, 10_000)
                statement.execute()
                check(statement.getInt(1) >= 0) { "Could not lock availability" }
            }
        else -> error("Availability locking is not supported by this database")
    }
}

private fun clinicZone(): ZoneId = ZoneId.of(System.getenv("MEDCARE_CLINIC_TIME_ZONE") ?: "Asia/Ho_Chi_Minh")
internal fun clinicNow(): LocalDateTime = LocalDateTime.now(clinicZone())

private fun ResultSet.availability() = AvailabilityDto(
    id = getLong("id"),
    doctorId = getLong("doctor_id"),
    startsAt = getTimestamp("starts_at").toLocalDateTime().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
    endsAt = getTimestamp("ends_at").toLocalDateTime().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
    capacity = getInt("capacity"),
    remaining = (getInt("capacity") - getInt("booked")).coerceAtLeast(0)
)

fun Application.configureRouting(
    database: Database,
    aiChatService: AiChatService = AiChatService(),
    notifications: NotificationService = NotificationService(database, environment.log)
) {
    routing {
        get("/") { call.respond(mapOf("service" to "MedCare API", "status" to "ok")) }
        authenticate("auth-jwt") {
            careRoutes(database, notifications)

            put("/encounters/{encounterId}/vitals") {
                if (!call.requireRole("DOCTOR")) return@put
                val encounterId = call.parameters["encounterId"]?.toLongOrNull()
                if (encounterId == null) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid encounter id"))
                    return@put
                }
                val request = call.receive<EncounterVitalsRequest>()
                val hasVitals = listOf(
                    request.bpSystolic,
                    request.bpDiastolic,
                    request.pulse,
                    request.temperature,
                    request.bloodGlucose,
                    request.weight,
                    request.height,
                    request.spo2
                ).any { it != null }
                val validVitals = hasVitals &&
                    (request.bpSystolic == null) == (request.bpDiastolic == null) &&
                    (request.bpSystolic == null || request.bpSystolic in 40..300) &&
                    (request.bpDiastolic == null || request.bpDiastolic in 20..200) &&
                    (request.bpSystolic == null || request.bpDiastolic!! < request.bpSystolic) &&
                    (request.pulse == null || request.pulse in 20..250) &&
                    (request.temperature == null || request.temperature in 25.0..45.0) &&
                    (request.bloodGlucose == null || request.bloodGlucose in 1.0..50.0) &&
                    (request.weight == null || request.weight in 0.2..500.0) &&
                    (request.height == null || request.height in 20.0..250.0) &&
                    (request.spo2 == null || request.spo2 in 50..100)
                if (!validVitals) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid vital sign values"))
                    return@put
                }

                val updated = database.query { connection ->
                    val doctorId = connection.requireDoctor(call.accountId())
                    connection.prepareStatement(
                        "UPDATE dbo.encounters SET vital_signs = ?, updated_at = ? WHERE id = ? AND doctor_id = ?"
                    ).use { statement ->
                        statement.setString(1, Json.encodeToString(request))
                        statement.setTimestamp(2, Timestamp.valueOf(clinicNow()))
                        statement.setLong(3, encounterId)
                        statement.setLong(4, doctorId)
                        statement.executeUpdate() > 0
                    }
                }
                if (!updated) {
                    call.respond(HttpStatusCode.NotFound, ApiError("Encounter not found"))
                } else {
                    call.respond(mapOf("success" to true))
                }
            }

            put("/notification-device") {
                if (!call.requireRole("PATIENT", "DOCTOR")) return@put
                if (!notifications.enabled) {
                    call.respond(HttpStatusCode.ServiceUnavailable, ApiError("Push notifications are not configured"))
                    return@put
                }
                val request = call.receive<NotificationDeviceRequest>()
                if (request.token.isBlank() || request.token.length > 1024) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid device token"))
                    return@put
                }
                notifications.registerDevice(call.accountId(), request.token)
                call.respond(mapOf("success" to true))
            }
            delete("/notification-device") {
                if (!call.requireRole("PATIENT", "DOCTOR")) return@delete
                if (!notifications.enabled) {
                    call.respond(HttpStatusCode.ServiceUnavailable, ApiError("Push notifications are not configured"))
                    return@delete
                }
                val request = call.receive<NotificationDeviceRequest>()
                notifications.unregisterDevice(call.accountId(), request.token)
                call.respond(mapOf("success" to true))
            }
            get("/doctor/notifications") {
                if (!call.requireRole("DOCTOR")) return@get
                val items = database.query { connection ->
                    connection.prepareStatement(
                        """
                        SELECT n.id, n.created_at, n.read_at, a.appointment_code, a.appointment_time, p.full_name
                        FROM dbo.doctor_booking_notifications n
                        JOIN dbo.appointments a ON a.id = n.appointment_id
                        JOIN dbo.patients p ON p.id = a.patient_id
                        WHERE n.account_id = ?
                        ORDER BY n.id DESC
                        """.trimIndent()
                    ).use { statement ->
                        statement.setLong(1, call.accountId())
                        statement.executeQuery().use { result ->
                            buildList {
                                while (result.next()) add(
                                    DoctorBookingNotificationDto(
                                        id = result.getLong("id"),
                                        patientName = result.getString("full_name"),
                                        appointmentCode = result.getString("appointment_code"),
                                        appointmentTime = result.isoDateTime("appointment_time")!!,
                                        createdAt = result.isoDateTime("created_at")!!,
                                        isRead = result.getTimestamp("read_at") != null
                                    )
                                )
                            }
                        }
                    }
                }
                call.respond(mapOf("items" to items))
            }
            put("/doctor/notifications/read") {
                if (!call.requireRole("DOCTOR")) return@put
                val request = call.receive<DoctorNotificationsReadRequest>()
                if (request.throughId <= 0) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid notification id"))
                    return@put
                }
                database.query { connection ->
                    connection.prepareStatement(
                        """
                        UPDATE dbo.doctor_booking_notifications SET read_at = CURRENT_TIMESTAMP
                        WHERE account_id = ? AND id <= ? AND read_at IS NULL
                        """.trimIndent()
                    ).use { it.setLong(1, call.accountId()); it.setLong(2, request.throughId); it.executeUpdate() }
                }
                call.respond(mapOf("success" to true))
            }
            post("/ai/chat") {
                if (!call.requireRole("PATIENT")) return@post
                val request = call.receive<AiChatRequest>()
                val messages = request.messages
                if (
                    messages.isEmpty() ||
                    messages.size > 20 ||
                    messages.any {
                        it.role !in setOf("user", "assistant") ||
                            it.content.isBlank() ||
                            it.content.length > 4000
                    }
                ) {
                    call.respond(
                        HttpStatusCode.BadRequest,
                        ApiError("Chat history must contain 1 to 20 valid messages.")
                    )
                    return@post
                }

                try {
                    val reply = aiChatService.reply(messages)
                    call.respond(mapOf("data" to mapOf("reply" to reply)))
                } catch (_: AiChatConfigurationException) {
                    call.respond(
                        HttpStatusCode.ServiceUnavailable,
                        ApiError("AI assistant is not configured on the server.")
                    )
                } catch (e: AiChatProviderException) {
                    val status = when (e.statusCode) {
                        HttpURLConnection.HTTP_GATEWAY_TIMEOUT -> HttpStatusCode.GatewayTimeout
                        429, HttpURLConnection.HTTP_UNAVAILABLE -> HttpStatusCode.ServiceUnavailable
                        else -> HttpStatusCode.BadGateway
                    }
                    call.respond(status, ApiError("AI assistant is temporarily unavailable. Please try again."))
                }
            }

            route("/accounts/{accountId}") {
                get {
                    val id = call.parameters["accountId"]!!.toLong()
                    if (!call.requireRole("PATIENT", "DOCTOR", "ADMIN")) return@get
                    if (call.role() != "ADMIN" && call.accountId() != id) {
                        call.respond(HttpStatusCode.Forbidden, ApiError("Cannot access another account"))
                        return@get
                    }
                    val data = database.query { connection ->
                        connection.prepareStatement(
                            """
                            SELECT a.id AS account_id, a.username, a.identifier,
                                   r.code AS role_code, r.name AS role_name,
                                   COALESCE(p.full_name, d.full_name, a.username) AS display_name,
                                   a.active
                            FROM dbo.accounts a JOIN dbo.roles r ON r.id = a.role_id
                            LEFT JOIN dbo.patients p ON p.account_id = a.id
                            LEFT JOIN dbo.doctors d ON d.account_id = a.id
                            WHERE a.id = ?
                            """.trimIndent()
                        ).use { s -> s.setLong(1, id); s.executeQuery().use { r -> if (r.next()) r.account() else null } }
                    }
                    if (data == null) call.respond(HttpStatusCode.NotFound, ApiError("Account not found"))
                    else call.respond(mapOf("data" to data))
                }
            }

            route("/patients") {
                get("/lookup/by-medical-record-code") {
                    if (!call.requireRole("PATIENT", "DOCTOR", "ADMIN")) return@get
                    val code = call.request.queryParameters["code"]?.trim().orEmpty()
                    if (code.isEmpty()) {
                        call.respond(HttpStatusCode.BadRequest, ApiError("Medical record code is required"))
                        return@get
                    }
                    val patientId = database.query { connection ->
                        connection.prepareStatement(
                            "SELECT id FROM dbo.patients WHERE medical_record_code = ?"
                        ).use { statement ->
                            statement.setString(1, code)
                            statement.executeQuery().use { rows ->
                                if (rows.next()) rows.getLong("id") else null
                            }
                        }
                    }
                    if (patientId == null) {
                        call.respond(HttpStatusCode.NotFound, ApiError("Patient not found"))
                    } else {
                        call.respond(mapOf("data" to mapOf("id" to patientId)))
                    }
                }
                get("/by-account/{accountId}") {
                    val id = call.parameters["accountId"]!!.toLong()
                    if (!call.requireRole("PATIENT", "DOCTOR", "ADMIN")) return@get
                    if (call.role() == "PATIENT" && call.accountId() != id) {
                        call.respond(HttpStatusCode.Forbidden, ApiError("Cannot access another patient's profile"))
                        return@get
                    }
                    val data = database.query { connection ->
                        connection.prepareStatement("SELECT * FROM dbo.patients WHERE account_id = ?").use { s ->
                            s.setLong(1, id); s.executeQuery().use { r -> if (r.next()) r.patient() else null }
                        }
                    }
                    if (data == null) call.respond(HttpStatusCode.NotFound, ApiError("Patient not found"))
                    else call.respond(mapOf("data" to data))
                }
                get("/{patientId}") {
                    val id = call.parameters["patientId"]!!.toLong()
                    if (!call.requirePatientAccess(database, id)) return@get
                    val data = database.query { connection ->
                        connection.prepareStatement("SELECT * FROM dbo.patients WHERE id = ?").use { s ->
                            s.setLong(1, id); s.executeQuery().use { r -> if (r.next()) r.patient() else null }
                        }
                    }
                    if (data == null) call.respond(HttpStatusCode.NotFound, ApiError("Patient not found"))
                    else call.respond(mapOf("data" to data))
                }
                put("/{patientId}") {
                    val id = call.parameters["patientId"]!!.toLong()
                    if (!call.requirePatientAccess(database, id)) return@put
                    val request = call.receive<PatientUpdateRequest>()
                    val fullName = request.fullName.trim()
                    val identityCard = request.identityCard?.trim()?.ifEmpty { null }
                    val dob = request.dateOfBirth?.trim()?.ifEmpty { null }
                    val gender = request.gender?.trim()?.ifEmpty { null }
                    val phone = request.phone?.trim()?.ifEmpty { null }
                    val address = request.address?.trim()?.ifEmpty { null }
                    val error = ProfileCheck.requiredNameError(fullName, "Họ và tên bệnh nhân")
                        ?: ProfileCheck.identityCardError(identityCard)
                        ?: ProfileCheck.dateOfBirthError(dob)
                        ?: ProfileCheck.genderError(gender)
                        ?: ProfileCheck.phoneError(phone)
                        ?: address?.takeIf { it.length > 300 }?.let { "Địa chỉ không được vượt quá 300 ký tự." }
                    if (error != null) {
                        call.respond(HttpStatusCode.BadRequest, ApiError(error))
                        return@put
                    }
                    database.query { connection ->
                        connection.prepareStatement(
                            """
                            UPDATE dbo.patients
                            SET full_name=?, identity_card=?, date_of_birth=?, gender=?, phone=?, address=?
                            WHERE id=?
                            """.trimIndent()
                        ).use { s ->
                            s.setString(1, fullName)
                            s.setString(2, identityCard)
                            s.setDate(3, dob?.let(java.sql.Date::valueOf))
                            s.setString(4, gender)
                            s.setString(5, phone)
                            s.setString(6, address)
                            s.setLong(7, id)
                            s.executeUpdate()
                        }
                    }
                    call.respond(mapOf("data" to patient(database, id)))
                }

                route("/{patientId}/health-insurance") {
                    get {
                        val patientId = call.parameters["patientId"]!!.toLong()
                        if (!call.requirePatientAccess(database, patientId)) return@get
                        val insurance = database.query { connection ->
                            connection.prepareStatement(
                                """
                                SELECT card_number, valid_from, valid_until, registered_facility
                                FROM dbo.health_insurance
                                WHERE patient_id = ?
                                """.trimIndent()
                            ).use { statement ->
                                statement.setLong(1, patientId)
                                statement.executeQuery().use { rows ->
                                    if (rows.next()) rows.healthInsurance() else null
                                }
                            }
                        }
                        call.respond(mapOf("data" to insurance))
                    }

                    put {
                        val patientId = call.parameters["patientId"]!!.toLong()
                        if (!call.requirePatientAccess(database, patientId)) return@put
                        val request = call.receive<HealthInsuranceRequest>()
                        val cardNumber = request.cardNumber.trim()
                        if (cardNumber.isEmpty()) {
                            call.respond(HttpStatusCode.BadRequest, ApiError("Health insurance card number is required"))
                            return@put
                        }
                        val validFrom = parseInsuranceDate(request.validFrom)
                        val validUntil = parseInsuranceDate(request.validUntil)
                        if ((request.validFrom?.isNotBlank() == true && validFrom == null) ||
                            (request.validUntil?.isNotBlank() == true && validUntil == null)
                        ) {
                            call.respond(HttpStatusCode.BadRequest, ApiError("Insurance dates must use YYYY-MM-DD"))
                            return@put
                        }
                        val saved = database.transaction { connection ->
                            val updated = connection.prepareStatement(
                                """
                                UPDATE dbo.health_insurance
                                SET card_number = ?, valid_from = ?, valid_until = ?, registered_facility = ?
                                WHERE patient_id = ?
                                """.trimIndent()
                            ).use { statement ->
                                statement.setString(1, cardNumber)
                                statement.setDate(2, validFrom)
                                statement.setDate(3, validUntil)
                                statement.setString(4, request.registeredFacility?.trim()?.ifEmpty { null })
                                statement.setLong(5, patientId)
                                statement.executeUpdate()
                            }
                            if (updated == 0) {
                                connection.prepareStatement(
                                    """
                                    INSERT INTO dbo.health_insurance
                                        (patient_id, card_number, valid_from, valid_until, registered_facility)
                                    VALUES (?, ?, ?, ?, ?)
                                    """.trimIndent()
                                ).use { statement ->
                                    statement.setLong(1, patientId)
                                    statement.setString(2, cardNumber)
                                    statement.setDate(3, validFrom)
                                    statement.setDate(4, validUntil)
                                    statement.setString(5, request.registeredFacility?.trim()?.ifEmpty { null })
                                    statement.executeUpdate()
                                }
                            }
                            HealthInsuranceDto(
                                cardNumber = cardNumber,
                                validFrom = validFrom?.toString(),
                                validUntil = validUntil?.toString(),
                                registeredFacility = request.registeredFacility?.trim()?.ifEmpty { null }
                            )
                        }
                        call.respond(mapOf("data" to saved))
                    }
                }

                route("/{patientId}/relatives") {
                    get {
                        val patientId = call.parameters["patientId"]!!.toLong()
                        if (!call.requirePatientAccess(database, patientId)) return@get
                        val relatives = database.query { connection ->
                            connection.prepareStatement(
                                """
                                SELECT r.id, r.patient_id, r.linked_patient_id, p.medical_record_code,
                                       r.relationship,
                                       p.full_name, p.phone, p.date_of_birth, p.gender, p.identity_card
                                FROM dbo.relative_profiles r
                                JOIN dbo.patients p ON p.id = r.linked_patient_id
                                WHERE r.patient_id = ? AND r.active = 1
                                ORDER BY r.id DESC
                                """.trimIndent()
                            ).use { statement ->
                                statement.setLong(1, patientId)
                                statement.executeQuery().use { rows ->
                                    buildList { while (rows.next()) add(rows.relativeProfile()) }
                                }
                            }
                        }
                        call.respond(mapOf("items" to relatives))
                    }

                    post {
                        val patientId = call.parameters["patientId"]!!.toLong()
                        if (!call.requirePatientAccess(database, patientId)) return@post
                        val request = call.receive<RelativeProfileRequest>()
                        val relationship = request.relationship.trim()
                        if (request.linkedPatientId <= 0L || request.linkedPatientId == patientId ||
                            relationship.isEmpty()
                        ) {
                            call.respond(HttpStatusCode.BadRequest, ApiError("A valid relative and relationship are required"))
                            return@post
                        }
                        val linkedPatientExists = database.query { connection ->
                            connection.prepareStatement(
                                "SELECT 1 FROM dbo.patients WHERE id = ?"
                            ).use { statement ->
                                statement.setLong(1, request.linkedPatientId)
                                statement.executeQuery().use { it.next() }
                            }
                        }
                        if (!linkedPatientExists) {
                            call.respond(HttpStatusCode.NotFound, ApiError("Linked patient not found"))
                            return@post
                        }
                        val existingLink = database.query { connection ->
                            connection.prepareStatement(
                                """
                                SELECT id, patient_id, active
                                FROM dbo.relative_profiles
                                WHERE linked_patient_id = ?
                                """.trimIndent()
                            ).use { statement ->
                                statement.setLong(1, request.linkedPatientId)
                                statement.executeQuery().use { rows ->
                                    if (rows.next()) Triple(rows.getLong("id"), rows.getLong("patient_id"), rows.getBoolean("active"))
                                    else null
                                }
                            }
                        }
                        if (existingLink != null) {
                            if (existingLink.second != patientId || existingLink.third) {
                                call.respond(HttpStatusCode.Conflict, ApiError("This patient is already linked to a relative profile"))
                                return@post
                            }
                            database.query { connection ->
                                connection.prepareStatement(
                                    """
                                    UPDATE dbo.relative_profiles
                                    SET relationship = ?, active = 1
                                    WHERE id = ? AND patient_id = ?
                                    """.trimIndent()
                                ).use { statement ->
                                    statement.setString(1, relationship)
                                    statement.setLong(2, existingLink.first)
                                    statement.setLong(3, patientId)
                                    statement.executeUpdate()
                                }
                            }
                            val reactivated = database.query {
                                it.relativeProfile(patientId, existingLink.first)
                            }
                            call.respond(HttpStatusCode.Created, mapOf("data" to reactivated))
                            return@post
                        }
                        val relative = database.transaction { connection ->
                            val id = connection.generatedId(
                                """
                                INSERT INTO dbo.relative_profiles (patient_id, linked_patient_id, relationship, active)
                                VALUES (?, ?, ?, 1)
                                """.trimIndent()
                            ) { statement ->
                                statement.setLong(1, patientId)
                                statement.setLong(2, request.linkedPatientId)
                                statement.setString(3, relationship)
                            }
                            connection.relativeProfile(patientId, id)
                        }
                        call.respond(HttpStatusCode.Created, mapOf("data" to relative))
                    }

                    put("/{relativeId}") {
                        val patientId = call.parameters["patientId"]!!.toLong()
                        if (!call.requirePatientAccess(database, patientId)) return@put
                        val relativeId = call.parameters["relativeId"]!!.toLong()
                        val request = call.receive<RelativeProfileRequest>()
                        val relationship = request.relationship.trim()
                        if (request.linkedPatientId <= 0L || request.linkedPatientId == patientId ||
                            relationship.isEmpty()
                        ) {
                            call.respond(HttpStatusCode.BadRequest, ApiError("A valid relative and relationship are required"))
                            return@put
                        }
                        val linkedPatientExists = database.query { connection ->
                            connection.prepareStatement(
                                "SELECT 1 FROM dbo.patients WHERE id = ?"
                            ).use { statement ->
                                statement.setLong(1, request.linkedPatientId)
                                statement.executeQuery().use { it.next() }
                            }
                        }
                        if (!linkedPatientExists) {
                            call.respond(HttpStatusCode.NotFound, ApiError("Linked patient not found"))
                            return@put
                        }
                        val alreadyLinked = database.query { connection ->
                            connection.prepareStatement(
                                """
                                SELECT 1 FROM dbo.relative_profiles
                                WHERE linked_patient_id = ? AND id <> ?
                                """.trimIndent()
                            ).use { statement ->
                                statement.setLong(1, request.linkedPatientId)
                                statement.setLong(2, relativeId)
                                statement.executeQuery().use { it.next() }
                            }
                        }
                        if (alreadyLinked) {
                            call.respond(HttpStatusCode.Conflict, ApiError("This patient is already linked to a relative profile"))
                            return@put
                        }
                        val updated = database.transaction { connection ->
                            val changed = connection.prepareStatement(
                                """
                                UPDATE dbo.relative_profiles
                                SET linked_patient_id = ?, relationship = ?
                                WHERE id = ? AND patient_id = ? AND active = 1
                                """.trimIndent()
                            ).use { statement ->
                                statement.setLong(1, request.linkedPatientId)
                                statement.setString(2, relationship)
                                statement.setLong(3, relativeId)
                                statement.setLong(4, patientId)
                                statement.executeUpdate()
                            }
                            if (changed == 0) null else connection.relativeProfile(patientId, relativeId)
                        }
                        if (updated == null) {
                            call.respond(HttpStatusCode.NotFound, ApiError("Relative profile not found"))
                        } else {
                            call.respond(mapOf("data" to updated))
                        }
                    }

                    delete("/{relativeId}") {
                        val patientId = call.parameters["patientId"]!!.toLong()
                        if (!call.requirePatientAccess(database, patientId)) return@delete
                        val relativeId = call.parameters["relativeId"]!!.toLong()
                        val deleted = database.query { connection ->
                            connection.prepareStatement(
                                """
                                UPDATE dbo.relative_profiles SET active = 0
                                WHERE id = ? AND patient_id = ? AND active = 1
                                """.trimIndent()
                            ).use { statement ->
                                statement.setLong(1, relativeId)
                                statement.setLong(2, patientId)
                                statement.executeUpdate() > 0
                            }
                        }
                        if (!deleted) {
                            call.respond(HttpStatusCode.NotFound, ApiError("Relative profile not found"))
                        } else {
                            call.respond(mapOf("success" to true))
                        }
                    }
                }

                route("/{patientId}/appointments") {
                    get {
                        val patientId = call.parameters["patientId"]!!.toLong()
                        if (!call.requirePatientAccess(database, patientId)) return@get
                        call.respond(mapOf("items" to patientAppointments(database, patientId)))
                    }
                }
                route("/{patientId}/encounters") {
                    get {
                        val patientId = call.parameters["patientId"]!!.toLong()
                        if (!call.requirePatientAccess(database, patientId)) return@get
                        call.respond(mapOf("items" to encounters(database, patientId)))
                    }
                    post {
                        if (!call.requireRole("DOCTOR")) return@post
                        val patientId = call.parameters["patientId"]!!.toLong()
                        val request = call.receive<EncounterRequest>()
                        val complete = request.status.equals("COMPLETED", ignoreCase = true)
                        val data = database.transaction { it.saveEncounter(patientId, call.accountId(), request, complete, notifications) }
                        call.respond(HttpStatusCode.Created, mapOf("data" to data))
                    }
                }
                post("/{patientId}/encounters/draft") {
                    if (!call.requireRole("DOCTOR")) return@post
                    val request = call.receive<EncounterRequest>()
                    val patientId = call.parameters["patientId"]!!.toLong()
                    val data = database.transaction { it.saveEncounter(patientId, call.accountId(), request, false, notifications) }
                    call.respond(HttpStatusCode.Created, mapOf("data" to data))
                }
                get("/{patientId}/results") {
                    val patientId = call.parameters["patientId"]!!.toLong()
                    if (!call.requirePatientAccess(database, patientId)) return@get
                    call.respond(mapOf("items" to results(database, patientId)))
                }
                get("/{patientId}/lab-orders") {
                    val patientId = call.parameters["patientId"]!!.toLong()
                    if (!call.requirePatientAccess(database, patientId)) return@get
                    call.respond(mapOf("items" to labOrders(database, patientId)))
                }
                post("/{patientId}/orders") {
                    if (!call.requireRole("DOCTOR")) return@post
                    val patientId = call.parameters["patientId"]!!.toLong()
                    val request = call.receive<OrderRequest>()
                    val data = database.transaction { connection ->
                        val doctorId = connection.requireDoctor(call.accountId())
                        if (request.description.isBlank() || request.description.length > 1000) {
                            fail(HttpStatusCode.BadRequest, "Tên chỉ định không được để trống và tối đa 1000 ký tự.")
                        }
                        connection.select(
                            "SELECT 1 FROM dbo.encounters WHERE id = ? AND patient_id = ? AND doctor_id = ?",
                            request.encounterId, patientId, doctorId
                        ) { true }.firstOrNull() ?: fail(HttpStatusCode.NotFound, "Không tìm thấy phiếu khám của bạn.")
                        val code = newCode("ORD")
                        val id = connection.generatedId(
                            """
                            INSERT INTO dbo.orders
                                (order_code, encounter_id, patient_id, doctor_id, order_type, description, status)
                            VALUES (?, ?, ?, ?, ?, ?, ?)
                            """.trimIndent()
                        ) { s ->
                            s.setString(1, code); s.setLong(2, request.encounterId); s.setLong(3, patientId)
                            s.setLong(4, doctorId); s.setString(5, request.orderType)
                            s.setString(6, request.description); s.setString(7, "CHO_KET_QUA")
                        }
                        connection.syncCharges(request.encounterId)
                        id
                    }
                    call.respond(HttpStatusCode.Created, mapOf("data" to mapOf("id" to data)))
                }
                post("/{patientId}/orders/{orderId}/results") {
                    if (!call.requireRole("DOCTOR")) return@post
                    val patientId = call.parameters["patientId"]!!.toLong()
                    val orderId = call.parameters["orderId"]!!.toLong()
                    val request = call.receive<LabResultRequest>()
                    val value = request.value.trim()
                    if (value.isEmpty() || value.length > 5000) {
                        call.respond(HttpStatusCode.BadRequest, ApiError("Kết quả không được để trống và tối đa 5000 ký tự."))
                        return@post
                    }

                    val result = database.transaction { connection ->
                        val doctorId = connection.requireDoctor(call.accountId())
                        val (order, orderStatus) = connection.select(
                            "SELECT encounter_id, status FROM dbo.orders WHERE id = ? AND patient_id = ? AND doctor_id = ?",
                            orderId, patientId, doctorId
                        ) { it.getLong(1) to it.getString(2) }.firstOrNull()
                            ?: fail(HttpStatusCode.Forbidden, "Chỉ bác sĩ ra chỉ định mới được trả kết quả.")
                        if (orderStatus == "DA_HUY") fail(HttpStatusCode.Conflict, "Chỉ định này đã bị hủy.")
                        val imageRef = request.imageRef?.trim()?.ifEmpty { null }
                        if (imageRef != null) {
                            // Chỉ nhận ảnh do chính bác sĩ này tải lên, hoặc giữ nguyên phim đã gắn trước đó.
                            val mediaId = imageRef.removePrefix("media:").toLongOrNull()
                            val valid = connection.select(
                                """
                                SELECT 1 FROM dbo.orders o WHERE o.id = ? AND (
                                    EXISTS (SELECT 1 FROM dbo.results r WHERE r.order_id = o.id AND r.image_ref = ?)
                                    OR EXISTS (SELECT 1 FROM dbo.media_files f
                                               WHERE f.id = ? AND f.owner_account_id = ? AND f.mime LIKE 'image/%'))
                                """.trimIndent(),
                                orderId, imageRef, mediaId?.takeIf { imageRef == "media:$it" } ?: -1L, call.accountId()
                            ) { true }.isNotEmpty()
                            if (!valid) fail(HttpStatusCode.BadRequest, "Ảnh phim không hợp lệ. Hãy chọn lại.")
                        }
                        val existing = connection.prepareStatement(
                            "SELECT id FROM dbo.results WHERE order_id=?"
                        ).use { statement ->
                            statement.setLong(1, orderId)
                            statement.executeQuery().use { rows ->
                                if (rows.next()) rows.getLong("id") else null
                            }
                        }
                        val nowLocal = clinicNow().withNano(0)
                        val nowTime = Timestamp.valueOf(nowLocal)
                        val now = nowLocal.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                        val resultCode: String
                        val resultId: Long
                        if (existing == null) {
                            resultCode = newCode("RES")
                            resultId = connection.generatedId(
                                """
                                INSERT INTO dbo.results
                                    (result_code, order_id, encounter_id, patient_id, result_value, unit, reference_range, status, result_time)
                                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                                """.trimIndent()
                            ) { statement ->
                                statement.setString(1, resultCode)
                                statement.setLong(2, orderId)
                                statement.setLong(3, order)
                                statement.setLong(4, patientId)
                                statement.setString(5, value)
                                statement.setString(6, request.unit?.trim()?.ifEmpty { null })
                                statement.setString(7, request.referenceRange?.trim()?.ifEmpty { null })
                                statement.setString(8, request.status)
                                statement.setTimestamp(9, nowTime)
                            }
                        } else {
                            resultId = existing
                            connection.prepareStatement(
                                """
                                UPDATE dbo.results
                                SET result_value=?, unit=?, reference_range=?, status=?, result_time=?
                                WHERE id=?
                                """.trimIndent()
                            ).use { statement ->
                                statement.setString(1, value)
                                statement.setString(2, request.unit?.trim()?.ifEmpty { null })
                                statement.setString(3, request.referenceRange?.trim()?.ifEmpty { null })
                                statement.setString(4, request.status)
                                statement.setTimestamp(5, nowTime)
                                statement.setLong(6, existing)
                                statement.executeUpdate()
                            }
                            connection.prepareStatement(
                                "SELECT result_code FROM dbo.results WHERE id=?"
                            ).use { statement ->
                                statement.setLong(1, existing)
                                statement.executeQuery().use { rows ->
                                    resultCode = if (rows.next()) rows.getString("result_code") else "RES-$existing"
                                }
                            }
                        }
                        connection.prepareStatement("UPDATE dbo.results SET image_ref = ? WHERE id = ?").use {
                            it.setString(1, imageRef); it.setLong(2, resultId); it.executeUpdate()
                        }
                        connection.audit(call.accountId(), "SAVE_LAB_RESULT", "LAB_ORDER", orderId, "Trả kết quả cho BN #$patientId")
                        connection.prepareStatement(
                            "UPDATE dbo.orders SET status=? WHERE id=?"
                        ).use { statement ->
                            statement.setString(1, "DA_CO_KET_QUA")
                            statement.setLong(2, orderId)
                            statement.executeUpdate()
                        }
                        LabResultDto(
                            id = resultId,
                            code = resultCode,
                            orderId = orderId,
                            patientId = patientId,
                            value = value,
                            unit = request.unit?.trim()?.ifEmpty { null },
                            referenceRange = request.referenceRange?.trim()?.ifEmpty { null },
                            status = request.status,
                            time = now,
                            imageRef = imageRef
                        )
                    }
                    call.respond(HttpStatusCode.Created, mapOf("data" to result))
                }
                get("/{patientId}/prescriptions") {
                    val patientId = call.parameters["patientId"]!!.toLong()
                    if (!call.requirePatientAccess(database, patientId)) return@get
                    call.respond(mapOf("items" to prescriptions(database, patientId)))
                }
                post("/{patientId}/prescriptions") {
                    if (!call.requireRole("DOCTOR")) return@post
                    val patientId = call.parameters["patientId"]!!.toLong()
                    val request = call.receive<PrescriptionRequest>()
                    val data = createPrescription(database, patientId, request, call.accountId(), notifications)
                    call.respond(HttpStatusCode.Created, mapOf("data" to data))
                }
                get("/{patientId}/allergies") {
                    val patientId = call.parameters["patientId"]!!.toLong()
                    if (!call.requirePatientAccess(database, patientId)) return@get
                    call.respond(mapOf("items" to allergies(database, patientId)))
                }
                get("/{patientId}/charges") {
                    val patientId = call.parameters["patientId"]!!.toLong()
                    if (!call.requirePatientAccess(database, patientId)) return@get
                    call.respond(mapOf("items" to charges(database, patientId)))
                }
            }

            get("/doctors") {
                val data = database.query { connection ->
                    connection.prepareStatement("SELECT id, account_id, license_code, full_name, specialty FROM dbo.doctors ORDER BY full_name").use { s ->
                        s.executeQuery().use { r -> buildList { while (r.next()) add(r.doctor()) } }
                    }
                }
                call.respond(mapOf("items" to data))
            }
            get("/doctors/by-account/{accountId}") {
                val account = call.parameters["accountId"]!!.toLong()
                val data = database.query { connection ->
                    connection.prepareStatement("SELECT id, account_id, license_code, full_name, specialty FROM dbo.doctors WHERE account_id=?").use { s ->
                        s.setLong(1, account); s.executeQuery().use { r -> if (r.next()) r.doctor() else null }
                    }
                }
                if (data == null) call.respond(HttpStatusCode.NotFound, ApiError("Doctor not found"))
                else call.respond(mapOf("data" to data))
            }
            get("/doctors/{doctorId}/availability") {
                val doctorId = call.parameters["doctorId"]?.toLongOrNull()
                val dateValue = call.request.queryParameters["date"]
                val date = try {
                    if (dateValue == null) null else LocalDate.parse(dateValue)
                } catch (_: DateTimeParseException) {
                    null
                }
                if (doctorId == null || doctorId <= 0 || date == null) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Valid doctor and date are required"))
                    return@get
                }
                val data = database.query { connection ->
                    connection.prepareStatement(
                        """
                        SELECT s.*, (SELECT COUNT(*) FROM dbo.appointments a
                            WHERE a.doctor_id = s.doctor_id AND a.appointment_time = s.starts_at
                              AND a.status <> 'DA_HUY') AS booked
                        FROM dbo.doctor_availability_slots s
                        WHERE s.doctor_id = ? AND s.starts_at >= ? AND s.starts_at < ? AND s.starts_at > ?
                        ORDER BY s.starts_at
                        """.trimIndent()
                    ).use { statement ->
                        statement.setLong(1, doctorId)
                        statement.setTimestamp(2, Timestamp.valueOf(date.atStartOfDay()))
                        statement.setTimestamp(3, Timestamp.valueOf(date.plusDays(1).atStartOfDay()))
                        statement.setTimestamp(4, Timestamp.valueOf(clinicNow()))
                        statement.executeQuery().use { result -> buildList { while (result.next()) add(result.availability()) } }
                    }
                }
                call.respond(AvailabilityResponse(data, clinicZone().id))
            }
            post("/doctors/me/availability") {
                if (!call.requireRole("DOCTOR")) return@post
                val request = call.receive<AvailabilityRequest>()
                val starts: LocalDateTime
                val ends: LocalDateTime
                try {
                    starts = LocalDateTime.parse(request.startsAt)
                    ends = LocalDateTime.parse(request.endsAt)
                } catch (_: DateTimeParseException) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid availability time"))
                    return@post
                }
                if (starts <= clinicNow() || ends <= starts || starts.toLocalDate() != ends.toLocalDate() ||
                    starts.second != 0 || starts.nano != 0 || ends.second != 0 || ends.nano != 0 ||
                    request.capacity !in 1..100 ||
                    clinicZone().rules.getValidOffsets(starts).size != 1 ||
                    clinicZone().rules.getValidOffsets(ends).size != 1 ||
                    clinicZone().rules.getValidOffsets(starts).single() != clinicZone().rules.getValidOffsets(ends).single()
                ) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid availability interval or capacity"))
                    return@post
                }
                val data = database.transaction { connection ->
                    connection.lockAvailability()
                    if (starts <= clinicNow()) return@transaction null
                    val doctorId = doctorIdForAccount(connection, call.accountId()) ?: return@transaction null
                    val overlap = connection.prepareStatement(
                        "SELECT COUNT(*) FROM dbo.doctor_availability_slots WHERE doctor_id = ? AND starts_at < ? AND ends_at > ?"
                    ).use { statement ->
                        statement.setLong(1, doctorId)
                        statement.setTimestamp(2, Timestamp.valueOf(ends))
                        statement.setTimestamp(3, Timestamp.valueOf(starts))
                        statement.executeQuery().use { result -> result.next(); result.getInt(1) > 0 }
                    }
                    if (overlap) return@transaction null
                    val existing = connection.prepareStatement(
                        """
                        SELECT appointment_time FROM dbo.appointments
                        WHERE doctor_id = ? AND appointment_time >= ? AND appointment_time < ? AND status <> 'DA_HUY'
                        """.trimIndent()
                    ).use { statement ->
                        statement.setLong(1, doctorId)
                        statement.setTimestamp(2, Timestamp.valueOf(starts))
                        statement.setTimestamp(3, Timestamp.valueOf(ends))
                        statement.executeQuery().use { result ->
                            buildList { while (result.next()) add(result.getTimestamp(1).toLocalDateTime()) }
                        }
                    }
                    if (existing.any { it != starts } || existing.size > request.capacity) return@transaction null
                    val id = connection.generatedId(
                        "INSERT INTO dbo.doctor_availability_slots (doctor_id, starts_at, ends_at, capacity) VALUES (?, ?, ?, ?)"
                    ) { statement ->
                        statement.setLong(1, doctorId)
                        statement.setTimestamp(2, Timestamp.valueOf(starts))
                        statement.setTimestamp(3, Timestamp.valueOf(ends))
                        statement.setInt(4, request.capacity)
                    }
                    AvailabilityDto(id, doctorId, starts.toString(), ends.toString(), request.capacity, request.capacity - existing.size)
                }
                if (data == null) call.respond(HttpStatusCode.Conflict, ApiError("Availability overlaps existing commitments or doctor profile is missing"))
                else call.respond(HttpStatusCode.Created, mapOf("data" to data))
            }
            delete("/doctors/me/availability/{slotId}") {
                if (!call.requireRole("DOCTOR")) return@delete
                val slotId = call.parameters["slotId"]?.toLongOrNull()
                if (slotId == null || slotId <= 0) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid availability id"))
                    return@delete
                }
                val deleted = database.transaction { connection ->
                    connection.lockAvailability()
                    val doctorId = doctorIdForAccount(connection, call.accountId()) ?: return@transaction false
                    connection.prepareStatement(
                        """
                        DELETE FROM dbo.doctor_availability_slots
                        WHERE id = ? AND doctor_id = ? AND NOT EXISTS (
                            SELECT 1 FROM dbo.appointments a
                            WHERE a.doctor_id = dbo.doctor_availability_slots.doctor_id
                              AND a.appointment_time = dbo.doctor_availability_slots.starts_at
                              AND a.status <> 'DA_HUY'
                        )
                        """.trimIndent()
                    ).use { statement ->
                        statement.setLong(1, slotId)
                        statement.setLong(2, doctorId)
                        statement.executeUpdate() == 1
                    }
                }
                if (deleted) call.respond(mapOf("data" to mapOf("deleted" to true)))
                else call.respond(HttpStatusCode.Conflict, ApiError("Availability not found or has appointments"))
            }
            post("/appointments") {
                if (!call.requireRole("PATIENT")) return@post
                val request = call.receive<AppointmentRequest>()
                val appointmentTime = try {
                    LocalDateTime.parse(request.appointmentTime)
                } catch (_: DateTimeParseException) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid appointment time"))
                    return@post
                }
                if (request.doctorId <= 0 || appointmentTime <= clinicNow()) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid appointment time or doctor"))
                    return@post
                }
                val data = database.transaction { connection ->
                    connection.lockAvailability()
                    if (appointmentTime <= clinicNow()) return@transaction null
                    val patientId = connection.prepareStatement("SELECT id FROM dbo.patients WHERE account_id=?").use { s ->
                        s.setLong(1, call.accountId()); s.executeQuery().use { r -> if (r.next()) r.getLong(1) else null }
                    } ?: return@transaction null
                    val slot = connection.prepareStatement(
                        "SELECT capacity, ends_at FROM dbo.doctor_availability_slots WHERE doctor_id = ? AND starts_at = ?"
                    ).use { s ->
                        s.setLong(1, request.doctorId)
                        s.setTimestamp(2, Timestamp.valueOf(appointmentTime))
                        s.executeQuery().use { r -> if (r.next()) r.getInt(1) to r.getTimestamp(2).toLocalDateTime() else null }
                    } ?: return@transaction null
                    val counts = connection.prepareStatement(
                        """
                        SELECT COUNT(*), SUM(CASE WHEN patient_id = ? THEN 1 ELSE 0 END)
                        FROM dbo.appointments WHERE doctor_id = ? AND appointment_time = ? AND status <> 'DA_HUY'
                        """.trimIndent()
                    ).use { s ->
                        s.setLong(1, patientId)
                        s.setLong(2, request.doctorId)
                        s.setTimestamp(3, Timestamp.valueOf(appointmentTime))
                        s.executeQuery().use { r -> r.next(); r.getInt(1) to r.getInt(2) }
                    }
                    if (counts.first >= slot.first || counts.second > 0) return@transaction null
                    val duplicate = connection.prepareStatement(
                        """
                        SELECT COUNT(*) FROM dbo.appointments a
                        LEFT JOIN dbo.doctor_availability_slots s
                          ON s.doctor_id = a.doctor_id AND s.starts_at = a.appointment_time
                        WHERE a.patient_id = ? AND a.status <> 'DA_HUY'
                          AND (a.appointment_time = ? OR (s.starts_at < ? AND s.ends_at > ?))
                        """.trimIndent()
                    ).use { s ->
                        s.setLong(1, patientId)
                        s.setTimestamp(2, Timestamp.valueOf(appointmentTime))
                        s.setTimestamp(3, Timestamp.valueOf(slot.second))
                        s.setTimestamp(4, Timestamp.valueOf(appointmentTime))
                        s.executeQuery().use { r -> r.next(); r.getInt(1) > 0 }
                    }
                    if (duplicate) return@transaction null
                    val code = "APT-${UUID.randomUUID().toString().replace("-", "").take(12)}"
                    val id = connection.generatedId(
                        """
                        INSERT INTO dbo.appointments
                            (appointment_code, patient_id, doctor_id, appointment_time, status, reason, use_insurance, xray_suggested)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent()
                    ) { s ->
                        s.setString(1, code); s.setLong(2, patientId); s.setLong(3, request.doctorId)
                        s.setTimestamp(4, Timestamp.valueOf(appointmentTime))
                        s.setString(5, "CHO_KHAM")
                        s.setString(6, request.reason ?: "Khám theo yêu cầu")
                        s.setInt(7, if (request.useInsurance) 1 else 0)
                        s.setInt(8, if (request.xraySuggested) 1 else 0)
                    }
                    notifications.recordDoctorBooking(connection, id, request.doctorId)
                    connection.prepareStatement("SELECT $APPOINTMENT_COLUMNS FROM dbo.appointments WHERE id=?").use { s ->
                        s.setLong(1, id); s.executeQuery().use { r -> r.next(); r.appointment() }
                    }
                }
                if (data == null) call.respond(HttpStatusCode.Conflict, ApiError("Appointment slot is unavailable or already booked"))
                else call.respond(HttpStatusCode.Created, mapOf("data" to data))
            }
            post("/appointments/{appointmentId}/checkin-qr") {
                if (!call.requireRole("PATIENT")) return@post
                val appointmentId = call.parameters["appointmentId"]?.toLongOrNull()
                if (appointmentId == null || appointmentId <= 0) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid appointment id"))
                    return@post
                }
                val token = UUID.randomUUID().toString().replace("-", "")
                val updated = database.transaction { connection ->
                    val now = connection.createStatement().use { statement ->
                        statement.executeQuery("SELECT CURRENT_TIMESTAMP").use { result ->
                            result.next()
                            result.getTimestamp(1).time
                        }
                    }
                    connection.prepareStatement(
                        """
                        UPDATE dbo.appointments SET checkin_qr_token = ?, checkin_qr_expires_at = ?
                        WHERE id = ? AND status IN ('CHO_KHAM', 'DA_DAT', 'DA_XAC_NHAN')
                          AND patient_id IN (SELECT id FROM dbo.patients WHERE account_id = ?)
                        """.trimIndent()
                    ).use { statement ->
                        statement.setString(1, token)
                        statement.setTimestamp(2, Timestamp(now + 10 * 60 * 1000L))
                        statement.setLong(3, appointmentId)
                        statement.setLong(4, call.accountId())
                        statement.executeUpdate() == 1
                    }
                }
                if (!updated) {
                    call.respond(HttpStatusCode.NotFound, ApiError("Appointment is not available for check-in"))
                } else {
                    call.respond(mapOf("data" to mapOf("qr_payload" to "MEDCARE-QR|T:$token")))
                }
            }
            post("/appointments/check-in") {
                if (!call.requireRole("PATIENT", "DOCTOR", "ADMIN")) return@post
                val payload = call.receive<AppointmentCheckInRequest>().qrPayload.trim()
                val token = payload.removePrefix("MEDCARE-QR|T:")
                    .takeIf { it != payload && it.matches(Regex("[0-9a-f]{32}")) }
                if (token == null) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid check-in QR code"))
                    return@post
                }
                val data = database.transaction { connection ->
                    connection.lockCheckInQueue()
                    val doctorId = if (call.role() == "DOCTOR") {
                        doctorIdForAccount(connection, call.accountId()) ?: return@transaction null
                    } else null
                    val appointmentId = connection.prepareStatement(
                        """
                        SELECT a.id, a.patient_id, a.doctor_id, p.account_id
                        FROM dbo.appointments a JOIN dbo.patients p ON p.id = a.patient_id
                        WHERE a.checkin_qr_token = ? AND a.checkin_qr_expires_at > CURRENT_TIMESTAMP
                          AND a.status IN ('CHO_KHAM', 'DA_DAT', 'DA_XAC_NHAN')
                        """.trimIndent()
                    ).use { statement ->
                        statement.setString(1, token)
                        statement.executeQuery().use { result ->
                            if (!result.next()) return@transaction null
                            val owner = result.getLong("account_id")
                            val allowed = when (call.role()) {
                                "PATIENT" -> !result.wasNull() && owner == call.accountId()
                                "DOCTOR" -> result.getLong("doctor_id") == doctorId
                                "ADMIN" -> true
                                else -> false
                            }
                            if (allowed) result.getLong("id") else null
                        }
                    } ?: return@transaction null
                    val number = connection.queueNumberForToday(appointmentId)
                    val updated = connection.prepareStatement(
                        """
                        UPDATE dbo.appointments SET status = 'DA_CHECK_IN', checked_in_at = ?, queue_number = ?,
                            checkin_qr_token = NULL, checkin_qr_expires_at = NULL
                        WHERE id = ? AND checkin_qr_token = ? AND checkin_qr_expires_at > CURRENT_TIMESTAMP
                          AND status IN ('CHO_KHAM', 'DA_DAT', 'DA_XAC_NHAN')
                        """.trimIndent()
                    ).use { statement ->
                        statement.setTimestamp(1, Timestamp.valueOf(clinicNow()))
                        statement.setInt(2, number)
                        statement.setLong(3, appointmentId)
                        statement.setString(4, token)
                        statement.executeUpdate() == 1
                    }
                    if (!updated) return@transaction null
                    connection.prepareStatement("SELECT $APPOINTMENT_COLUMNS FROM dbo.appointments WHERE id = ?").use { statement ->
                        statement.setLong(1, appointmentId)
                        statement.executeQuery().use { result -> result.next(); result.appointment() }
                    }
                }
                if (data == null) {
                    call.respond(HttpStatusCode.NotFound, ApiError("QR code is invalid, expired or unavailable"))
                } else {
                    call.respond(mapOf("data" to data))
                }
            }
            put("/appointments/{appointmentId}/cancel") {
                if (!call.requireRole("PATIENT")) return@put
                val appointmentId = call.parameters["appointmentId"]?.toLongOrNull()
                if (appointmentId == null || appointmentId <= 0) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid appointment id"))
                    return@put
                }
                val data = database.transaction { connection ->
                    connection.lockAvailability()
                    val updated = connection.prepareStatement(
                        """
                        UPDATE dbo.appointments
                        SET status = 'DA_HUY', checkin_qr_token = NULL, checkin_qr_expires_at = NULL
                        WHERE id = ? AND status IN ('CHO_KHAM', 'DA_DAT', 'DA_XAC_NHAN')
                          AND patient_id IN (SELECT id FROM dbo.patients WHERE account_id = ?)
                        """.trimIndent()
                    ).use { statement ->
                        statement.setLong(1, appointmentId)
                        statement.setLong(2, call.accountId())
                        statement.executeUpdate() == 1
                    }
                    if (!updated) return@transaction null
                    connection.prepareStatement("SELECT $APPOINTMENT_COLUMNS FROM dbo.appointments WHERE id = ?").use { statement ->
                        statement.setLong(1, appointmentId)
                        statement.executeQuery().use { result -> result.next(); result.appointment() }
                    }
                }
                if (data == null) call.respond(HttpStatusCode.Conflict, ApiError("Appointment cannot be cancelled"))
                else call.respond(mapOf("data" to data))
            }
            put("/appointments/{appointmentId}/status") {
                if (!call.requireRole("DOCTOR", "ADMIN")) return@put
                val appointmentId = call.parameters["appointmentId"]!!.toLong()
                val request = call.receive<AppointmentStatusRequest>()
                val status = request.status.trim().uppercase()
                if (status !in setOf("DA_CHECK_IN", "DANG_KHAM", "HOAN_THANH", "DA_HUY")) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Invalid appointment status"))
                    return@put
                }
                // Quầy tiếp đón chỉ check-in hoặc hủy hộ; khám bệnh là việc của bác sĩ.
                if (status in setOf("DANG_KHAM", "HOAN_THANH") && !call.requireRole("DOCTOR")) return@put
                val data = database.transaction { connection ->
                    if (status == "DA_CHECK_IN") connection.lockCheckInQueue() else connection.settleAbsences()
                    val doctorId = if (call.role() == "DOCTOR") {
                        connection.requireDoctor(call.accountId())
                    } else {
                        null
                    }
                    val existingStatus = connection.prepareStatement(
                        """
                        SELECT status
                        FROM dbo.appointments
                        WHERE id = ? AND (CAST(? AS BIGINT) IS NULL OR doctor_id = ?)
                        """.trimIndent()
                    ).use { statement ->
                        statement.setLong(1, appointmentId)
                        statement.setObject(2, doctorId)
                        statement.setObject(3, doctorId)
                        statement.executeQuery().use { result ->
                            if (result.next()) result.getString(1) else null
                        }
                    } ?: return@transaction null
                    val allowed = when (status) {
                        "DA_CHECK_IN" -> existingStatus in setOf("DA_XAC_NHAN", "DA_DAT", "CHO_KHAM")
                        "DANG_KHAM" -> existingStatus == "DA_CHECK_IN"
                        "HOAN_THANH" -> existingStatus == "DANG_KHAM"
                        "DA_HUY" -> existingStatus in setOf(
                            "DA_XAC_NHAN",
                            "DA_DAT",
                            "CHO_KHAM",
                            "DA_CHECK_IN",
                            "DANG_KHAM"
                        )
                        else -> false
                    }
                    if (!allowed) fail(HttpStatusCode.Conflict, "Lượt khám vừa đổi trạng thái. Vui lòng tải lại hàng đợi.")
                    if (status == "HOAN_THANH" && connection.select(
                            "SELECT 1 FROM dbo.encounters WHERE appointment_id = ? AND status = 'COMPLETED' AND diagnosis IS NOT NULL",
                            appointmentId
                        ) { true }.isEmpty()
                    ) fail(HttpStatusCode.Conflict, "Chưa có chẩn đoán. Mở phiếu khám và bấm Hoàn tất khám.")
                    if (status == "DA_CHECK_IN") {
                        connection.execute(
                            "UPDATE dbo.appointments SET status = ?, checked_in_at = COALESCE(checked_in_at, ?), queue_number = ? WHERE id = ?",
                            status, clinicNow(), connection.queueNumberForToday(appointmentId), appointmentId
                        )
                    } else {
                        connection.execute(
                            "UPDATE dbo.appointments SET status = ?, absent_until = NULL, checkin_qr_token = NULL WHERE id = ?",
                            status, appointmentId
                        )
                    }
                    connection.audit(call.accountId(), "APPOINTMENT_$status", "APPOINTMENT", appointmentId, "Từ $existingStatus sang $status")
                    connection.prepareStatement(
                        "SELECT $APPOINTMENT_COLUMNS FROM dbo.appointments WHERE id = ?"
                    ).use { statement ->
                        statement.setLong(1, appointmentId)
                        statement.executeQuery().use { result ->
                            result.next()
                            result.appointment()
                        }
                    }
                }
                if (data == null) {
                    call.respond(HttpStatusCode.NotFound, ApiError("Appointment not found"))
                } else {
                    call.respond(mapOf("data" to data))
                }
            }
            get("/doctors/appointments") {
                if (!call.requireRole("DOCTOR", "ADMIN")) return@get
                val doctorId = database.query { connection -> doctorIdForAccount(connection, call.accountId()) }
                if (call.role() == "DOCTOR" && doctorId == null) fail(HttpStatusCode.Forbidden, "Tài khoản chưa có hồ sơ bác sĩ.")
                val data = database.transaction { connection ->
                    connection.settleAbsences()
                    connection.prepareStatement(
                        """
                        SELECT $APPOINTMENT_COLUMNS_A, p.full_name AS patient_name, d.full_name AS doctor_name, d.specialty AS doctor_specialty
                        FROM dbo.appointments a JOIN dbo.patients p ON p.id=a.patient_id
                        JOIN dbo.doctors d ON d.id=a.doctor_id
                        ${if (doctorId == null) "" else "WHERE a.doctor_id = ?"} ORDER BY a.appointment_time DESC
                        """.trimIndent()
                    ).use { s ->
                        if (doctorId != null) s.setLong(1, doctorId)
                        s.executeQuery().use { r ->
                            buildList {
                                while (r.next()) add(
                                    AppointmentDetailsDto(
                                        r.appointment(), r.getString("patient_name"),
                                        r.getString("doctor_name"), r.optionalString("doctor_specialty")
                                    )
                                )
                            }
                        }
                    }
                }
                call.respond(mapOf("items" to data))
            }
            get("/doctors/patient-accounts") {
                if (!call.requireRole("DOCTOR", "ADMIN")) return@get
                val data = database.query { connection ->
                    connection.prepareStatement(
                        """
                        SELECT a.id AS user_account_id, a.username,
                               COALESCE(p.full_name, a.username) AS display_name,
                               p.id, p.account_id, p.medical_record_code, p.full_name,
                               p.identity_card, p.date_of_birth, p.gender, p.phone, p.address
                        FROM dbo.accounts a
                        JOIN dbo.roles r ON r.id = a.role_id
                        LEFT JOIN dbo.patients p ON p.account_id = a.id
                        WHERE r.code = 'PATIENT' AND a.active = 1
                        ORDER BY display_name ASC
                        """.trimIndent()
                    ).use { statement ->
                        statement.executeQuery().use { rows ->
                            buildList {
                                while (rows.next()) {
                                    add(
                                        DoctorPatientAccountDto(
                                            accountId = rows.getLong("user_account_id"),
                                            username = rows.getString("username"),
                                            displayName = rows.getString("display_name"),
                                            patient = if (rows.getObject("id") == null) null else rows.patient()
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                call.respond(mapOf("items" to data))
            }
            post("/doctors/patient-accounts/{accountId}/profile") {
                if (!call.requireRole("DOCTOR", "ADMIN")) return@post
                val accountId = call.parameters["accountId"]?.toLongOrNull()
                if (accountId == null || accountId <= 0L) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Tài khoản bệnh nhân không hợp lệ."))
                    return@post
                }
                val request = call.receive<PatientUpdateRequest>()
                val fullName = request.fullName.trim()
                val identityCard = request.identityCard?.trim()?.ifEmpty { null }
                val dateOfBirthValue = request.dateOfBirth?.trim()?.takeIf { it.isNotEmpty() }
                val gender = request.gender?.trim()?.ifEmpty { null }
                val phone = request.phone?.trim()?.ifEmpty { null }
                val address = request.address?.trim()?.ifEmpty { null }
                val validationError = ProfileCheck.requiredNameError(fullName, "Họ và tên bệnh nhân")
                    ?: ProfileCheck.identityCardError(identityCard)
                    ?: ProfileCheck.dateOfBirthError(dateOfBirthValue)
                    ?: ProfileCheck.genderError(gender)
                    ?: ProfileCheck.phoneError(phone)
                    ?: address?.takeIf { it.length > 300 }?.let { "Địa chỉ không được vượt quá 300 ký tự." }
                if (validationError != null) {
                    call.respond(HttpStatusCode.BadRequest, ApiError(validationError))
                    return@post
                }
                val accountIsPatient = database.query { connection ->
                    connection.prepareStatement(
                        """
                        SELECT a.active, r.code AS role_code
                        FROM dbo.accounts a
                        JOIN dbo.roles r ON r.id = a.role_id
                        WHERE a.id = ?
                        """.trimIndent()
                    ).use { statement ->
                        statement.setLong(1, accountId)
                        statement.executeQuery().use { rows ->
                            rows.next() && rows.getInt("active") == 1 && rows.getString("role_code") == "PATIENT"
                        }
                    }
                }
                if (!accountIsPatient) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Chỉ có thể liên kết tài khoản bệnh nhân đang hoạt động."))
                    return@post
                }

                val existingPatient = database.query { connection ->
                    connection.prepareStatement(
                        "SELECT * FROM dbo.patients WHERE account_id = ?"
                    ).use { statement ->
                        statement.setLong(1, accountId)
                        statement.executeQuery().use { rows ->
                            if (rows.next()) rows.patient() else null
                        }
                    }
                }
                if (existingPatient != null) {
                    call.respond(LinkedPatientResponse(existingPatient, false))
                    return@post
                }

                if (identityCard != null) {
                    val identityCardExists = database.query { connection ->
                        connection.prepareStatement(
                            "SELECT 1 FROM dbo.patients WHERE identity_card = ?"
                        ).use { statement ->
                            statement.setString(1, identityCard)
                            statement.executeQuery().use { it.next() }
                        }
                    }
                    if (identityCardExists) {
                        call.respond(HttpStatusCode.Conflict, ApiError("Số CCCD đã tồn tại trên hệ thống."))
                        return@post
                    }
                }

                val dateOfBirth = dateOfBirthValue?.let(LocalDate::parse)

                val (patient, created) = database.transaction { connection ->
                    val linkedPatient = connection.prepareStatement(
                        "SELECT * FROM dbo.patients WHERE account_id = ?"
                    ).use { statement ->
                        statement.setLong(1, accountId)
                        statement.executeQuery().use { rows ->
                            if (rows.next()) rows.patient() else null
                        }
                    }
                    if (linkedPatient != null) {
                        return@transaction linkedPatient to false
                    }

                    val medicalRecordCode = "MR-${UUID.randomUUID().toString().take(8).uppercase()}"
                    val patientId = connection.generatedId(
                        """
                        INSERT INTO dbo.patients
                            (account_id, medical_record_code, full_name, identity_card, date_of_birth, gender, phone, address)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent()
                    ) { statement ->
                        statement.setLong(1, accountId)
                        statement.setString(2, medicalRecordCode)
                        statement.setString(3, fullName)
                        statement.setString(4, identityCard)
                        statement.setDate(5, dateOfBirth?.let(java.sql.Date::valueOf))
                        statement.setString(6, request.gender?.trim()?.ifEmpty { null })
                        statement.setString(7, phone)
                        statement.setString(8, request.address?.trim()?.ifEmpty { null })
                    }
                    val createdPatient = connection.prepareStatement(
                        "SELECT * FROM dbo.patients WHERE id = ?"
                    ).use { statement ->
                        statement.setLong(1, patientId)
                        statement.executeQuery().use { rows ->
                            check(rows.next()) { "Patient profile was not created." }
                            rows.patient()
                        }
                    }
                    createdPatient to true
                }
                call.respond(
                    if (created) HttpStatusCode.Created else HttpStatusCode.OK,
                    LinkedPatientResponse(patient, created)
                )
            }
            get("/doctors/patients/search") {
                if (!call.requireRole("DOCTOR", "ADMIN")) return@get
                val query = call.request.queryParameters["q"]?.trim().orEmpty()
                val patients = database.query { connection ->
                    val sql = if (query.isBlank()) {
                        "SELECT * FROM dbo.patients ORDER BY full_name ASC"
                    } else {
                        """
                        SELECT * FROM dbo.patients
                        WHERE LOWER(COALESCE(medical_record_code, '')) LIKE LOWER(?)
                           OR LOWER(COALESCE(full_name, '')) LIKE LOWER(?)
                           OR LOWER(COALESCE(identity_card, '')) LIKE LOWER(?)
                           OR LOWER(COALESCE(phone, '')) LIKE LOWER(?)
                        ORDER BY full_name ASC
                        """.trimIndent()
                    }
                    connection.prepareStatement(sql).use { statement ->
                        if (query.isNotBlank()) {
                            val pattern = "%$query%"
                            repeat(4) { statement.setString(it + 1, pattern) }
                        }
                        statement.executeQuery().use { rows ->
                            buildList { while (rows.next()) add(rows.patient()) }
                        }
                    }
                }
                call.respond(mapOf("items" to patients))
            }
            get("/doctors/patients/overviews") {
                if (!call.requireRole("DOCTOR", "ADMIN")) return@get
                val patients = database.query { connection ->
                    connection.prepareStatement("SELECT * FROM dbo.patients ORDER BY id").use { s ->
                        s.executeQuery().use { r -> buildList { while (r.next()) add(r.patient()) } }
                    }
                }
                val data = patients.map { patient ->
                    DoctorPatientOverviewDto(
                        patient = patient,
                        allergies = allergies(database, patient.id),
                        latestAppointment = appointments(database, patient.id, null).firstOrNull(),
                        latestEncounter = encounters(database, patient.id).firstOrNull()
                    )
                }
                call.respond(mapOf("items" to data))
            }
            route("/prescriptions/{prescriptionId}") {
                put {
                    if (!call.requireRole("DOCTOR")) return@put
                    val id = call.parameters["prescriptionId"]!!.toLong()
                    val request = call.receive<PrescriptionRequest>()
                    val start = request.validate()
                    val updated = database.query { connection ->
                        connection.prepareStatement(
                            """
                            UPDATE dbo.prescriptions SET medicine=?, dosage=?, instructions=?,
                                start_date=COALESCE(?, start_date), duration_days=? WHERE id=? AND doctor_id=?
                            """.trimIndent()
                        ).use { s ->
                            s.setString(1, request.medicine.trim()); s.setString(2, request.dosage)
                            s.setString(3, request.instructions); s.setDate(4, start?.let(java.sql.Date::valueOf))
                            if (request.durationDays == null) s.setNull(5, java.sql.Types.INTEGER) else s.setInt(5, request.durationDays)
                            s.setLong(6, id); s.setLong(7, connection.requireDoctor(call.accountId())); s.executeUpdate()
                        }
                    }
                    if (updated != 1) fail(HttpStatusCode.NotFound, "Không tìm thấy thuốc trong đơn của bạn.")
                    call.respond(mapOf("data" to prescription(database, id)!!))
                }
                delete {
                    if (!call.requireRole("DOCTOR")) return@delete
                    val id = call.parameters["prescriptionId"]!!.toLong()
                    val deleted = database.query { connection ->
                        connection.execute(
                            "DELETE FROM dbo.prescriptions WHERE id = ? AND doctor_id = ?", id, connection.requireDoctor(call.accountId())
                        )
                    }
                    if (deleted != 1) fail(HttpStatusCode.NotFound, "Không tìm thấy thuốc trong đơn của bạn.")
                    call.respond(mapOf("data" to mapOf("deleted" to true)))
                }
            }
            route("/admin") {
                get("/accounts") {
                    if (!call.requireRole("ADMIN")) return@get
                    call.respond(mapOf("items" to accounts(database)))
                }
                post("/accounts") {
                    if (!call.requireRole("ADMIN")) return@post
                    val request = call.receive<AccountRequest>()
                    val username = request.username.trim()
                    val identifier = request.identifier.trim()
                    val displayName = request.displayName.trim()
                    val roleCode = request.role.trim().uppercase()
                    val profileCode = request.profileCode?.trim().orEmpty()
                    val specialty = request.specialty?.trim().orEmpty()
                    if (roleCode !in setOf("PATIENT", "DOCTOR", "ADMIN")) {
                        call.respond(HttpStatusCode.BadRequest, ApiError("Vai trò tài khoản không hợp lệ."))
                        return@post
                    }
                    val accountError = ProfileCheck.requiredNameError(displayName)
                        ?: ProfileCheck.usernameError(username)
                        ?: ProfileCheck.identifierError(identifier)
                        ?: if (request.password.length !in 8..128) "Mật khẩu phải có từ 8 đến 128 ký tự." else null
                        ?: ProfileCheck.recordCodeError(profileCode, if (roleCode == "DOCTOR") "Mã hành nghề" else "Mã hồ sơ")
                        ?: if (roleCode == "DOCTOR") {
                            if (profileCode.isEmpty()) "Mã hành nghề không được để trống."
                            else ProfileCheck.specialtyError(specialty)
                        } else null
                    if (accountError != null) {
                        call.respond(HttpStatusCode.BadRequest, ApiError(accountError))
                        return@post
                    }
                    val duplicate = database.query { connection ->
                        connection.prepareStatement(
                            "SELECT 1 FROM dbo.accounts WHERE LOWER(username)=LOWER(?) OR LOWER(identifier)=LOWER(?)"
                        ).use { s ->
                            s.setString(1, username); s.setString(2, identifier)
                            s.executeQuery().use { r -> r.next() }
                        }
                    }
                    if (duplicate) {
                        call.respond(HttpStatusCode.Conflict, ApiError("Tên đăng nhập hoặc mã định danh đã tồn tại."))
                        return@post
                    }
                    val newAccountId = database.transaction { connection ->
                        val roleId = connection.prepareStatement("SELECT id FROM dbo.roles WHERE code=?").use { s ->
                            s.setString(1, roleCode); s.executeQuery().use { r -> if (r.next()) r.getLong(1) else error("Invalid role") }
                        }
                        val accountId = connection.generatedId(
                            """
                            INSERT INTO dbo.accounts(role_id, username, identifier, password_hash, active)
                            VALUES (?, ?, ?, ?, ?)
                            """.trimIndent()
                        ) { s ->
                            s.setLong(1, roleId); s.setString(2, username); s.setString(3, identifier)
                            s.setString(4, sha256(request.password)); s.setInt(5, 1)
                        }
                        if (roleCode == "PATIENT") {
                            connection.prepareStatement(
                                "INSERT INTO dbo.patients(account_id, medical_record_code, full_name) VALUES (?, ?, ?)"
                            ).use { s ->
                                s.setLong(1, accountId); s.setString(2, request.profileCode?.takeIf { it.isNotBlank() } ?: "MR-$identifier")
                                s.setString(3, request.displayName.trim()); s.executeUpdate()
                            }
                        } else if (roleCode == "DOCTOR") {
                            connection.prepareStatement(
                                "INSERT INTO dbo.doctors(account_id, license_code, full_name, specialty) VALUES (?, ?, ?, ?)"
                            ).use { s ->
                                s.setLong(1, accountId); s.setString(2, request.profileCode!!.trim())
                                s.setString(3, request.displayName.trim()); s.setString(4, request.specialty!!.trim()); s.executeUpdate()
                            }
                        }
                        accountId
                    }
                    call.respond(HttpStatusCode.Created, mapOf("data" to account(database, newAccountId)))
                }
                post("/accounts/{targetAccountId}/status") {
                    if (!call.requireRole("ADMIN")) return@post
                    val id = call.parameters["targetAccountId"]!!.toLong()
                    val request = call.receive<StatusRequest>()
                    if (id == call.accountId() && !request.active) fail(HttpStatusCode.Conflict, "Không thể tự khóa tài khoản đang đăng nhập.")
                    database.query { connection ->
                        connection.prepareStatement("UPDATE dbo.accounts SET active=? WHERE id=?").use { s ->
                            s.setInt(1, if (request.active) 1 else 0); s.setLong(2, id); s.executeUpdate()
                        }
                    }
                    call.respond(mapOf("data" to mapOf("active" to request.active)))
                }
                get("/audit-logs") {
                    if (!call.requireRole("ADMIN")) return@get
                    val data = database.query { connection ->
                        connection.prepareStatement(
                            """
                            SELECT l.id, l.account_id,
                                   COALESCE(p.full_name, d.full_name, a.identifier, N'Hệ thống') AS actor_name,
                                   l.action, l.entity_type, l.entity_id, l.details, l.created_at
                            FROM dbo.audit_logs l
                            LEFT JOIN dbo.accounts a ON a.id=l.account_id
                            LEFT JOIN dbo.patients p ON p.account_id=a.id
                            LEFT JOIN dbo.doctors d ON d.account_id=a.id
                            ORDER BY l.id DESC
                            """.trimIndent()
                        ).use { s -> s.executeQuery().use { r ->
                            buildList {
                                while (r.next()) add(
                                    AuditLogDto(
                                        r.getLong("id"), r.optionalLong("account_id"), r.optionalString("actor_name"),
                                        r.getString("action"), r.getString("entity_type"), r.optionalString("entity_id"),
                                        r.optionalString("details"), r.isoDateTime("created_at") ?: r.getString("created_at")
                                    )
                                )
                            }
                        } }
                    }
                    call.respond(mapOf("items" to data))
                }
            }
        }
    }
}

private fun patient(database: Database, id: Long): PatientDto? = database.query { c ->
    c.prepareStatement("SELECT * FROM dbo.patients WHERE id=?").use { s ->
        s.setLong(1, id); s.executeQuery().use { r -> if (r.next()) r.patient() else null }
    }
}

private fun account(database: Database, id: Long): AccountDto = database.query { c ->
    c.prepareStatement(
        """
        SELECT a.id AS account_id, a.username, a.identifier, r.code AS role_code, r.name AS role_name,
               COALESCE(p.full_name, d.full_name, a.username) AS display_name, a.active
        FROM dbo.accounts a JOIN dbo.roles r ON r.id=a.role_id
        LEFT JOIN dbo.patients p ON p.account_id=a.id LEFT JOIN dbo.doctors d ON d.account_id=a.id
        WHERE a.id=?
        """.trimIndent()
    ).use { s -> s.setLong(1, id); s.executeQuery().use { r -> r.next(); r.account() } }
}

/** Lấy số cho lịch của hôm nay; giữ số cũ nếu đã có. Gọi sau khi khóa hàng đợi. */
private fun Connection.queueNumberForToday(appointmentId: Long): Int {
    val visit = select("SELECT $APPOINTMENT_COLUMNS FROM dbo.appointments WHERE id = ?", appointmentId) { it.appointment() }.first()
    val day = LocalDateTime.parse(visit.time).toLocalDate()
    if (day != clinicNow().toLocalDate()) fail(HttpStatusCode.Conflict, "Chỉ check-in được trong ngày khám.")
    return visit.queueNumber ?: nextQueueNumber(visit.doctorId, day)
}

/** Kiểm tra đơn và trả về ngày bắt đầu uống, nếu có. */
private fun PrescriptionRequest.validate(): LocalDate? {
    if (medicine.isBlank() || medicine.length > 300 || (dosage?.length ?: 0) > 300 || (instructions?.length ?: 0) > 1000) {
        fail(HttpStatusCode.BadRequest, "Tên thuốc hoặc hướng dẫn không hợp lệ.")
    }
    if (durationDays != null && durationDays !in 1..365) fail(HttpStatusCode.BadRequest, "Số ngày uống phải từ 1 đến 365.")
    return startDate?.let {
        runCatching { LocalDate.parse(it) }.getOrNull() ?: fail(HttpStatusCode.BadRequest, "Ngày bắt đầu uống không hợp lệ.")
    }
}

internal fun doctorIdForAccount(connection: Connection, accountId: Long): Long? =
    connection.prepareStatement("SELECT id FROM dbo.doctors WHERE account_id=?").use { s ->
        s.setLong(1, accountId); s.executeQuery().use { r -> if (r.next()) r.getLong(1) else null }
    }

private fun appointments(database: Database, patientId: Long, doctorId: Long?): List<AppointmentDto> = database.query { c ->
    val sql = if (doctorId == null) "SELECT $APPOINTMENT_COLUMNS FROM dbo.appointments WHERE patient_id=? ORDER BY appointment_time DESC"
    else "SELECT $APPOINTMENT_COLUMNS FROM dbo.appointments WHERE doctor_id=? ORDER BY appointment_time DESC"
    c.prepareStatement(sql).use { s ->
        s.setLong(1, doctorId ?: patientId); s.executeQuery().use { r -> buildList { while (r.next()) add(r.appointment()) } }
    }
}

private fun patientAppointments(database: Database, patientId: Long): List<AppointmentDto> = database.transaction { c ->
    c.settleAbsences()
    c.prepareStatement(
        """
        SELECT $APPOINTMENT_COLUMNS_A, p.full_name AS patient_name, d.full_name AS doctor_name, d.specialty AS doctor_specialty
        FROM dbo.appointments a
        JOIN dbo.patients p ON p.id=a.patient_id
        JOIN dbo.doctors d ON d.id=a.doctor_id
        WHERE a.patient_id=? ORDER BY a.appointment_time DESC
        """.trimIndent()
    ).use { s ->
        s.setLong(1, patientId)
        s.executeQuery().use { r ->
            buildList {
                while (r.next()) {
                    add(
                        r.appointment().copy(
                            patientName = r.getString("patient_name"),
                            doctorName = r.getString("doctor_name"),
                            doctorSpecialty = r.optionalString("doctor_specialty")
                        )
                    )
                }
            }
        }
    }
}

private fun encounters(database: Database, patientId: Long): List<EncounterDto> = database.query { c ->
    c.prepareStatement("SELECT * FROM dbo.encounters WHERE patient_id=? ORDER BY encounter_time DESC").use { s ->
        s.setLong(1, patientId); s.executeQuery().use { r -> buildList { while (r.next()) add(r.encounter()) } }
    }
}

private fun results(database: Database, patientId: Long): List<LabResultDto> = database.query { c ->
    c.prepareStatement("SELECT * FROM dbo.results WHERE patient_id=? ORDER BY result_time DESC").use { s ->
        s.setLong(1, patientId); s.executeQuery().use { r -> buildList { while (r.next()) add(r.labResult()) } }
    }
}

private fun labOrders(database: Database, patientId: Long): List<LabOrderDto> = database.query { c ->
    val fullSql =
        """
        SELECT o.id AS order_id, o.order_code, o.order_type, o.description, o.status AS order_status,
               d.full_name AS doctor_name, r.id AS result_id, r.result_code, r.patient_id AS result_patient_id,
               r.result_value, r.unit, r.reference_range, r.status AS result_status, r.result_time, r.image_ref, o.encounter_id
        FROM dbo.orders o JOIN dbo.doctors d ON d.id=o.doctor_id
        LEFT JOIN dbo.results r ON r.order_id=o.id
        WHERE o.patient_id=? ORDER BY o.id DESC
        """.trimIndent()
    val coreSql =
        """
        SELECT o.id AS order_id, o.order_code, o.order_type, o.description, o.status AS order_status,
               d.full_name AS doctor_name, r.id AS result_id, r.result_code, r.patient_id AS result_patient_id,
               r.result_value, r.unit, r.reference_range, r.status AS result_status, r.result_time
        FROM dbo.orders o JOIN dbo.doctors d ON d.id=o.doctor_id
        LEFT JOIN dbo.results r ON r.order_id=o.id
        WHERE o.patient_id=? ORDER BY o.id DESC
        """.trimIndent()
    val readRows: (String) -> List<LabOrderDto> = { sql ->
        c.prepareStatement(sql).use { s ->
            s.setLong(1, patientId)
            s.executeQuery().use { r ->
            buildList {
                while (r.next()) {
                    val result = r.getLong("result_id").let {
                        if (r.wasNull()) null else LabResultDto(
                            it, r.getString("result_code"), r.getLong("order_id"),
                            r.getLong("result_patient_id"), r.optionalString("result_value"),
                            r.optionalString("unit"), r.optionalString("reference_range"),
                            r.getString("result_status"), r.isoDateTime("result_time"),
                            r.optionalString("image_ref")
                        )
                    }
                    add(LabOrderDto(r.getLong("order_id"), r.getString("order_code"), r.getString("order_type"),
                        r.getString("description"), r.getString("order_status"), r.getString("doctor_name"), result,
                        if (sql == fullSql) r.optionalLong("encounter_id") else null))
                }
            }
            }
        }
    }
    try {
        readRows(fullSql)
    } catch (_: java.sql.SQLException) {
        readRows(coreSql)
    }
}

private fun prescriptions(database: Database, patientId: Long): List<PrescriptionDto> = database.query { c ->
    c.prepareStatement(
        """
        SELECT p.*, d.full_name AS doctor_name FROM dbo.prescriptions p
        JOIN dbo.doctors d ON d.id=p.doctor_id WHERE p.patient_id=? ORDER BY p.id DESC
        """.trimIndent()
    ).use { s -> s.setLong(1, patientId); s.executeQuery().use { r -> buildList { while (r.next()) add(r.prescription()) } } }
}

private fun createPrescription(
    database: Database,
    patientId: Long,
    request: PrescriptionRequest,
    accountId: Long,
    notifications: NotificationService
): PrescriptionDto = database.transaction { c ->
    val start = request.validate()
    val doctorId = c.requireDoctor(accountId)
    val encounterId = c.openEncounter(patientId, accountId, request.appointmentId, notifications)
    val now = clinicNow()
    val id = c.generatedId(
        """
        INSERT INTO dbo.prescriptions
            (prescription_code, encounter_id, patient_id, doctor_id, medicine, dosage, instructions,
             prescribed_at, start_date, duration_days)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """.trimIndent()
    ) { s ->
        s.setString(1, newCode("RX")); s.setLong(2, encounterId); s.setLong(3, patientId); s.setLong(4, doctorId)
        s.setString(5, request.medicine.trim()); s.setString(6, request.dosage); s.setString(7, request.instructions)
        s.setTimestamp(8, Timestamp.valueOf(now)); s.setDate(9, java.sql.Date.valueOf(start ?: now.toLocalDate()))
        if (request.durationDays == null) s.setNull(10, java.sql.Types.INTEGER) else s.setInt(10, request.durationDays)
    }
    c.prepareStatement(
        "SELECT p.*, d.full_name AS doctor_name FROM dbo.prescriptions p JOIN dbo.doctors d ON d.id=p.doctor_id WHERE p.id=?"
    ).use { s -> s.setLong(1, id); s.executeQuery().use { r -> r.next(); r.prescription() } }
}

private fun prescription(database: Database, id: Long): PrescriptionDto? = database.query { c ->
    c.prepareStatement(
        "SELECT p.*, d.full_name AS doctor_name FROM dbo.prescriptions p JOIN dbo.doctors d ON d.id=p.doctor_id WHERE p.id=?"
    ).use { s -> s.setLong(1, id); s.executeQuery().use { r -> if (r.next()) r.prescription() else null } }
}

private fun allergies(database: Database, patientId: Long): List<AllergyDto> = database.query { c ->
    c.prepareStatement(
        """
        SELECT a.*, d.full_name AS confirmed_by_doctor_name FROM dbo.allergies a
        LEFT JOIN dbo.doctors d ON d.id=a.confirmed_by_doctor_id WHERE a.patient_id=? ORDER BY a.id
        """.trimIndent()
    ).use { s -> s.setLong(1, patientId); s.executeQuery().use { r ->
        buildList {
            while (r.next()) add(AllergyDto(r.getLong("id"), r.getLong("patient_id"), r.getString("substance"),
                r.optionalString("reaction"), r.getString("severity"), r.optionalString("source"),
                r.optionalString("confirmed_by_doctor_name"), r.optionalString("status")))
        }
    } }
}

private fun charges(database: Database, patientId: Long): List<ChargeDto> = database.query { c ->
    c.prepareStatement("SELECT * FROM dbo.charges WHERE patient_id=? ORDER BY id DESC").use { s ->
        s.setLong(1, patientId); s.executeQuery().use { r -> buildList {
            while (r.next()) add(r.charge())
        } }
    }
}

private fun accounts(database: Database): List<AccountDto> = database.query { c ->
    c.prepareStatement(
        """
        SELECT a.id AS account_id, a.username, a.identifier, r.code AS role_code, r.name AS role_name,
               COALESCE(p.full_name, d.full_name, a.username) AS display_name, a.active
        FROM dbo.accounts a JOIN dbo.roles r ON r.id=a.role_id
        LEFT JOIN dbo.patients p ON p.account_id=a.id LEFT JOIN dbo.doctors d ON d.account_id=a.id
        ORDER BY a.id
        """.trimIndent()
    ).use { s -> s.executeQuery().use { r -> buildList { while (r.next()) add(r.account()) } } }
}
