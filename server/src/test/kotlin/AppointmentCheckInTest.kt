package com.example

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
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
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class AppointmentCheckInTest {
    @Test
    fun `check-in tokens are account scoped expire and cannot be reused`() {
        EmbeddedPostgres.builder().start().use { postgres ->
            postgres.postgresDatabase.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.execute(
                        """
                        CREATE SCHEMA dbo;
                        CREATE TABLE dbo.patients(id BIGINT PRIMARY KEY, account_id BIGINT);
                        CREATE TABLE dbo.doctors(id BIGINT PRIMARY KEY, account_id BIGINT);
                        CREATE TABLE dbo.appointments (
                            id BIGINT PRIMARY KEY, appointment_code TEXT, patient_id BIGINT, doctor_id BIGINT,
                            appointment_time TIMESTAMP, status TEXT, reason TEXT, queue_number INT, room_name TEXT,
                            checked_in_at TIMESTAMP, checkin_qr_token TEXT, checkin_qr_expires_at TIMESTAMP,
                            use_insurance SMALLINT DEFAULT 0, xray_suggested SMALLINT DEFAULT 0,
                            absent_until BIGINT, queue_order DOUBLE PRECISION, skip_count INT DEFAULT 0
                        );
                        CREATE TABLE dbo.audit_logs(
                            account_id BIGINT, action TEXT, entity_type TEXT, entity_id TEXT, details TEXT, created_at TIMESTAMP
                        );
                        SET TIME ZONE 'Asia/Ho_Chi_Minh';
                        INSERT INTO dbo.patients VALUES (10, 1), (20, 2);
                        INSERT INTO dbo.doctors VALUES (30, 3), (40, 4);
                        INSERT INTO dbo.appointments(id, appointment_code, patient_id, doctor_id, appointment_time, status)
                            VALUES (100, 'A100', 10, 30, CURRENT_TIMESTAMP, 'CHO_KHAM'),
                                   (200, 'A200', 20, 30, CURRENT_TIMESTAMP, 'CHO_KHAM'),
                                   (300, 'A300', 10, 30, CURRENT_TIMESTAMP, 'CHO_KHAM'),
                                   (400, 'A400', 10, 30, CURRENT_TIMESTAMP, 'CHO_KHAM'),
                                   (500, 'A500', 10, 30, CURRENT_TIMESTAMP, 'CHO_KHAM'),
                                   (600, 'A600', 10, 30, CURRENT_TIMESTAMP, 'CHO_KHAM');
                        """.trimIndent()
                    )
                }
            }
            testApplication {
                environment {
                    config = MapApplicationConfig(
                        "database.jdbcUrl" to postgres.getJdbcUrl("postgres", "postgres"),
                        "database.username" to "postgres",
                        "database.password" to "postgres",
                        "jwt.issuer" to "test-issuer",
                        "jwt.audience" to "test-audience",
                        "jwt.realm" to "test",
                        "jwt.secret" to "test-only-signing-secret"
                    )
                }
                application {
                    configureStatusPages()
                    configureSerialization()
                    configureSecurity()
                    val database = Database.from(environment.config)
                    environment.monitor.subscribe(io.ktor.server.application.ApplicationStopped) { database.close() }
                    configureRouting(database)
                }
                fun token(accountId: Long, role: String) =
                    JWT.create().withIssuer("test-issuer").withAudience("test-audience")
                        .withClaim("account_id", accountId).withClaim("role", role)
                        .sign(Algorithm.HMAC256("test-only-signing-secret"))
                val patient1 = token(1L, "PATIENT")
                val patient2 = token(2L, "PATIENT")
                val doctor1 = token(3L, "DOCTOR")
                val doctor2 = token(4L, "DOCTOR")
                suspend fun issue(id: Long, auth: String) = client.post("/appointments/$id/checkin-qr") {
                    header("Authorization", "Bearer $auth")
                }
                suspend fun qr(id: Long, auth: String): String {
                    val response = issue(id, auth)
                    assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
                    return Json.parseToJsonElement(response.bodyAsText()).jsonObject["data"]!!
                        .jsonObject["qr_payload"]!!.jsonPrimitive.content
                }
                suspend fun checkIn(payload: String, auth: String) = client.post("/appointments/check-in") {
                    header("Authorization", "Bearer $auth")
                    contentType(ContentType.Application.Json)
                    setBody("""{"qr_payload":"$payload"}""")
                }

                assertEquals(HttpStatusCode.NotFound, issue(100, patient2).status)
                val oldCode = qr(100, patient1)
                val code = qr(100, patient1)
                assertNotEquals(oldCode, code)
                assertEquals(HttpStatusCode.NotFound, checkIn(oldCode, doctor1).status)
                assertEquals(HttpStatusCode.NotFound, checkIn(code, patient2).status)
                assertEquals(HttpStatusCode.NotFound, checkIn(code, doctor2).status)
                assertEquals(HttpStatusCode.OK, checkIn(code, doctor1).status)
                assertEquals(HttpStatusCode.NotFound, checkIn(code, doctor1).status)
                assertEquals(HttpStatusCode.NotFound, issue(100, patient1).status)

                val expiredCode = qr(300, patient1)
                postgres.postgresDatabase.connection.use { connection ->
                    connection.createStatement().use {
                        it.executeUpdate("UPDATE dbo.appointments SET checkin_qr_expires_at = CURRENT_TIMESTAMP - INTERVAL '1 minute' WHERE id = 300")
                    }
                }
                assertEquals(HttpStatusCode.NotFound, checkIn(expiredCode, patient1).status)

                val code2 = qr(200, patient2)
                val code3 = qr(300, patient1)
                val responses = coroutineScope {
                    listOf(async { checkIn(code2, patient2) }, async { checkIn(code3, doctor1) }).awaitAll()
                }
                responses.forEach { assertEquals(HttpStatusCode.OK, it.status) }
                val queues = responses.map {
                    Json.parseToJsonElement(it.bodyAsText()).jsonObject["data"]!!
                        .jsonObject["queue_number"]!!.jsonPrimitive.content.toInt()
                }
                assertNotEquals(queues[0], queues[1])

                val code4 = qr(400, patient1)
                val mixedResponses = coroutineScope {
                    listOf(
                        async { checkIn(code4, patient1) },
                        async {
                            client.put("/appointments/500/status") {
                                header("Authorization", "Bearer $doctor1")
                                contentType(ContentType.Application.Json)
                                setBody("""{"status":"DA_CHECK_IN"}""")
                            }
                        }
                    ).awaitAll()
                }
                mixedResponses.forEach { assertEquals(HttpStatusCode.OK, it.status) }
                val mixedQueues = mixedResponses.map {
                    Json.parseToJsonElement(it.bodyAsText()).jsonObject["data"]!!
                        .jsonObject["queue_number"]!!.jsonPrimitive.content.toInt()
                }
                assertNotEquals(mixedQueues[0], mixedQueues[1])

                val code6 = qr(600, patient1)
                val replayResponses = coroutineScope {
                    listOf(async { checkIn(code6, patient1) }, async { checkIn(code6, doctor1) }).awaitAll()
                }
                assertEquals(1, replayResponses.count { it.status == HttpStatusCode.OK })
                assertEquals(1, replayResponses.count { it.status == HttpStatusCode.NotFound })
            }
        }
    }
}
