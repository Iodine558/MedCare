package com.example

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import kotlin.test.Test
import kotlin.test.assertEquals

class PatientAccessTest {
    @Test
    fun `patient records are scoped to the signed in patient while staff can read them`() {
        EmbeddedPostgres.builder().start().use { postgres ->
            postgres.postgresDatabase.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.execute(
                        """
                        CREATE SCHEMA dbo;
                        CREATE TABLE dbo.roles (id BIGINT PRIMARY KEY, code TEXT, name TEXT);
                        CREATE TABLE dbo.accounts (id BIGINT PRIMARY KEY, role_id BIGINT, username TEXT, identifier TEXT, active BOOLEAN);
                        CREATE TABLE dbo.patients (
                            id BIGINT PRIMARY KEY, account_id BIGINT, medical_record_code TEXT,
                            full_name TEXT, identity_card TEXT, date_of_birth DATE, gender TEXT, phone TEXT, address TEXT
                        );
                        CREATE TABLE dbo.doctors (id BIGINT PRIMARY KEY, account_id BIGINT, full_name TEXT, specialty TEXT);
                        CREATE TABLE dbo.appointments (id BIGINT PRIMARY KEY, patient_id BIGINT, doctor_id BIGINT, appointment_time TIMESTAMP);
                        CREATE TABLE dbo.encounters (id BIGINT PRIMARY KEY, patient_id BIGINT, encounter_time TIMESTAMP);
                        CREATE TABLE dbo.prescriptions (id BIGINT PRIMARY KEY, patient_id BIGINT, doctor_id BIGINT);
                        CREATE TABLE dbo.allergies (id BIGINT PRIMARY KEY, patient_id BIGINT, confirmed_by_doctor_id BIGINT);
                        CREATE TABLE dbo.charges (id BIGINT PRIMARY KEY, patient_id BIGINT);
                        INSERT INTO dbo.roles VALUES (1, 'PATIENT', 'Patient');
                        INSERT INTO dbo.accounts VALUES (1, 1, 'patient1', 'TEST-1', TRUE),
                            (2, 1, 'patient2', 'TEST-2', TRUE);
                        INSERT INTO dbo.patients(id, account_id, medical_record_code, full_name)
                            VALUES (10, 1, 'TEST-1', 'Patient One'), (20, 2, 'TEST-2', 'Patient Two');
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
                fun token(accountId: Long, role: String): String =
                    JWT.create().withIssuer("test-issuer").withAudience("test-audience")
                        .withClaim("account_id", accountId).withClaim("role", role)
                        .sign(Algorithm.HMAC256("test-only-signing-secret"))

                val patient = token(1L, "PATIENT")
                val doctor = token(3L, "DOCTOR")
                val endpoints = listOf("", "/appointments", "/encounters", "/prescriptions", "/allergies", "/charges")
                for (suffix in endpoints) {
                    assertEquals(HttpStatusCode.OK, client.get("/patients/10$suffix") {
                        header("Authorization", "Bearer $patient")
                    }.status, "patient's own $suffix")
                    assertEquals(HttpStatusCode.Forbidden, client.get("/patients/20$suffix") {
                        header("Authorization", "Bearer $patient")
                    }.status, "another patient's $suffix")
                    assertEquals(HttpStatusCode.OK, client.get("/patients/20$suffix") {
                        header("Authorization", "Bearer $doctor")
                    }.status, "doctor access to $suffix")
                }
                assertEquals(HttpStatusCode.Forbidden, client.get("/patients/by-account/2") {
                    header("Authorization", "Bearer $patient")
                }.status)
                assertEquals(HttpStatusCode.OK, client.get("/patients/by-account/1") {
                    header("Authorization", "Bearer $patient")
                }.status)
                assertEquals(HttpStatusCode.Forbidden, client.get("/accounts/2") {
                    header("Authorization", "Bearer $patient")
                }.status)
                assertEquals(HttpStatusCode.OK, client.get("/accounts/1") {
                    header("Authorization", "Bearer $patient")
                }.status)
                assertEquals(HttpStatusCode.Forbidden, client.put("/patients/20") {
                    header("Authorization", "Bearer $patient")
                    contentType(ContentType.Application.Json)
                    setBody("""{"full_name":"Altered"}""")
                }.status)
                assertEquals(HttpStatusCode.OK, client.put("/patients/10") {
                    header("Authorization", "Bearer $patient")
                    contentType(ContentType.Application.Json)
                    setBody("""{"full_name":"Updated"}""")
                }.status)
                postgres.postgresDatabase.connection.use { connection ->
                    connection.createStatement().use { statement ->
                        statement.executeQuery("SELECT full_name FROM dbo.patients WHERE id = 20").use { rows ->
                            rows.next()
                            assertEquals("Patient Two", rows.getString(1))
                        }
                    }
                }
            }
        }
    }
}
