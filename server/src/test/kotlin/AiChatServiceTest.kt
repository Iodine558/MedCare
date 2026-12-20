package com.example

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.net.InetSocketAddress
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AiChatServiceTest {
    @Test
    fun `sends authenticated chat history and returns provider reply`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var receivedAuthorization: String? = null
        var receivedMessages = emptyList<String>()
        server.createContext("/v1/chat/completions") { exchange ->
            receivedAuthorization = exchange.requestHeaders.getFirst("Authorization")
            val requestBody = exchange.requestBody.bufferedReader().use { it.readText() }
            val request = Json.parseToJsonElement(requestBody).jsonObject
            receivedMessages = request["messages"]!!.jsonArray.map {
                it.jsonObject["content"]!!.jsonPrimitive.content
            }
            val response = """{"choices":[{"message":{"content":"Drink water and rest."}}]}"""
                .toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()

        try {
            val service = AiChatService(
                apiUrl = "http://127.0.0.1:${server.address.port}/v1/chat/completions",
                apiKey = "test-key",
                model = "test-model"
            )
            val reply = runBlocking {
                service.reply(listOf(AiChatTurn("user", "I have a mild headache.")))
            }

            assertEquals("Drink water and rest.", reply)
            assertEquals("Bearer test-key", receivedAuthorization)
            assertEquals(2, receivedMessages.size)
            assertEquals("I have a mild headache.", receivedMessages.last())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `fails clearly when provider credentials are missing`() {
        val service = AiChatService(apiKey = null, model = null)

        assertFailsWith<AiChatConfigurationException> {
            runBlocking {
                service.reply(listOf(AiChatTurn("user", "Hello")))
            }
        }
    }
}
