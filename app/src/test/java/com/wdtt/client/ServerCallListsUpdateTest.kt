package com.wdtt.client

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

class ServerCallListsUpdateTest {
    @Test
    fun serverEditorsRequireSuccessfulAuthorizedWrites() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val hash = "VkTestHash_0123456789"

        fun handle(path: String, key: String, expectedValue: String, successCode: Int) {
            server.createContext(path) { request ->
                val body = request.requestBody.bufferedReader().use { JSONObject(it.readText()) }
                val code = when {
                    request.requestMethod != "POST" -> 405
                    request.requestHeaders.getFirst("Authorization") != "Bearer test-admin" -> 401
                    body.getJSONArray(key).optString(0) != expectedValue && key == "links" -> 400
                    else -> successCode
                }
                if (code == 200) {
                    val response = JSONObject()
                        .put("success", body.getJSONArray(key).optString(0) == expectedValue)
                        .toString().toByteArray(Charsets.UTF_8)
                    request.sendResponseHeaders(code, response.size.toLong())
                    request.responseBody.use { it.write(response) }
                } else {
                    request.sendResponseHeaders(code, -1)
                }
                request.close()
            }
        }

        handle("/api/vkhashes", "hashes", hash, 200)
        server.start()
        try {
            val endpoint = "127.0.0.1:${server.address.port}"
            val open = { java.net.URL("http://$endpoint/api/vkhashes").openConnection() as java.net.HttpURLConnection }
            runBlocking {
                assertTrue(ServerVkHashes.update("expired", listOf(hash), open).isFailure)
                assertTrue(ServerVkHashes.update("test-admin", listOf("incorrect-hash"), open).isFailure)
                assertTrue(ServerVkHashes.update("test-admin", listOf(hash), open).isSuccess)
            }
        } finally {
            server.stop(0)
        }
    }
}
