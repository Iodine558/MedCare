package com.example

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import java.io.File
import java.sql.DriverManager
import kotlin.test.*

class ServerTest {

    @Test
    fun `patient appointment payload retains flat fields and includes doctor details`() {
        val appointment = AppointmentDto(
            id = 42,
            code = "APT-TEST-042",
            patientId = 1,
            doctorId = 2,
            time = "2026-12-15T10:00:00",
            status = "CHO_KHAM",
            patientName = "Test patient",
            doctorName = "Test doctor",
            doctorSpecialty = "Test specialty"
        )

        val item = Json.parseToJsonElement(Json.encodeToString(appointment)).jsonObject

        assertEquals("42", item["id"]!!.jsonPrimitive.content)
        assertEquals("2", item["doctor_id"]!!.jsonPrimitive.content)
        assertEquals("Test doctor", item["doctor_name"]!!.jsonPrimitive.content)
        assertEquals("Test specialty", item["doctor_specialty"]!!.jsonPrimitive.content)
    }

    @Test
    fun `doctor patient overview payload serializes nested typed collections`() {
        val overview = DoctorPatientOverviewDto(
            patient = PatientDto(
                id = 1,
                medicalRecordCode = "MR-TEST-001",
                fullName = "Test patient"
            ),
            allergies = listOf(
                AllergyDto(id = 1, patientId = 1, substance = "Test", severity = "Low")
            ),
            latestAppointment = AppointmentDto(
                id = 1,
                code = "APT-TEST-001",
                patientId = 1,
                doctorId = 2,
                time = "2026-12-15T10:00:00",
                status = "CHO_KHAM"
            ),
            latestEncounter = EncounterDto(
                id = 1,
                code = "ENC-TEST-001",
                patientId = 1,
                doctorId = 2,
                time = "2026-12-15T10:00:00",
                status = "COMPLETED"
            )
        )

        val encoded = Json.encodeToString(mapOf("items" to listOf(overview)))

        assertTrue(encoded.contains("\"latest_appointment\""))
        assertTrue(encoded.contains("\"latest_encounter\""))
    }

    @Test
    fun `test root endpoint`() = testApplication {
        environment {
            config = MapApplicationConfig(
                "database.jdbcUrl" to "jdbc:sqlserver://localhost\\SQLEXPRESS;databaseName=MedCare",
                "database.driver" to "com.microsoft.sqlserver.jdbc.SQLServerDriver",
                "jwt.issuer" to "medcare-server",
                "jwt.audience" to "medcare-android",
                "jwt.realm" to "MedCare API"
            )
        }
        application {
            rootModule()
        }
        // verify server root returns 200
        assertEquals(HttpStatusCode.OK, client.get("/").status)
    }

    @Test
    fun `result endpoints reject unauthorized roles before querying`() = testApplication {
        environment {
            config = MapApplicationConfig(
                "database.jdbcUrl" to "jdbc:sqlserver://localhost\\SQLEXPRESS;databaseName=MedCare",
                "database.driver" to "com.microsoft.sqlserver.jdbc.SQLServerDriver",
                "jwt.issuer" to "medcare-server",
                "jwt.audience" to "medcare-android",
                "jwt.realm" to "MedCare API",
                "jwt.secret" to "result-authorization-test-secret"
            )
        }
        application { rootModule() }
        val token = JWT.create()
            .withIssuer("medcare-server")
            .withAudience("medcare-android")
            .withClaim("account_id", 1L)
            .withClaim("role", "OTHER")
            .sign(Algorithm.HMAC256("result-authorization-test-secret"))
        for (endpoint in listOf("lab-orders", "results")) {
            val path = "/patients/1/$endpoint"
            assertEquals(HttpStatusCode.Unauthorized, client.get(path).status)
            assertEquals(HttpStatusCode.Forbidden, client.get(path) {
                header("Authorization", "Bearer $token")
            }.status)
        }
    }

    @Test
    fun `postgres demo supports login booking and check in`() {
        val url = System.getenv("MEDCARE_TEST_POSTGRES_URL")
        val user = System.getenv("MEDCARE_TEST_POSTGRES_USER")
        val password = System.getenv("MEDCARE_TEST_POSTGRES_PASSWORD")
        assumeTrue("A disposable seeded PostgreSQL test database is required", url != null && user != null && password != null)
        DriverManager.getConnection(url!!, user!!, password!!).use { connection ->
            File("database/notifications-postgresql.sql").readText().split(';')
                .filter { it.isNotBlank() }
                .forEach { sql -> connection.createStatement().use { it.execute(sql) } }
        }

        testApplication {
            environment {
                config = MapApplicationConfig(
                    "database.jdbcUrl" to url!!,
                    "database.username" to user!!,
                    "database.password" to password!!,
                    "jwt.issuer" to "medcare-server",
                    "jwt.audience" to "medcare-android",
                    "jwt.realm" to "MedCare API",
                    "jwt.secret" to "postgres-integration-test-secret"
                )
            }
            application { rootModule() }

            suspend fun login(identifier: String): String {
                val response = client.post("/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"identifier":"$identifier","password":"medcare123"}""")
                }
                assertEquals(HttpStatusCode.OK, response.status)
                return Json.parseToJsonElement(response.bodyAsText()).jsonObject["data"]!!
                    .jsonObject["access_token"]!!.jsonPrimitive.content
            }

            val patientToken = login("patient.demo")
            val doctorToken = login("doctor.demo")
            val overviews = client.get("/doctors/patients/overviews") {
                header("Authorization", "Bearer $doctorToken")
            }
            assertEquals(HttpStatusCode.OK, overviews.status)
            assertTrue(
                Json.parseToJsonElement(overviews.bodyAsText())
                    .jsonObject["items"]!!.jsonArray.isNotEmpty()
            )
            val doctorAppointments = client.get("/doctors/appointments") {
                header("Authorization", "Bearer $doctorToken")
            }
            assertEquals(HttpStatusCode.OK, doctorAppointments.status)

            val accountId = JWT.decode(patientToken).getClaim("account_id").asLong()
            val patientResponse = client.get("/patients/by-account/$accountId") {
                header("Authorization", "Bearer $patientToken")
            }
            assertEquals(HttpStatusCode.OK, patientResponse.status)
            val patientId = Json.parseToJsonElement(patientResponse.bodyAsText()).jsonObject["data"]!!
                .jsonObject["id"]!!.jsonPrimitive.content
            val otherPatientToken = JWT.create()
                .withIssuer("medcare-server")
                .withAudience("medcare-android")
                .withClaim("account_id", -1L)
                .withClaim("role", "PATIENT")
                .sign(Algorithm.HMAC256("postgres-integration-test-secret"))
            for (endpoint in listOf("lab-orders", "results")) {
                val path = "/patients/$patientId/$endpoint"
                assertEquals(HttpStatusCode.Unauthorized, client.get(path).status)
                assertEquals(HttpStatusCode.OK, client.get(path) {
                    header("Authorization", "Bearer $patientToken")
                }.status)
                assertEquals(HttpStatusCode.Forbidden, client.get(path) {
                    header("Authorization", "Bearer $otherPatientToken")
                }.status)
                assertEquals(HttpStatusCode.OK, client.get(path) {
                    header("Authorization", "Bearer $doctorToken")
                }.status)
            }
            val slotTime = java.time.LocalDate.now().plusDays(1000 + (System.currentTimeMillis() % 10000))
                .atTime(10, 0)
            val slot = client.post("/doctors/me/availability") {
                header("Authorization", "Bearer $doctorToken")
                contentType(ContentType.Application.Json)
                setBody("""{"starts_at":"$slotTime","ends_at":"${slotTime.plusMinutes(30)}","capacity":1}""")
            }
            assertEquals(HttpStatusCode.Created, slot.status)
            val availability = client.get("/doctors/1/availability?date=${slotTime.toLocalDate()}") {
                header("Authorization", "Bearer $patientToken")
            }
            assertEquals(HttpStatusCode.OK, availability.status)
            assertTrue(Json.parseToJsonElement(availability.bodyAsText()).jsonObject["items"]!!.jsonArray.any {
                java.time.LocalDateTime.parse(it.jsonObject["starts_at"]!!.jsonPrimitive.content) == slotTime &&
                    it.jsonObject["remaining"]!!.jsonPrimitive.content == "1"
            })
            val booking = client.post("/appointments") {
                header("Authorization", "Bearer $patientToken")
                contentType(ContentType.Application.Json)
                setBody("""{"doctor_id":1,"appointment_time":"$slotTime","reason":"Integration test"}""")
            }
            assertEquals(HttpStatusCode.Created, booking.status)
            val bookingData = Json.parseToJsonElement(booking.bodyAsText()).jsonObject["data"]!!.jsonObject
            val appointmentId = bookingData["id"]!!.jsonPrimitive.content
            val appointmentCode = bookingData["appointment_code"]!!.jsonPrimitive.content
            val patientNotifications = client.get("/doctor/notifications") {
                header("Authorization", "Bearer $patientToken")
            }
            assertEquals(HttpStatusCode.Forbidden, patientNotifications.status)
            val doctorNotifications = client.get("/doctor/notifications") {
                header("Authorization", "Bearer $doctorToken")
            }
            assertEquals(HttpStatusCode.OK, doctorNotifications.status)
            val bookingNotice = Json.parseToJsonElement(doctorNotifications.bodyAsText())
                .jsonObject["items"]!!.jsonArray
                .map { it.jsonObject }
                .first { it["appointment_code"]!!.jsonPrimitive.content == appointmentCode }
            assertEquals("false", bookingNotice["is_read"]!!.jsonPrimitive.content)
            val markRead = client.put("/doctor/notifications/read") {
                header("Authorization", "Bearer $doctorToken")
                contentType(ContentType.Application.Json)
                setBody("""{"through_id":${bookingNotice["id"]!!.jsonPrimitive.content}}""")
            }
            assertEquals(HttpStatusCode.OK, markRead.status)
            val refreshedNotifications = client.get("/doctor/notifications") {
                header("Authorization", "Bearer $doctorToken")
            }
            val refreshedBookingNotice = Json.parseToJsonElement(refreshedNotifications.bodyAsText())
                .jsonObject["items"]!!.jsonArray
                .map { it.jsonObject }
                .first { it["id"]!!.jsonPrimitive.content == bookingNotice["id"]!!.jsonPrimitive.content }
            assertEquals("true", refreshedBookingNotice["is_read"]!!.jsonPrimitive.content)
            val updatedDoctorAppointments = client.get("/doctors/appointments") {
                header("Authorization", "Bearer $doctorToken")
            }
            assertEquals(HttpStatusCode.OK, updatedDoctorAppointments.status)
            assertTrue(Json.parseToJsonElement(updatedDoctorAppointments.bodyAsText())
                .jsonObject["items"]!!.jsonArray.any {
                    it.jsonObject["appointment"]!!.jsonObject["id"]!!.jsonPrimitive.content == appointmentId
                })
            val patientAppointments = client.get("/patients/$patientId/appointments") {
                header("Authorization", "Bearer $patientToken")
            }
            assertEquals(HttpStatusCode.OK, patientAppointments.status)
            val appointmentDetails = Json.parseToJsonElement(patientAppointments.bodyAsText())
                .jsonObject["items"]!!.jsonArray
                .map { it.jsonObject }
                .first { it["id"]!!.jsonPrimitive.content == appointmentId }
            assertEquals("1", appointmentDetails["doctor_id"]!!.jsonPrimitive.content)
            val doctors = client.get("/doctors") {
                header("Authorization", "Bearer $patientToken")
            }
            assertEquals(HttpStatusCode.OK, doctors.status)
            val doctor = Json.parseToJsonElement(doctors.bodyAsText())
                .jsonObject["items"]!!.jsonArray
                .map { it.jsonObject }
                .first { it["id"]!!.jsonPrimitive.content == "1" }
            assertEquals(doctor["full_name"]!!.jsonPrimitive.content, appointmentDetails["doctor_name"]!!.jsonPrimitive.content)
            val checkIn = client.put("/appointments/$appointmentId/status") {
                header("Authorization", "Bearer $doctorToken")
                contentType(ContentType.Application.Json)
                setBody("""{"status":"DA_CHECK_IN"}""")
            }
            assertEquals(HttpStatusCode.OK, checkIn.status)
            assertEquals("DA_CHECK_IN", Json.parseToJsonElement(checkIn.bodyAsText()).jsonObject["data"]!!
                .jsonObject["status"]!!.jsonPrimitive.content)
        }
    }
}
