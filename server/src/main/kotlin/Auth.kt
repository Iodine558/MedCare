package com.example

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.time.Instant
import java.util.Date
import java.util.UUID

@Serializable
data class LoginRequest(
    val identifier: String? = null,
    val username: String? = null,
    val password: String,
    val role: String? = null
)

@Serializable
data class PatientRegistrationRequest(
    @SerialName("full_name") val fullName: String,
    val identifier: String,
    val phone: String,
    val password: String
)

@Serializable
data class PatientRegistrationData(
    @SerialName("account_id") val accountId: Long,
    val role: String
)

@Serializable
data class ApiError(val message: String)

@Serializable
data class ApiAuthData(
    @SerialName("account_id") val accountId: Long,
    val role: String,
    @SerialName("access_token") val accessToken: String,
    @SerialName("requires_otp") val requiresOtp: Boolean
)

fun Application.configureAuth(database: Database) {
    val issuer = environment.config.property("jwt.issuer").getString()
    val audience = environment.config.property("jwt.audience").getString()
    val secret = environment.config.propertyOrNull("jwt.secret")?.getString()
        ?: "change-this-development-secret"

    routing {
        route("/auth") {
            post("/register") {
                val request = call.receive<PatientRegistrationRequest>()
                val fullName = request.fullName.trim()
                val identifier = request.identifier.trim()
                val phone = request.phone.filter(Char::isDigit)
                if (fullName.length !in 2..100) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Họ và tên phải có từ 2 đến 100 ký tự."))
                    return@post
                }
                if (!identifier.matches(Regex("""\d{9,12}"""))) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Số CCCD/CMND phải gồm 9 đến 12 chữ số."))
                    return@post
                }
                if (phone.length !in 9..12) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Số điện thoại phải gồm từ 9 đến 12 chữ số."))
                    return@post
                }
                if (request.password.length !in 8..128) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Mật khẩu phải có từ 8 đến 128 ký tự."))
                    return@post
                }

                val duplicate = database.query { connection ->
                    connection.prepareStatement(
                        """
                        SELECT 1
                        FROM dbo.accounts
                        WHERE LOWER(username) = LOWER(?) OR LOWER(identifier) = LOWER(?)
                        """.trimIndent()
                    ).use { statement ->
                        statement.setString(1, identifier)
                        statement.setString(2, identifier)
                        statement.executeQuery().use { it.next() }
                    } || connection.prepareStatement(
                        "SELECT 1 FROM dbo.patients WHERE identity_card = ?"
                    ).use { statement ->
                        statement.setString(1, identifier)
                        statement.executeQuery().use { it.next() }
                    }
                }
                if (duplicate) {
                    call.respond(
                        HttpStatusCode.Conflict,
                        ApiError("CCCD/CMND này đã được đăng ký hoặc gắn với hồ sơ bệnh nhân.")
                    )
                    return@post
                }

                val accountId = database.transaction { connection ->
                    val roleId = connection.prepareStatement(
                        "SELECT id FROM dbo.roles WHERE code = 'PATIENT'"
                    ).use { statement ->
                        statement.executeQuery().use { result ->
                            check(result.next()) { "Patient role is not configured." }
                            result.getLong(1)
                        }
                    }
                    val newAccountId = connection.generatedId(
                        """
                        INSERT INTO dbo.accounts(role_id, username, identifier, password_hash, active)
                        VALUES (?, ?, ?, ?, ?)
                        """.trimIndent()
                    ) { statement ->
                        statement.setLong(1, roleId)
                        statement.setString(2, identifier)
                        statement.setString(3, identifier)
                        statement.setString(4, sha256(request.password))
                        statement.setBoolean(5, true)
                    }
                    val recordCode = "MR-${UUID.randomUUID().toString().replace("-", "").take(12).uppercase()}"
                    connection.prepareStatement(
                        """
                        INSERT INTO dbo.patients
                            (account_id, medical_record_code, full_name, identity_card, phone)
                        VALUES (?, ?, ?, ?, ?)
                        """.trimIndent()
                    ).use { statement ->
                        statement.setLong(1, newAccountId)
                        statement.setString(2, recordCode)
                        statement.setString(3, fullName)
                        statement.setString(4, identifier)
                        statement.setString(5, phone)
                        statement.executeUpdate()
                    }
                    newAccountId
                }
                call.respond(
                    HttpStatusCode.Created,
                    mapOf(
                        "data" to PatientRegistrationData(
                            accountId = accountId,
                            role = "PATIENT"
                        )
                    )
                )
            }

            post("/login") {
                val request = call.receive<LoginRequest>()
                val login = request.identifier?.trim()?.takeIf { it.isNotEmpty() }
                    ?: request.username?.trim()?.takeIf { it.isNotEmpty() }
                if (login == null || request.password.isBlank()) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("Identifier and password are required"))
                    return@post
                }

                val account = database.query { connection ->
                    connection.prepareStatement(
                        """
                        SELECT a.id, a.password_hash, a.active, r.code
                        FROM dbo.accounts a
                        JOIN dbo.roles r ON r.id = a.role_id
                        WHERE (a.identifier = ? OR a.username = ?)
                          AND (CAST(? AS VARCHAR(50)) IS NULL OR r.code = ?)
                        """.trimIndent()
                    ).use { statement ->
                        statement.maxRows = 1
                        statement.setString(1, login)
                        statement.setString(2, login)
                        statement.setString(3, request.role?.trim()?.uppercase())
                        statement.setString(4, request.role?.trim()?.uppercase())
                        statement.executeQuery().use { result ->
                            if (!result.next() ||
                                !result.getBoolean("active") ||
                                !MessageDigest.isEqual(
                                    result.getString("password_hash").lowercase().toByteArray(),
                                    sha256(request.password).toByteArray()
                                )
                            ) {
                                null
                            } else {
                                result.getLong("id") to result.getString(4)
                            }
                        }
                    }
                }

                if (account == null) {
                    call.respond(HttpStatusCode.Unauthorized, ApiError("Invalid credentials"))
                    return@post
                }

                val token = JWT.create()
                    .withIssuer(issuer)
                    .withAudience(audience)
                    .withClaim("account_id", account.first)
                    .withClaim("role", account.second)
                    .withExpiresAt(Date.from(Instant.now().plusSeconds(8 * 60 * 60)))
                    .sign(Algorithm.HMAC256(secret))

                call.respond(
                    mapOf(
                        "data" to ApiAuthData(
                            accountId = account.first,
                            role = account.second,
                            accessToken = token,
                            requiresOtp = account.second != "PATIENT"
                        )
                    )
                )
            }

            authenticate("auth-jwt") {
                post("/logout") {
                    call.respond(mapOf("data" to mapOf("logged_out" to true)))
                }
            }
        }
    }
}

fun sha256(value: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
