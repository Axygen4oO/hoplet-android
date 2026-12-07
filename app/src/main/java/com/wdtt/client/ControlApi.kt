package com.wdtt.client

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal data class SubscriptionCheck(val error: String? = null, val teamsCallQueueUrl: String? = null)

internal object ControlApi {
    fun open(endpoint: String, path: String): HttpURLConnection =
        openHttps("https://$endpoint", path)

    fun openSubscription(endpoint: String, path: String): HttpURLConnection =
        openHttps(subscriptionOrigin(endpoint), path)

    // The issued profiles use the VPN port. Nginx terminates HTTPS for subscriptions on the same IP.
    internal fun subscriptionOrigin(endpoint: String): String = when (endpoint) {
        "138.124.96.127:56000" -> "https://138.124.96.127:56443"
        else -> "https://$endpoint"
    }

    private fun openHttps(origin: String, path: String): HttpURLConnection =
        (URL("$origin$path").openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
        }

    suspend fun checkSubscription(endpoint: String, password: String, deviceId: String): SubscriptionCheck =
        withContext(Dispatchers.IO) {
            try {
                val conn = openSubscription(endpoint, "/api/profile/status").apply {
                    requestMethod = "POST"
                    connectTimeout = 2_500
                    readTimeout = 2_500
                    useCaches = false
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                }
                try {
                    val body = "password=" + URLEncoder.encode(password, "UTF-8") +
                        "&device_id=" + URLEncoder.encode(deviceId, "UTF-8")
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    when (conn.responseCode) {
                        HttpURLConnection.HTTP_UNAUTHORIZED ->
                            SubscriptionCheck("Подписка недействительна. Свяжитесь с администратором.")
                        HttpURLConnection.HTTP_OK ->
                            readSubscriptionStatus(endpoint, conn.inputStream.bufferedReader().use { it.readText() })
                        else -> SubscriptionCheck()
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // An unavailable control API leaves the subscription check to the encrypted tunnel.
                SubscriptionCheck()
            }
        }

    internal fun readSubscriptionStatus(endpoint: String, body: String): SubscriptionCheck {
        val status = JSONObject(body)
        val error = when (status.optString("subscription_status")) {
            "expired" -> "Подписка истекла. Продлите её через администратора."
            "blocked" -> "Подписка заблокирована. Свяжитесь с администратором."
            else -> {
                val max = status.optInt("max_devices", 1).coerceAtLeast(1)
                val bound = status.optInt("bound_devices", 0)
                if (bound >= max && !status.optBoolean("is_current_bound") && !status.optBoolean("is_main_password")) {
                    "Достигнут лимит устройств ($bound/$max)."
                } else null
            }
        }
        val queueUrl = if (error == null && status.optBoolean("teams_call_queue")) {
            "${subscriptionOrigin(endpoint)}/api/profile/status?action=teams_call_slot"
        } else null
        return SubscriptionCheck(error, queueUrl)
    }
}
