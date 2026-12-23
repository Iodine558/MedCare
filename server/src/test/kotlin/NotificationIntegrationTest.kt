package com.example

import io.ktor.client.request.delete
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import java.io.File
import java.sql.DriverManager
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationIntegrationTest {
    @Test
    fun `completed encounter queues only the patient's devices and unregister is account scoped`() {
        val url = System.getenv("MEDCARE_TEST_POSTGRES_URL")
        val user = System.getenv("MEDCARE_TEST_POSTGRES_USER")
        val password = System.getenv("MEDCARE_TEST_POSTGRES_PASSWORD")
        assumeTrue("A disposable seeded PostgreSQL database is required", url != null && user != null && password != null)
        val device = "test-${UUID.randomUUID()}"
        val encounterIds = mutableListOf<Long>()
        DriverManager.getConnection(url!!, user!!, password!!).use { connection ->
            File("database/notifications-postgresql.sql").readText().split(';')
                .filter { it.isNotBlank() }
                .forEach { sql -> connection.createStatement().use { it.execute(sql) } }
            val patientId = connection.prepareStatement(
                "SELECT p.id FROM dbo.patients p JOIN dbo.accounts a ON a.id = p.account_id WHERE a.username = ?"
            ).use { statement ->
                statement.setString(1, "patient.demo")
                statement.executeQuery().use { result -> check(result.next()); result.getLong(1) }
            }
            try {
                testApplication {
                    environment {
                        config = MapApplicationConfig(
                            "database.jdbcUrl" to url,
                            "database.username" to user,
                            "database.password" to password,
                            "jwt.issuer" to "medcare-server",
                            "jwt.audience" to "medcare-android",
                            "jwt.realm" to "MedCare API",
                            "jwt.secret" to "postgres-integration-test-secret"
                        )
                    }
                    application {
                        configureStatusPages()
                        configureSerialization()
                        configureSecurity()
                        val database = Database.from(environment.config)
                        val notifications = NotificationService(database, environment.log, enabled = true)
                        environment.monitor.subscribe(io.ktor.server.application.ApplicationStopped) {
                            notifications.close()
                            database.close()
                        }
                        configureAuth(database)
                        configureRouting(database, notifications = notifications)
                    }
                    suspend fun login(identifier: String): String {
                        val response = client.post("/auth/login") {
                            contentType(ContentType.Application.Json)
                            setBody("""{"identifier":"$identifier","password":"medcare123"}""")
                        }
                        assertEquals(HttpStatusCode.OK, response.status)
                        return Json.parseToJsonElement(response.bodyAsText()).jsonObject["data"]!!
                            .jsonObject["access_token"]!!.jsonPrimitive.content
                    }
                    val patient = login("patient.demo")
                    val otherPatient = login("patient.two")
                    val doctor = login("doctor.demo")
                    val registration = client.put("/notification-device") {
                        header("Authorization", "Bearer $patient")
                        contentType(ContentType.Application.Json)
                        setBody("""{"token":"$device"}""")
                    }
                    assertEquals(HttpStatusCode.OK, registration.status)
                    val attemptedRemoval = client.delete("/notification-device") {
                        header("Authorization", "Bearer $otherPatient")
                        contentType(ContentType.Application.Json)
                        setBody("""{"token":"$device"}""")
                    }
                    assertEquals(HttpStatusCode.OK, attemptedRemoval.status)
                    val response = client.post("/patients/$patientId/encounters") {
                        header("Authorization", "Bearer $doctor")
                        contentType(ContentType.Application.Json)
                        setBody("""{"diagnosis":"Test","status":"COMPLETED"}""")
                    }
                    assertEquals(HttpStatusCode.Created, response.status)
                    val encounterId = Json.parseToJsonElement(response.bodyAsText()).jsonObject["data"]!!
                        .jsonObject["id"]!!.jsonPrimitive.content.toLong()
                    encounterIds.add(encounterId)
                    connection.prepareStatement(
                        "SELECT COUNT(*) FROM dbo.notification_deliveries WHERE encounter_id = ? AND device_token = ?"
                    ).use { statement ->
                        statement.setLong(1, encounterId)
                        statement.setString(2, device)
                        statement.executeQuery().use { result -> result.next(); assertEquals(1, result.getInt(1)) }
                    }
                    val removal = client.delete("/notification-device") {
                        header("Authorization", "Bearer $patient")
                        contentType(ContentType.Application.Json)
                        setBody("""{"token":"$device"}""")
                    }
                    assertEquals(HttpStatusCode.OK, removal.status)
                    connection.prepareStatement("SELECT COUNT(*) FROM dbo.notification_deliveries WHERE device_token = ?")
                        .use { statement ->
                            statement.setString(1, device)
                            statement.executeQuery().use { result -> result.next(); assertEquals(0, result.getInt(1)) }
                        }
                }
            } finally {
                connection.prepareStatement("DELETE FROM dbo.notification_devices WHERE token = ?")
                    .use { it.setString(1, device); it.executeUpdate() }
                connection.prepareStatement("DELETE FROM dbo.encounters WHERE id = ?").use { statement ->
                    encounterIds.forEach { id -> statement.setLong(1, id); statement.executeUpdate() }
                }
            }
        }
    }
}
