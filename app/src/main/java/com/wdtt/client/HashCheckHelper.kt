package com.wdtt.client

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicBoolean

data class HashCheckResult(
    val hash: String,
    val status: String,
    val message: String,
)

object HashCheckHelper {
    /**
     * Проверяет хеши в выбранном режиме входа. Для повторяющихся хешей один
     * результат используется во всех соответствующих слотах.
     * [onUpdate] вызывается в контексте проверки, вне Main.
     */
    suspend fun checkHashes(
        context: Context,
        hashes: List<Pair<Int, String>>,
        captchaMode: String = "auto",
        vkAnonPath: String = "vkcalls",
        goDnsArg: String = "yandex",
        useVkAccount: Boolean = false,
        onUpdate: suspend (Int, HashCheckResult) -> Unit = { _, _ -> },
    ): Map<Int, HashCheckResult> = withContext(Dispatchers.IO) {
        if (hashes.isEmpty()) return@withContext emptyMap()

        val slotsByHash = hashes.groupBy(keySelector = { it.second }, valueTransform = { it.first })
        val uniqueHashes = slotsByHash.keys
        val report: suspend (HashCheckResult) -> Unit = { result ->
            for (slot in slotsByHash.getValue(result.hash)) onUpdate(slot, result)
        }
        val results = if (useVkAccount) {
            checkWithAccount(context, uniqueHashes, report)
        } else {
            checkAnonymously(context, uniqueHashes, captchaMode, vkAnonPath, goDnsArg, report)
        }
        hashes.associate { (slot, hash) -> slot to results.getValue(hash) }
    }

    private suspend fun checkWithAccount(
        context: Context,
        hashes: Set<String>,
        report: suspend (HashCheckResult) -> Unit,
    ): Map<String, HashCheckResult> {
        val results = mutableMapOf<String, HashCheckResult>()
        var cancelled = false
        for (hash in hashes) {
            val result = when {
                cancelled -> HashCheckResult(hash, "cancelled", "Остановлено")
                !VkAuthWebViewManager.hasVkSessionCookie() ->
                    HashCheckResult(hash, "auth_required", "Войдите в аккаунт в разделе «ВКонтакте» и повторите проверку")
                else -> {
                    report(HashCheckResult(hash, "checking", "Входим в звонок через аккаунт VK…"))
                    val auth = VkAuthWebViewManager.authenticate(context, hash)
                    auth.fold(
                        onSuccess = { HashCheckResult(hash, "ok", "Получены параметры TURN через аккаунт VK") },
                        onFailure = { error ->
                            if (error is CancellationException) throw error
                            cancelled = error.message == "Cancelled"
                            if (cancelled) HashCheckResult(hash, "cancelled", "Остановлено")
                            else HashCheckResult(hash, "error", error.message ?: "Не удалось войти в звонок VK")
                        },
                    )
                }
            }
            results[hash] = result
            report(result)
        }
        return results
    }

    private suspend fun checkAnonymously(
        context: Context,
        hashes: Set<String>,
        captchaMode: String,
        vkAnonPath: String,
        goDnsArg: String,
        report: suspend (HashCheckResult) -> Unit,
    ): Map<String, HashCheckResult> = coroutineScope {
        val binaryPath = context.applicationInfo.nativeLibraryDir + "/libclient.so"
        if (!java.io.File(binaryPath).exists()) {
            return@coroutineScope hashes.associateWith { hash ->
                HashCheckResult(hash, "error", "Бинарный клиент не найден")
            }
        }

        val cmd = mutableListOf(
            binaryPath,
            "-check-hashes",
            "-vk", hashes.joinToString(","),
            "-captcha-mode", captchaMode,
            "-vk-auth", "anonymous",
            "-vk-anon-path", if (vkAnonPath.equals("legacy", true)) "legacy" else "vkcalls",
            "-go-dns", goDnsArg,
            "-device-id",
            android.provider.Settings.Secure.getString(
                context.contentResolver,
                android.provider.Settings.Secure.ANDROID_ID
            ) ?: "unknown",
        )

        val process = ProcessBuilder(cmd)
            .directory(context.filesDir)
            .redirectErrorStream(true)
            .apply {
                environment()["LD_LIBRARY_PATH"] = context.applicationInfo.nativeLibraryDir
            }
            .start()

        val parsed = mutableMapOf<String, HashCheckResult>()
        val timedOut = AtomicBoolean(false)
        var currentHash: String? = null
        val timeoutMs = (hashes.size * 100_000L).coerceAtLeast(90_000L)
        val startedAutoWebView = !TunnelManager.enabled.value

        fun stopProcess() {
            ManlCaptchaWebViewManager.cancelCaptcha(process)
            if (process.isAlive) {
                runCatching { process.destroyForcibly() }
            }
        }

        val processCancellation = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                stopProcess()
            }
        }

        if (startedAutoWebView) {
            CaptchaWebViewManager.onTunnelStart(context.applicationContext)
        }

        val killer = Thread {
            try {
                Thread.sleep(timeoutMs)
                if (process.isAlive) {
                    timedOut.set(true)
                    stopProcess()
                }
            } catch (_: InterruptedException) {
            }
        }.apply {
            isDaemon = true
            start()
        }

        try {
            val writer = process.outputStream.bufferedWriter(Charsets.UTF_8)
            val reader = BufferedReader(InputStreamReader(process.inputStream))

            while (currentCoroutineContext().isActive) {
                val line = reader.readLine() ?: break
                when {
                    line.startsWith("HASH_CHECK_START|") -> {
                        currentHash = line.split("|", limit = 3).getOrNull(2)
                        val hash = currentHash?.takeIf { it in hashes } ?: continue
                        report(HashCheckResult(hash, "checking", "Проверяем VK-хеш…"))
                    }

                    line.startsWith("CAPTCHA_SOLVE|") -> {
                        val payload = line.substringAfter("CAPTCHA_SOLVE|")
                        val parts = payload.split("|", limit = 3)
                        val mode = parts.getOrNull(0).orEmpty()
                        val redirectUri = parts.getOrNull(1).orEmpty()
                        val sessionToken = parts.getOrNull(2).orEmpty()

                        if (redirectUri.isNotBlank() && sessionToken.isNotBlank()) {
                            currentHash?.takeIf { it in hashes }?.let { hash ->
                                report(HashCheckResult(hash, "solving_captcha", "VK запросил капчу, решаем…"))
                            }

                            val captchaResult = runCatching {
                                val normalized = mode.lowercase().trim()
                                if (normalized == "manual") {
                                    when (val result = ManlCaptchaWebViewManager.solveCaptcha(context, redirectUri, process)) {
                                        is ManualCaptchaResult.Success -> result.token
                                        is ManualCaptchaResult.Failure -> "error:${result.reason.protocolError}"
                                    }
                                } else {
                                    CaptchaWebViewManager.solveCaptchaAsync(
                                        redirectUri,
                                        sessionToken
                                    )
                                }
                            }.getOrElse { err ->
                                if (err is CancellationException) throw err
                                "error:${err.message ?: "captcha failed"}"
                            }

                            writer.write("CAPTCHA_RESULT|$captchaResult\n")
                            writer.flush()
                        } else {
                            writer.write("CAPTCHA_RESULT|error:invalid CAPTCHA_SOLVE format\n")
                            writer.flush()
                        }
                    }

                    line.startsWith("HASH_CHECK|") -> {
                        val parts = line.split("|", limit = 5)
                        if (parts.size >= 5) {
                            currentHash = null
                            val hash = parts[2].takeIf { it in hashes } ?: continue
                            val result = anonymousResult(hash, parts[3], parts[4])
                            parsed[hash] = result
                            report(result)
                        }
                    }
                }
            }

            process.waitFor()
        } catch (e: CancellationException) {
            throw e
        } catch (_: java.io.IOException) {
            // A stopped process can close its streams before a final result arrives.
        } finally {
            killer.interrupt()
            processCancellation.cancel()
            stopProcess()
            if (startedAutoWebView && !TunnelManager.enabled.value) {
                CaptchaWebViewManager.onTunnelStop()
            }
        }

        hashes.associateWith { hash ->
            parsed[hash] ?: if (timedOut.get()) {
                HashCheckResult(hash, "network", "Проверка не завершилась за отведённое время")
            } else {
                HashCheckResult(hash, "error", "Нет ответа проверки")
            }
        }
    }

    internal fun anonymousResult(hash: String, status: String, message: String): HashCheckResult {
        if (status == "auth_required" || message.contains("call requires auth", ignoreCase = true)) {
            return HashCheckResult(hash, "auth_required", "Для гостевого входа нужна ссылка, которая открывается без аккаунта VK")
        }
        return HashCheckResult(hash, status, message.ifBlank { defaultMessage(status) })
    }

    fun statusLabel(status: String): String = when (status) {
        "ok" -> "живой"
        "dead" -> "закрыт"
        "captcha" -> "капча"
        "limited" -> "лимит"
        "network" -> "сеть"
        "auth_required" -> "нужен вход"
        "checking" -> "проверка"
        "solving_captcha" -> "капча…"
        "pending" -> "очередь"
        "cancelled" -> "стоп"
        else -> "ошибка"
    }

    private fun defaultMessage(status: String): String = when (status) {
        "ok" -> "TURN доступен"
        "dead" -> "Звонок закрыт или хеш недействителен"
        "captcha" -> "Нужна капча VK"
        "limited" -> "VK ограничил частоту запросов"
        "network" -> "Не достучались по сети/DNS"
        "cancelled" -> "Остановлено"
        else -> "Диагностика не удалась"
    }
}
