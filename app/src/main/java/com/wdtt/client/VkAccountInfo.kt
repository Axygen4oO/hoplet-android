package com.wdtt.client

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.webkit.CookieManager
import android.webkit.WebSettings
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class VkAccount(val id: Long, val name: String)

object VkAccountInfo {
    private const val API_VERSION = "5.199"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    suspend fun current(context: Context): VkAccount? = withContext(Dispatchers.IO) {
        if (!VkAuthWebViewManager.hasVkSessionCookie()) return@withContext null
        runCatching {
            val token = readWebToken(context.applicationContext) ?: return@runCatching null
            parse(request(token))
        }.getOrNull()
    }

    private fun readWebToken(context: Context): String? {
        val cookies = CookieManager.getInstance()
        val userAgent = WebSettings.getDefaultUserAgent(context)
        for (domain in listOf("vk.ru", "vk.com")) {
            val loginOrigin = "https://login.$domain"
            val session = cookies.getCookie("$loginOrigin/").orEmpty()
            if (session.isBlank()) continue
            val form = FormBody.Builder()
                .add("version", "1")
                .add("app_id", "6287487")
                .add("access_token", "")
                .build()
            val request = Request.Builder()
                .url("$loginOrigin/?act=web_token")
                .header("Cookie", session)
                .header("User-Agent", userAgent)
                .header("Origin", "https://$domain")
                .header("Referer", "https://$domain/")
                .post(form)
                .build()
            val token = client.newCall(request).execute().use { response ->
                val json = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                json?.optJSONObject("data")?.optString("access_token").orEmpty()
            }
            if (token.isNotBlank()) return token
        }
        return null
    }

    private fun request(token: String): String {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("api.vk.ru")
            .addPathSegments("method/users.get")
            .addQueryParameter("access_token", token)
            .addQueryParameter("v", API_VERSION)
            .build()
        return client.newCall(Request.Builder().url(url).get().build()).execute().use {
            it.body?.string().orEmpty()
        }
    }

    internal fun parse(body: String): VkAccount? {
        val user = runCatching { JSONObject(body) }.getOrNull()
            ?.optJSONArray("response")
            ?.optJSONObject(0)
            ?: return null
        val id = user.optLong("id")
        if (id <= 0) return null
        val name = listOf(user.optString("first_name"), user.optString("last_name"))
            .filter { it.isNotBlank() }
            .joinToString(" ")
        return VkAccount(id, name)
    }
}
