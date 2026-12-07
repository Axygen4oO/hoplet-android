package com.wdtt.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.URL
import javax.net.ssl.SSLException

object ServerVkHashes {
    private const val TAG = "VKHASH"

    enum class FailureType {
        HTTP_ERROR,
        TIMEOUT,
        NETWORK_ERROR,
        INVALID_RESPONSE,
        UNKNOWN_ERROR,
    }

    data class LoadResult(
        val hashes: List<String>,
        val requestUrl: String,
        val failureType: FailureType? = null,
        val errorMessage: String? = null,
    ) {
        val isSuccess: Boolean
            get() = failureType == null
    }

    suspend fun load(server: String, token: String, allowEmpty: Boolean = false): LoadResult =
        withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            val requestUrl = "https://$server/api/vkhashes"
            val hasBearer = token.isNotBlank()

            fun failure(type: FailureType, reason: String): LoadResult {
                android.util.Log.e(TAG, "ServerVkHashes.load failed: type=$type, reason=$reason")
                return LoadResult(
                    hashes = emptyList(),
                    requestUrl = requestUrl,
                    failureType = type,
                    errorMessage = reason,
                )
            }

            try {
                val url = URL(requestUrl)
                android.util.Log.d(
                    TAG,
                    "ServerVkHashes.load start: url=$requestUrl, host=${url.host}, port=${url.port}, hasAuthorizationBearer=$hasBearer"
                )

                conn = ControlApi.open(server, "/api/vkhashes")
                conn.requestMethod = "GET"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000

                if (token.isNotBlank()) {
                    conn.setRequestProperty(
                        "Authorization",
                        "Bearer $token"
                    )
                }

                android.util.Log.d(
                    TAG,
                    "ServerVkHashes.load executing request: method=${conn.requestMethod}, connectTimeout=${conn.connectTimeout}, readTimeout=${conn.readTimeout}"
                )

                val responseCode = try {
                    conn.responseCode
                } catch (error: javax.net.ssl.SSLException) {
                    if (hasBearer) throw error
                    conn.disconnect()
                    conn = (URL("http://$server/api/vkhashes").openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 2500
                        readTimeout = 5000
                    }
                    conn.responseCode
                }
                val responseMessage = conn.responseMessage.orEmpty()
                val responseText = try {
                    val responseStream = if (responseCode in 200..299) {
                        conn.inputStream
                    } else {
                        conn.errorStream ?: conn.inputStream
                    }
                    responseStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                } catch (e: IOException) {
                    android.util.Log.e(TAG, "Failed reading /api/vkhashes response", e)
                    ""
                }
                val errorText = try {
                    conn.errorStream?.bufferedReader()?.use { it.readText() }
                } catch (e: IOException) {
                    android.util.Log.e(TAG, "Failed reading /api/vkhashes errorStream", e)
                    null
                }

                android.util.Log.d(
                    TAG,
                    "ServerVkHashes.load response: code=$responseCode, message=$responseMessage, errorStream=$errorText, body=$responseText"
                )

                if (responseCode !in 200..299) {
                    return@withContext failure(
                        FailureType.HTTP_ERROR,
                        "HTTP $responseCode ($responseMessage), errorStream=$errorText, body=$responseText"
                    )
                }

                if (responseText.isBlank()) {
                    return@withContext failure(
                        FailureType.INVALID_RESPONSE,
                        "Response body is blank despite HTTP $responseCode"
                    )
                }

                android.util.Log.d(TAG, "ServerVkHashes.load raw JSON text: $responseText")
                val json = JSONObject(responseText)
                android.util.Log.d(TAG, "ServerVkHashes.load parsed JSON: ${json.toString()}")
                if (json.has("success") && !json.optBoolean("success", false)) {
                    return@withContext failure(
                        FailureType.INVALID_RESPONSE,
                        "JSON success=false, body=$responseText"
                    )
                }
                val arr = json.optJSONArray("hashes")
                if (arr == null && !(allowEmpty && json.has("hashes") && json.isNull("hashes"))) {
                    return@withContext failure(
                        FailureType.INVALID_RESPONSE,
                        "JSON does not contain hashes array, body=$responseText"
                    )
                }

                val parsedHashes = arr?.let { hashes ->
                    (0 until hashes.length()).map { hashes.getString(it).trim() }.filter { it.isNotEmpty() }
                }.orEmpty()
                android.util.Log.d(TAG, "ServerVkHashes.load parsed hashes: count=${parsedHashes.size}, hashes=$parsedHashes")
                if (parsedHashes.isEmpty() && !allowEmpty) {
                    return@withContext failure(
                        FailureType.INVALID_RESPONSE,
                        "JSON hashes array parsed successfully but produced an empty list"
                    )
                }
                LoadResult(
                    hashes = parsedHashes,
                    requestUrl = requestUrl,
                )

            } catch (e: SocketTimeoutException) {
                android.util.Log.e(TAG, "ServerVkHashes.load timeout exception for url=$requestUrl", e)
                failure(FailureType.TIMEOUT, "SocketTimeoutException: ${e.message}")
            } catch (e: UnknownHostException) {
                android.util.Log.e(TAG, "ServerVkHashes.load unknown host for url=$requestUrl", e)
                failure(FailureType.NETWORK_ERROR, "UnknownHostException: ${e.message}")
            } catch (e: SSLException) {
                android.util.Log.e(TAG, "ServerVkHashes.load SSL exception for url=$requestUrl", e)
                failure(FailureType.NETWORK_ERROR, "SSLException: ${e.message}")
            } catch (e: IOException) {
                android.util.Log.e(TAG, "ServerVkHashes.load IO exception for url=$requestUrl", e)
                failure(FailureType.NETWORK_ERROR, "${e.javaClass.simpleName}: ${e.message}")
            } catch (e: Exception) {
                android.util.Log.e(TAG, "ServerVkHashes.load unexpected exception for url=$requestUrl", e)
                failure(FailureType.UNKNOWN_ERROR, "${e.javaClass.name}: ${e.message}")
            } finally {
                android.util.Log.d(TAG, "ServerVkHashes.load disconnect: url=$requestUrl")
                conn?.disconnect()
            }
        }

    suspend fun update(server: String, token: String, hashes: List<String>): Result<Unit> =
        update(token, hashes) { ControlApi.open(server, "/api/vkhashes") }

    internal suspend fun update(
        token: String, hashes: List<String>, open: () -> HttpURLConnection,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = open()
                try {
                    conn.requestMethod = "POST"
                    conn.instanceFollowRedirects = false
                    conn.doOutput = true
                    conn.connectTimeout = 5000
                    conn.readTimeout = 5000
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setRequestProperty("Authorization", "Bearer $token")
                    val body = JSONObject().put("hashes", JSONArray(hashes)).toString()
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    val status = conn.responseCode
                    if (status !in 200..299) {
                        throw IOException(
                            if (status == 401 || status == 403) "Войдите снова как администратор сервера"
                            else "Сервер вернул HTTP $status"
                        )
                    }
                    if (status != HttpURLConnection.HTTP_NO_CONTENT) {
                        val response = conn.inputStream.bufferedReader().use { JSONObject(it.readText()) }
                        if (!response.optBoolean("success")) {
                            throw IOException("Сервер не подтвердил сохранение хешей VK")
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            }
        }
}
