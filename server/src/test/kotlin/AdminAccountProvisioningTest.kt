package com.example

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AdminAccountProvisioningTest {
    private fun accountBody(
        username: String,
        identifier: String,
        role: String,
        password: String = "Password123",
        profileCode: String? = null,
        specialty: String? = null
    ) = buildString {
        append("""{"username":"$username","identifier":"$identifier","password":"$password","role":"$role","display_name":"Test $username"""")
        if (profileCode != null) append(""","profile_code":"$profileCode"""")
        if (specialty != null) append(""","specialty":"$specialty"""")
        append("}")
    }

    @Test
    fun `admin can provision patient doctor and admin accounts and gets clear errors`() {
        EmbeddedPostgres.builder().start().use { postgres ->
            postgres.postgresDatabase.connection.use { c ->
                c.createStatement().use {
                    it.execute(
                        """
                        CREATE SCHEMA dbo;
                        CREATE TABLE dbo.roles(id BIGSERIAL PRIMARY KEY, code VARCHAR(20) UNIQUE NOT NULL, name VARCHAR(100) NOT NULL);
                        CREATE TABLE dbo.accounts(id BIGSERIAL PRIMARY KEY, role_id BIGINT NOT NULL REFERENCES dbo.roles(id),
                            username VARCHAR(100) UNIQUE NOT NULL, identifier VARCHAR(100) UNIQUE NOT NULL,
                            password_hash VARCHAR(64) NOT NULL, active SMALLINT CHECK (active IN (0, 1)) NOT NULL DEFAULT 1);
                        CREATE TABLE dbo.patients(id BIGSERIAL PRIMARY KEY, account_id BIGINT REFERENCES dbo.accounts(id),
                            medical_record_code VARCHAR(50) NOT NULL, full_name VARCHAR(200) NOT NULL);
                        CREATE TABLE dbo.doctors(id BIGSERIAL PRIMARY KEY, account_id BIGINT REFERENCES dbo.accounts(id),
                            license_code VARCHAR(50) NOT NULL, full_name VARCHAR(200) NOT NULL, specialty VARCHAR(100) NOT NULL);
                        INSERT INTO dbo.roles(code, name) VALUES ('PATIENT','Bệnh nhân'),('DOCTOR','Bác sĩ'),('ADMIN','Quản trị');
                        INSERT INTO dbo.accounts(role_id, username, identifier, password_hash, active)
                            VALUES (3, 'admin.test', 'QT-TEST', '${sha256("AdminPass123")}', 1);
                        """.trimIndent()
                    )
                }
            }
            val jdbcUrl = postgres.getJdbcUrl("postgres", "postgres")
            testApplication {
                environment {
                    config = MapApplicationConfig(
                        "database.jdbcUrl" to jdbcUrl,
                        "database.username" to "postgres",
                        "database.password" to "postgres",
                        "jwt.issuer" to "medcare-server",
                        "jwt.audience" to "medcare-android",
                        "jwt.realm" to "MedCare API",
                        "jwt.secret" to "admin-provisioning-test-secret"
                    )
                }
                application {
                    configureStatusPages()
                    configureSerialization()
                    configureSecurity()
                    val database = Database.from(environment.config)
                    environment.monitor.subscribe(io.ktor.server.application.ApplicationStopped) { database.close() }
                    configureAuth(database)
                    configureRouting(database)
                }
                val adminToken = login(client, "QT-TEST", "AdminPass123")

                suspend fun create(body: String) = client.post("/admin/accounts") {
                    header("Authorization", "Bearer $adminToken")
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }

                val patient = create(accountBody("new.patient", "BN-900", "PATIENT"))
                assertEquals(HttpStatusCode.Created, patient.status, patient.bodyAsText())
                val patientData = Json.parseToJsonElement(patient.bodyAsText()).jsonObject["data"]!!.jsonObject
                assertEquals("BN-900", patientData["identifier"]!!.jsonPrimitive.content)
                assertEquals("true", patientData["active"]!!.jsonPrimitive.content)

                val doctor = create(accountBody("new.doctor", "BS-900", "DOCTOR", profileCode = "LIC-900", specialty = "Nội"))
                assertEquals(HttpStatusCode.Created, doctor.status, doctor.bodyAsText())

                val admin = create(accountBody("new.admin", "QT-900", "ADMIN"))
                assertEquals(HttpStatusCode.Created, admin.status, admin.bodyAsText())

                assertEquals(HttpStatusCode.Conflict, create(accountBody("new.patient", "BN-901", "PATIENT")).status)
                assertEquals(HttpStatusCode.BadRequest, create(accountBody("short.pw", "BN-902", "PATIENT", password = "123")).status)
                assertEquals(HttpStatusCode.BadRequest, create(accountBody("no.spec", "BS-902", "DOCTOR")).status)
                assertEquals(
                    HttpStatusCode.BadRequest,
                    create("""{"username":"bad.name","identifier":"BN-903","password":"Password123","role":"PATIENT","display_name":"Benh nhan 123"}""").status
                )
                assertEquals(
                    HttpStatusCode.BadRequest,
                    create("""{"username":"bad user","identifier":"BN-904","password":"Password123","role":"PATIENT","display_name":"Nguyen Van B"}""").status
                )

                val list = client.get("/admin/accounts") { header("Authorization", "Bearer $adminToken") }
                assertEquals(HttpStatusCode.OK, list.status)
                assertTrue(list.bodyAsText().contains("BS-900"))

                login(client, "BN-900", "Password123")
                login(client, "BS-900", "Password123")
            }
        }
    }

    private suspend fun login(client: HttpClient, identifier: String, password: String): String {
        val response = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"identifier":"$identifier","password":"$password"}""")
        }
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject["data"]!!
            .jsonObject["access_token"]!!.jsonPrimitive.content
    }
}
