package com.example.medcare.data

import com.example.medcare.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

sealed class ApiException(message: String) : IOException(message) {
    class OfflineException(message: String = "Không có kết nối mạng.") : ApiException(message)
    class UnauthorizedException(message: String = "Phiên đăng nhập đã hết hạn.") : ApiException(message)
    class ServerException(val code: Int, message: String) : ApiException(message)
}

data class ApiAuthResponse(
    val accountId: Long,
    val role: UserRole,
    val accessToken: String,
    val requiresOtp: Boolean = false
)

enum class AiChatRole(val wireValue: String) {
    USER("user"),
    ASSISTANT("assistant")
}

data class AiChatTurn(
    val role: AiChatRole,
    val content: String
)

class MedCareApiClient(
    private val baseUrl: String = BuildConfig.MEDCARE_API_BASE_URL.trimEnd('/'),
    private val tokenProvider: () -> String? = { null },
    private val onUnauthorized: () -> Unit = {},
    private val onConnectionLost: () -> Unit = onUnauthorized
) {
    val isConfigured: Boolean
        get() = baseUrl.startsWith("http://") || baseUrl.startsWith("https://")

    suspend fun login(identifier: String, password: String, roleCode: String): ApiAuthResponse =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("identifier", identifier.trim())
                put("password", password)
                put("role", roleCode)
            }
            val response = requestJson("POST", "/auth/login", payload, requireAuth = false)
            val data = response.optJSONObject("data") ?: response
            val role = UserRole.entries.firstOrNull {
                it.code.equals(data.optString("role", roleCode), ignoreCase = true)
            } ?: UserRole.PATIENT
            ApiAuthResponse(
                accountId = data.getLong("account_id"),
                role = role,
                accessToken = data.optString("access_token", ""),
                requiresOtp = data.optBoolean("requires_otp", role != UserRole.PATIENT)
            )
        }

    suspend fun registerPatient(
        fullName: String,
        identifier: String,
        phone: String,
        password: String
    ) = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("full_name", fullName)
            put("identifier", identifier)
            put("phone", phone)
            put("password", password)
        }
        requestJson("POST", "/auth/register", payload, requireAuth = false)
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        runCatching {
            requestJson("POST", "/auth/logout", JSONObject(), requireAuth = true)
        }
    }

    suspend fun fetchJsonObject(path: String): JSONObject = withContext(Dispatchers.IO) {
        requestJson("GET", path, null, requireAuth = true)
    }

    suspend fun fetchJsonArray(path: String): JSONArray = withContext(Dispatchers.IO) {
        val obj = requestJson("GET", path, null, requireAuth = true)
        obj.optJSONArray("items") ?: obj.optJSONArray("data") ?: JSONArray()
    }

    suspend fun fetchDoctorNotifications(): JSONArray = withContext(Dispatchers.IO) {
        requestJson("GET", "/doctor/notifications", null, requireAuth = true, notifyConnectionLost = false)
            .getJSONArray("items")
    }

    suspend fun postJsonObject(path: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        requestJson("POST", path, body, requireAuth = true)
    }

    suspend fun putJsonObject(path: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        requestJson("PUT", path, body, requireAuth = true)
    }

    suspend fun deleteJsonObject(path: String): JSONObject = withContext(Dispatchers.IO) {
        requestJson("DELETE", path, null, requireAuth = true)
    }

    suspend fun sendAiChatMessage(messages: List<AiChatTurn>): String = withContext(Dispatchers.IO) {
        require(messages.isNotEmpty()) { "At least one chat message is required." }
        val payload = JSONObject().put(
            "messages",
            JSONArray().apply {
                messages.forEach { message ->
                    put(
                        JSONObject()
                            .put("role", message.role.wireValue)
                            .put("content", message.content)
                    )
                }
            }
        )
        val response = requestJson(
            "POST",
            "/ai/chat",
            payload,
            requireAuth = true,
            notifyConnectionLost = false,
            readTimeoutMs = 60_000
        )
        val data = response.optJSONObject("data") ?: response
        data.optString("reply").trim().takeIf { it.isNotEmpty() }
            ?: throw ApiException.ServerException(502, "Máy chủ AI trả về phản hồi không hợp lệ.")
    }

    /** Tải tệp lên theo luồng; [onProgress] chạy từ 0 tới 1 theo số byte đã gửi. Trả về mã tệp trên máy chủ. */
    suspend fun uploadMedia(file: java.io.File, mime: String, onProgress: (Float) -> Unit): Long =
        withContext(Dispatchers.IO) {
            val connection = openMedia("/media", "POST").apply {
                doOutput = true
                setRequestProperty("Content-Type", mime)
                setFixedLengthStreamingMode(file.length())
            }
            mediaCall(connection) {
                file.inputStream().use { input ->
                    connection.outputStream.use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var sent = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            sent += read
                            onProgress(sent.toFloat() / file.length())
                        }
                    }
                }
                checkMediaStatus(connection)
                val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                JSONObject(text).getJSONObject("data").getLong("id")
            }
        }

    suspend fun downloadMedia(id: Long, target: java.io.File) = withContext(Dispatchers.IO) {
        val connection = openMedia("/media/$id", "GET")
        mediaCall(connection) {
            checkMediaStatus(connection)
            connection.inputStream.use { input -> target.outputStream().use(input::copyTo) }
            Unit
        }
    }

    private fun openMedia(path: String, method: String): HttpURLConnection {
        if (!isConfigured) throw ApiException.OfflineException("Chưa cấu hình MEDCARE_API_BASE_URL trong local.properties.")
        val token = tokenProvider()?.takeIf { it.isNotBlank() } ?: throw ApiException.UnauthorizedException()
        return (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
        }
    }

    private fun checkMediaStatus(connection: HttpURLConnection) {
        val status = connection.responseCode
        if (status in 200..299) return
        val text = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val message = runCatching { JSONObject(text).optString("message") }.getOrNull()?.takeIf { it.isNotBlank() }
        throw ApiException.ServerException(status, message ?: "Máy chủ từ chối tệp (HTTP $status).")
    }

    private inline fun <T> mediaCall(connection: HttpURLConnection, block: () -> T): T = try {
        block()
    } catch (error: ApiException) {
        throw error
    } catch (_: IOException) {
        throw ApiException.OfflineException("Kết nối bị gián đoạn khi truyền tệp.")
    } finally {
        connection.disconnect()
    }

    private fun requestJson(
        method: String,
        path: String,
        body: JSONObject?,
        requireAuth: Boolean,
        notifyConnectionLost: Boolean = true,
        readTimeoutMs: Int = BuildConfig.MEDCARE_API_READ_TIMEOUT_MS
    ): JSONObject {
        if (!isConfigured) {
            throw ApiException.OfflineException("Chưa cấu hình MEDCARE_API_BASE_URL trong local.properties.")
        }
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        val connection = (URL("$baseUrl$normalizedPath").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = readTimeoutMs
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
            }
            if (requireAuth) {
                val token = tokenProvider()?.takeIf { it.isNotBlank() }
                    ?: run {
                        onUnauthorized()
                        throw ApiException.UnauthorizedException()
                    }
                setRequestProperty("Authorization", "Bearer $token")
            }
        }

        return try {
            if (body != null) {
                connection.outputStream.use { os ->
                    os.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }
            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val rawText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (statusCode == HttpURLConnection.HTTP_UNAUTHORIZED) {
                if (requireAuth) onUnauthorized()
                throw ApiException.UnauthorizedException()
            }
            if (statusCode !in 200..299) {
                val errMsg = runCatching { JSONObject(rawText).optString("message") }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: "Lỗi máy chủ (HTTP $statusCode)."
                throw ApiException.ServerException(statusCode, errMsg)
            }

            if (rawText.isBlank()) JSONObject()
            else if (rawText.trimStart().startsWith("[")) JSONObject().put("items", JSONArray(rawText))
            else JSONObject(rawText)
        } catch (e: ApiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            if (requireAuth && notifyConnectionLost) onConnectionLost()
            throw ApiException.OfflineException("Hết thời gian kết nối tới máy chủ thử nghiệm.")
        } catch (e: IOException) {
            if (requireAuth && notifyConnectionLost) onConnectionLost()
            throw ApiException.OfflineException("Mất kết nối mạng hoặc không thể truy cập máy chủ.")
        } finally {
            connection.disconnect()
        }
    }
}