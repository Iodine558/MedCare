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

@Serializable
data class LoginRequest(
    val identifier: String? = null,
    val username: String? = null,
    val password: String,
    val role: String? = null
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
