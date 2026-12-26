package com.example

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Chạy trên đúng script cơ sở dữ liệu sẽ triển khai, nên cũng kiểm tra luôn script. */
class CareRoutesTest {
    @Test
    fun `queue absence review billing and roles work end to end`() {
        EmbeddedPostgres.builder().start().use { postgres ->
            val db = postgres.postgresDatabase.connection
            fun sql(text: String) = db.createStatement().use { it.execute(text) }
            fun one(text: String): String? = db.createStatement().use { s -> s.executeQuery(text).use { if (it.next()) it.getString(1) else null } }
            // Chạy hai lần để chắc chắn chạy lại không lỗi.
            repeat(2) {
                sql(File("../database/MedCare-postgresql.sql").readText())
                sql(File("database/care-upgrade-postgresql.sql").readText())
            }
            sql(File("database/availability-postgresql.sql").readText())
            sql(File("database/notifications-postgresql.sql").readText())
            assertEquals("demo:xray_chest", one("SELECT image_ref FROM dbo.results WHERE result_code = 'RES-DEMO-002'"))
            assertNotNull(one("SELECT paid_at FROM dbo.charges WHERE charge_code = 'CH-DEMO-001'"))

            fun account(name: String) = one("SELECT id FROM dbo.accounts WHERE username = '$name'")!!.toLong()
            val patientAccount = account("patient.demo")
            val otherAccount = account("patient.two")
            val doctorAccount = account("doctor.demo")
            val adminAccount = account("admin.demo")
            val patientId = one("SELECT id FROM dbo.patients WHERE account_id = $patientAccount")!!.toLong()
            val patientRecordCode = one("SELECT medical_record_code FROM dbo.patients WHERE id = $patientId")!!
            val patientName = one("SELECT full_name FROM dbo.patients WHERE id = $patientId")!!
            val otherId = one("SELECT id FROM dbo.patients WHERE account_id = $otherAccount")!!.toLong()
            val doctorId = one("SELECT id FROM dbo.doctors WHERE account_id = $doctorAccount")!!.toLong()
            sql(
                """
                INSERT INTO dbo.accounts(role_id, username, identifier, password_hash, active)
                    SELECT id, 'doctor.other', 'BS-OTHER', 'x', 1 FROM dbo.roles WHERE code = 'DOCTOR';
                INSERT INTO dbo.doctors(account_id, license_code, full_name, specialty)
                    SELECT id, 'LIC-OTHER', 'BS. Khác', 'Nhi' FROM dbo.accounts WHERE username = 'doctor.other';
                DELETE FROM dbo.health_insurance WHERE patient_id = $patientId;
                INSERT INTO dbo.health_insurance(patient_id, card_number) VALUES ($patientId, 'DN4010123456789');
                """.trimIndent()
            )
            val otherDoctorAccount = account("doctor.other")
            val now = clinicNow().withNano(0)
            fun visit(code: String, patient: Long, insured: Int = 0): Long {
                sql(
                    """
                    INSERT INTO dbo.appointments(appointment_code, patient_id, doctor_id, appointment_time, status, use_insurance)
                    VALUES ('$code', $patient, $doctorId, '$now', 'DA_XAC_NHAN', $insured)
                    """.trimIndent()
                )
                return one("SELECT id FROM dbo.appointments WHERE appointment_code = '$code'")!!.toLong()
            }
            val first = visit("T-1", patientId, insured = 1)
            val second = visit("T-2", otherId)
            val third = visit("T-3", otherId)
            sql(
                """
                INSERT INTO dbo.appointments(appointment_code, patient_id, doctor_id, appointment_time, status)
                VALUES ('T-TOMORROW', $patientId, $doctorId, '${now.plusDays(1)}', 'DA_XAC_NHAN')
                """.trimIndent()
            )
            val tomorrow = one("SELECT id FROM dbo.appointments WHERE appointment_code = 'T-TOMORROW'")!!.toLong()

            testApplication {
                environment {
                    config = MapApplicationConfig(
                        "database.jdbcUrl" to postgres.getJdbcUrl("postgres", "postgres"),
                        "database.username" to "postgres", "database.password" to "postgres",
                        "jwt.issuer" to "test-issuer", "jwt.audience" to "test-audience", "jwt.realm" to "test",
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
                fun token(id: Long, role: String) = JWT.create().withIssuer("test-issuer").withAudience("test-audience")
                    .withClaim("account_id", id).withClaim("role", role).sign(Algorithm.HMAC256("test-only-signing-secret"))
                val patient = token(patientAccount, "PATIENT")
                val other = token(otherAccount, "PATIENT")
                val doctor = token(doctorAccount, "DOCTOR")
                val otherDoctor = token(otherDoctorAccount, "DOCTOR")
                val admin = token(adminAccount, "ADMIN")

                suspend fun call(method: String, path: String, auth: String, body: String? = null): HttpResponse =
                    client.request(path) {
                        this.method = HttpMethod(method)
                        header("Authorization", "Bearer $auth")
                        if (body != null) { contentType(ContentType.Application.Json); setBody(body) }
                    }
                suspend fun expect(status: HttpStatusCode, response: HttpResponse): JsonObject {
                    val text = response.bodyAsText()
                    assertEquals(status, response.status, "${response.call.request.url}: $text")
                    return Json.parseToJsonElement(text).jsonObject
                }
                suspend fun upload(auth: String, mime: String, bytes: ByteArray) = client.request("/media") {
                    method = HttpMethod.Post
                    header("Authorization", "Bearer $auth")
                    contentType(ContentType.parse(mime))
                    setBody(bytes)
                }
                fun JsonObject.data() = getValue("data").jsonObject
                fun JsonObject.items(): JsonArray = getValue("items").jsonArray
                fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content

                val byRecordCode = expect(
                    HttpStatusCode.OK,
                    call("GET", "/doctors/patients/search?q=$patientRecordCode", doctor)
                ).items()
                assertTrue(byRecordCode.any { it.jsonObject.text("medical_record_code") == patientRecordCode })
                val encodedName = java.net.URLEncoder.encode(patientName, "UTF-8")
                val byName = expect(
                    HttpStatusCode.OK,
                    call("GET", "/doctors/patients/search?q=$encodedName", doctor)
                ).items()
                assertTrue(byName.any { it.jsonObject.text("full_name") == patientName })
                expect(HttpStatusCode.Forbidden, call("GET", "/doctors/patients/search?q=$patientRecordCode", patient))

                // Tiếp đón: số tăng theo bác sĩ trong ngày, chỉ nhận lịch hôm nay, quản trị không được khám thay.
                expect(HttpStatusCode.OK, call("PUT", "/appointments/$first/status", admin, """{"status":"DA_CHECK_IN"}"""))
                expect(HttpStatusCode.OK, call("PUT", "/appointments/$second/status", doctor, """{"status":"DA_CHECK_IN"}"""))
                val last = expect(HttpStatusCode.OK, call("PUT", "/appointments/$third/status", doctor, """{"status":"DA_CHECK_IN"}"""))
                assertEquals("103", last.data().text("queue_number"))
                expect(HttpStatusCode.Conflict, call("PUT", "/appointments/$tomorrow/status", doctor, """{"status":"DA_CHECK_IN"}"""))
                expect(HttpStatusCode.Forbidden, call("PUT", "/appointments/$first/status", admin, """{"status":"DANG_KHAM"}"""))

                // Vắng mặt, hết giờ thì lùi hai người.
                expect(HttpStatusCode.Conflict, call("PUT", "/appointments/$first/absent", otherDoctor))
                expect(HttpStatusCode.Forbidden, call("PUT", "/appointments/$first/absent", patient))
                expect(HttpStatusCode.OK, call("PUT", "/appointments/$first/absent", doctor))
                expect(HttpStatusCode.Conflict, call("PUT", "/appointments/$first/absent", doctor))
                val waiting = expect(HttpStatusCode.OK, call("GET", "/appointments/$first/queue", patient)).data()
                assertTrue(waiting.text("absent_until").toLong() > System.currentTimeMillis())
                assertEquals(listOf("101", "102", "103"), waiting.getValue("spots").jsonArray.map { it.jsonObject.text("number") })
                expect(HttpStatusCode.NotFound, call("GET", "/appointments/$first/queue", other))
                expect(HttpStatusCode.Conflict, call("PUT", "/appointments/$first/returned", other))
                expect(HttpStatusCode.OK, call("PUT", "/appointments/$first/returned", patient))
                expect(HttpStatusCode.OK, call("PUT", "/appointments/$first/absent", doctor))
                sql("UPDATE dbo.appointments SET absent_until = 1 WHERE id = $first")
                val moved = expect(HttpStatusCode.OK, call("GET", "/appointments/$first/queue", patient)).data()
                assertEquals(listOf("102", "103", "101"), moved.getValue("spots").jsonArray.map { it.jsonObject.text("number") })
                assertEquals("1", one("SELECT skip_count FROM dbo.appointments WHERE id = $first"))
                expect(HttpStatusCode.Conflict, call("PUT", "/appointments/$first/returned", patient))

                // Khám: đơn thuốc, X-quang, kết luận đóng lượt và tạo viện phí.
                expect(HttpStatusCode.OK, call("PUT", "/appointments/$first/status", doctor, """{"status":"DANG_KHAM"}"""))
                expect(HttpStatusCode.Conflict, call("PUT", "/appointments/$first/status", doctor, """{"status":"HOAN_THANH"}"""))
                val medicine = """{"medicine":"Paracetamol 500mg","dosage":"1 viên","appointment_id":$first,"duration_days":5}"""
                expect(HttpStatusCode.Forbidden, call("POST", "/patients/$patientId/prescriptions", admin, medicine))
                val prescription = expect(HttpStatusCode.Created, call("POST", "/patients/$patientId/prescriptions", doctor, medicine)).data()
                assertEquals(now.toLocalDate().toString(), prescription.text("start_date"))
                assertTrue(prescription.text("prescribed_at").startsWith(now.toLocalDate().toString()))
                val rxId = prescription.text("id")
                expect(HttpStatusCode.NotFound, call("PUT", "/prescriptions/$rxId", otherDoctor, medicine))
                expect(HttpStatusCode.NotFound, call("DELETE", "/prescriptions/$rxId", otherDoctor))
                val encounterId = prescription.text("encounter_id")
                val orderBody = """{"encounter_id":$encounterId,"order_type":"CHAN_DOAN_HINH_ANH","description":"X-quang ngực thẳng"}"""
                expect(HttpStatusCode.NotFound, call("POST", "/patients/$patientId/orders", otherDoctor, orderBody))
                val orderId = expect(HttpStatusCode.Created, call("POST", "/patients/$patientId/orders", doctor, orderBody)).data().text("id")
                val png = byteArrayOf(0x89.toByte()) + "PNG\r\n".toByteArray() + ByteArray(20)
                val film = expect(HttpStatusCode.Created, upload(doctor, "image/png", png)).data().text("id")
                fun result(ref: String) = """{"result_value":"Phổi sáng đều","image_ref":"$ref"}"""
                expect(HttpStatusCode.Forbidden, call("POST", "/patients/$patientId/orders/$orderId/results", otherDoctor, result("media:$film")))
                expect(HttpStatusCode.BadRequest, call("POST", "/patients/$patientId/orders/$orderId/results", doctor, result("media:999")))
                expect(HttpStatusCode.Created, call("POST", "/patients/$patientId/orders/$orderId/results", doctor, result("media:$film")))
                assertEquals(HttpStatusCode.OK, call("GET", "/media/$film", patient).status)
                expect(HttpStatusCode.NotFound, call("GET", "/media/$film", other))
                val conclusion = """{"encounter_id":$encounterId,"appointment_id":$first,"diagnosis":"Viêm họng","status":"COMPLETED"}"""
                expect(HttpStatusCode.Forbidden, call("POST", "/patients/$patientId/encounters", admin, conclusion))
                expect(HttpStatusCode.BadRequest, call("POST", "/patients/$patientId/encounters", doctor, conclusion.replace("Viêm họng", " ")))
                expect(HttpStatusCode.Created, call("POST", "/patients/$patientId/encounters", doctor, conclusion))
                expect(HttpStatusCode.Created, call("POST", "/patients/$patientId/encounters", doctor, conclusion))
                assertEquals("HOAN_THANH", one("SELECT status FROM dbo.appointments WHERE id = $first"))
                assertEquals("1", one("SELECT COUNT(*) FROM dbo.encounters WHERE appointment_id = $first"))
                val charges = expect(HttpStatusCode.OK, call("GET", "/patients/$patientId/charges", patient)).items()
                    .map { it.jsonObject }.filter { it.text("encounter_id") == encounterId }
                assertEquals(setOf("150000" to "120000", "200000" to "160000"), charges.map { it.text("amount_minor") to it.text("insurance_minor") }.toSet())

                // Doanh thu: chỉ quản trị thu tiền, mỗi khoản một lần.
                val chargeId = charges.first().text("id")
                expect(HttpStatusCode.Forbidden, call("GET", "/admin/charges", doctor))
                expect(HttpStatusCode.Forbidden, call("PUT", "/admin/charges/$chargeId/pay", patient, "{}"))
                expect(HttpStatusCode.OK, call("PUT", "/admin/charges/$chargeId/pay", admin, "{}"))
                expect(HttpStatusCode.Conflict, call("PUT", "/admin/charges/$chargeId/pay", admin, "{}"))
                val paid = expect(HttpStatusCode.OK, call("GET", "/admin/charges", admin)).items().map { it.jsonObject }.first { it.text("id") == chargeId }
                assertEquals("Nguyễn Minh An", paid.text("patient_name"))
                assertTrue(paid.text("paid_at").startsWith(now.toLocalDate().toString()))

                // Đánh giá: đúng người, đã khám xong, một lần, sao thấp cần bằng chứng và chờ duyệt.
                assertEquals(
                    listOf(first.toString()),
                    expect(HttpStatusCode.OK, call("GET", "/reviews/eligible", patient)).items().map { it.jsonPrimitive.content }
                )
                val low = """{"rating":1,"reasons":["Chờ quá lâu"],"comment":"Chờ lâu","media_ids":[%s]}"""
                expect(HttpStatusCode.BadRequest, call("POST", "/appointments/$first/review", patient, low.format("")))
                expect(HttpStatusCode.BadRequest, call("POST", "/appointments/$first/review", patient, low.format(film)))
                expect(HttpStatusCode.UnsupportedMediaType, upload(patient, "application/pdf", png))
                expect(HttpStatusCode.BadRequest, upload(patient, "image/jpeg", png))
                expect(HttpStatusCode.PayloadTooLarge, upload(patient, "image/png", png + ByteArray(CareRules.MAX_IMAGE_BYTES)))
                val proof = expect(HttpStatusCode.Created, upload(patient, "image/png", png)).data().text("id")
                expect(HttpStatusCode.Conflict, call("POST", "/appointments/$second/review", other, """{"rating":5}"""))
                expect(HttpStatusCode.Conflict, call("POST", "/appointments/$first/review", other, """{"rating":5}"""))
                expect(HttpStatusCode.Created, call("POST", "/appointments/$first/review", patient, low.format(proof)))
                expect(HttpStatusCode.Conflict, call("POST", "/appointments/$first/review", patient, """{"rating":5}"""))
                assertEquals(0, expect(HttpStatusCode.OK, call("GET", "/doctors/$doctorId/reviews", other)).items().size)
                assertEquals(0, expect(HttpStatusCode.OK, call("GET", "/doctors/ratings", other)).items().size)
                expect(HttpStatusCode.NotFound, call("GET", "/media/$proof", doctor))
                expect(HttpStatusCode.Forbidden, call("GET", "/admin/reviews", doctor))
                val pending = expect(HttpStatusCode.OK, call("GET", "/admin/reviews?status=PENDING", admin)).items().single().jsonObject
                assertEquals(proof, pending.getValue("media").jsonArray.single().jsonObject.text("id"))
                assertEquals(HttpStatusCode.OK, call("GET", "/media/$proof", admin).status)
                val reviewId = pending.text("id")
                expect(HttpStatusCode.Forbidden, call("PUT", "/admin/reviews/$reviewId", doctor, """{"status":"APPROVED"}"""))
                expect(HttpStatusCode.BadRequest, call("PUT", "/admin/reviews/$reviewId", admin, """{"status":"REJECTED"}"""))
                expect(HttpStatusCode.OK, call("PUT", "/admin/reviews/$reviewId", admin, """{"status":"APPROVED"}"""))
                expect(HttpStatusCode.Conflict, call("PUT", "/admin/reviews/$reviewId", admin, """{"status":"APPROVED"}"""))
                val shown = expect(HttpStatusCode.OK, call("GET", "/doctors/$doctorId/reviews", other)).items().single().jsonObject
                assertEquals("An N.", shown.text("patient_name"))
                assertEquals("1", expect(HttpStatusCode.OK, call("GET", "/doctors/ratings", other)).items().single().jsonObject.text("count"))

                assertTrue(expect(HttpStatusCode.OK, call("GET", "/admin/audit-logs", admin)).items().size > 5)
                expect(HttpStatusCode.Conflict, call("POST", "/admin/accounts/$adminAccount/status", admin, """{"active":false}"""))
            }
            // Ràng buộc nằm ngay trong cơ sở dữ liệu, kể cả khi bỏ qua máy chủ.
            val direct = runCatching {
                sql(
                    """
                    INSERT INTO dbo.doctor_reviews(appointment_id, patient_id, doctor_id, rating, reasons, status, created_at)
                    VALUES ($second, $otherId, $doctorId, 1, 'Lý do khác', 'APPROVED', CURRENT_TIMESTAMP)
                    """.trimIndent()
                )
            }
            assertTrue(direct.exceptionOrNull()?.message.orEmpty().contains("ck_doctor_reviews_moderation"))
            db.close()
        }
    }

    @Test
    fun `video duration is read from the file itself`() {
        fun box(name: String, body: ByteArray) = ByteBuffer.allocate(8 + body.size).putInt(8 + body.size).put(name.toByteArray()).put(body).array()
        fun video(seconds: Int): ByteArray {
            val header = ByteBuffer.allocate(100).putInt(0).putInt(0).putInt(0).putInt(600).putInt(600 * seconds).array()
            return box("ftyp", "isom0000".toByteArray()) + box("mdat", ByteArray(64)) + box("moov", box("mvhd", header))
        }
        assertEquals(12_000L, MediaCheck.videoMillis(video(12)))
        assertNull(MediaCheck.error("video/mp4", video(30)))
        assertEquals("Video dài quá 30 giây.", MediaCheck.error("video/mp4", video(31)))
        assertEquals("Không đọc được thời lượng video.", MediaCheck.error("video/mp4", box("ftyp", "isom0000".toByteArray())))
    }

    @Test
    fun `pushing back keeps the order of everyone else`() {
        val line = (1..5).map { CareRules.Slot(it.toLong(), 100 + it, 100.0 + it) }
        assertEquals(103.5, CareRules.pushBack(line, 1))
        assertEquals(106.0, CareRules.pushBack(line, 4))
        assertNull(CareRules.pushBack(line, 5))
    }
}
