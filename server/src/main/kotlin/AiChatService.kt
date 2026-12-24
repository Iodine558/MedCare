package com.example

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL

@kotlinx.serialization.Serializable
data class AiChatTurn(
    val role: String,
    val content: String
)

@kotlinx.serialization.Serializable
data class AiChatRequest(
    val messages: List<AiChatTurn>
)

class AiChatConfigurationException : Exception()

class AiChatProviderException(val statusCode: Int) : Exception()

class AiChatService(
    private val apiUrl: String? = System.getenv("MEDCARE_AI_API_URL")
        ?: "https://api.openai.com/v1/chat/completions",
    private val apiKey: String? = System.getenv("MEDCARE_AI_API_KEY"),
    private val model: String? = System.getenv("MEDCARE_AI_MODEL")
) {
    suspend fun reply(messages: List<AiChatTurn>): String = withContext(Dispatchers.IO) {
        val endpoint = apiUrl?.takeIf(String::isNotBlank)
            ?: throw AiChatConfigurationException()
        val token = apiKey?.takeIf(String::isNotBlank)
            ?: throw AiChatConfigurationException()
        val modelName = model?.takeIf(String::isNotBlank)
            ?: throw AiChatConfigurationException()
        val endpointUrl = try {
            URI.create(endpoint).toURL()
        } catch (_: IllegalArgumentException) {
            throw AiChatConfigurationException()
        } catch (_: MalformedURLException) {
            throw AiChatConfigurationException()
        }
        if (!endpointUrl.protocol.equals("https", ignoreCase = true) &&
            !(endpointUrl.protocol == "http" && endpointUrl.host in LOCAL_HTTP_HOSTS)
        ) {
            throw AiChatConfigurationException()
        }

        val payload = buildJsonObject {
            put("model", modelName)
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "system")
                            put("content", SYSTEM_PROMPT)
                        }
                    )
                    messages.forEach { message ->
                        add(
                            buildJsonObject {
                                put("role", message.role)
                                put("content", message.content)
                            }
                        )
                    }
                }
            )
        }
        val connection = (endpointUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Authorization", "Bearer $token")
        }

        try {
            connection.outputStream.use { output ->
                output.write(payload.toString().toByteArray(Charsets.UTF_8))
            }
            val statusCode = connection.responseCode
            val responseStream = if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val responseBody = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (responseBody.length > MAX_RESPONSE_LENGTH || statusCode !in 200..299) {
                throw AiChatProviderException(statusCode)
            }

            val response = try {
                Json.parseToJsonElement(responseBody).jsonObject
            } catch (_: SerializationException) {
                throw AiChatProviderException(statusCode)
            }
            try {
                response["choices"]
                    ?.jsonArray
                    ?.firstOrNull()
                    ?.jsonObject
                    ?.get("message")
                    ?.jsonObject
                    ?.get("content")
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.trim()
                    ?.takeIf(String::isNotEmpty)
                    ?: throw AiChatProviderException(statusCode)
            } catch (_: IllegalArgumentException) {
                throw AiChatProviderException(statusCode)
            } catch (_: IllegalStateException) {
                throw AiChatProviderException(statusCode)
            }
        } catch (_: SocketTimeoutException) {
            throw AiChatProviderException(HttpURLConnection.HTTP_GATEWAY_TIMEOUT)
        } catch (_: IOException) {
            throw AiChatProviderException(HttpURLConnection.HTTP_BAD_GATEWAY)
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val MAX_RESPONSE_LENGTH = 1_000_000
        val LOCAL_HTTP_HOSTS = setOf("localhost", "127.0.0.1", "::1")
        const val SYSTEM_PROMPT =
            "You are MedCare's virtual consulting doctor. Reply in the user's language, warmly and briefly. " +
                "Work like a first consultation: when key facts are missing, ask 2 to 4 short follow-up questions " +
                "(onset, severity, location, accompanying symptoms, medical history, medicines, allergies, pregnancy). " +
                "Once you know enough, answer in this order: possible causes from most to least likely, what to do at home, " +
                "warning signs that need care, and the suitable specialty. Present causes as possibilities, never as a " +
                "confirmed diagnosis; do not prescribe doses or tell the user to start, stop or change medicines. " +
                "Do not claim access to medical records. If there are red flags such as chest pain, severe breathing " +
                "difficulty, stroke signs, seizures, fainting, heavy bleeding or suicidal thoughts, say first that the user " +
                "must call 115 or go to the nearest emergency department now. End every answer by noting that it is for " +
                "reference only, does not replace a doctor's diagnosis, and that an in-person visit is recommended."
    }
}
