package com.wdtt.client

import android.annotation.SuppressLint
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import android.os.SystemClock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.math.pow

import androidx.compose.runtime.Stable



@Stable
data class LogEntry(
    val key: String,
    val message: String,
    val count: Int = 1,
    val priority: Int = 99, // 0 - Creds, 1 - DTLS, 2 - Ready, 3 - Stats, 99 - Errors/Other
    val isError: Boolean = false
)

private data class RecoveryTrigger(
    val reason: String,
    val details: String? = null,
    val stabilizationDelayMs: Long = 0L,
)

private data class RecoverySession(
    val id: Long,
    val startedAtMs: Long,
    val loggedSteps: MutableSet<String> = mutableSetOf(),
)

private class CaptchaReply(val value: String, val stopTunnel: Boolean = false)

private class ManualCaptchaFailure(val reason: ManualCaptchaEnd) : IllegalStateException(reason.message)

object TunnelManager {
    // 100% защита от утечек: единый управляемый глобальный Scope
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val processLock = Any()
    private var process: Process? = null
    private var readerJob: Job? = null
    private var nextSessionId = 0L
    private val expectedStopSessionIds = Collections.synchronizedSet(mutableSetOf<Long>())

    @Volatile
    private var activeSessionId = 0L

    private var startJob: Job? = null

    private const val CONNECT_STOP_GRACE_MS = 3_000L

    private var watchdogJob: Job? = null
    private var detailedLogsJob: Job? = null
    private var wgHelper: WireGuardHelper? = null
    private var rawTunSocketName: String? = null

    @Volatile
    private var isDetailedLogsEnabled = false

    // Error counters for circuit breaker
    private var floodCount = 0
    private var mismatchCount = 0
    private var refusedCount = 0
    private var currentHashErrorCount = 0
    private var wrapAuthTimeoutCount = 0
    private var processStartedAtMs = 0L
    private var lastActiveAtMs = 0L
    private var lastStatsReceivedAtMs = 0L
    @Volatile private var lastReconnectAtMs = 0L
    private val reconnectMutex = Mutex()
    @Volatile private var recoveryGeneration = 0L
    @Volatile private var networkPaused = false
    @Volatile private var subscriptionChecked = false
    @Volatile private var teamsCallQueueUrl: String? = null

    private const val STALE_STATS_MS = 90_000L
    private const val HEALTH_CHECK_GRACE_MS = 120_000L
    private const val MIN_RECONNECT_INTERVAL_MS = 10_000L
    private const val DEFAULT_RECOVERY_STABILIZATION_MS = 1_500L
    private var activeHashIndex = 0 // 0: primary, 1: secondary
    private var currentParams: TunnelParams? = null
    private var lastContext: java.lang.ref.WeakReference<Context>? = null
    private var forceRegenerateUA = false // принудительная перегенерация UA при ошибках
    private var currentCaptchaMode = "wv" // режим обхода капчи: "wv" или "rjs"
    private var currentCaptchaSolveMethod = "auto" // "manual" или "auto"
    private var restartAttempts = 0
    private val maxRestartBackoffSec = 30

    private var activeProfileId = ""
    private var lastSavedTrafficMb = 0.0
    private var lastSessionTrafficMb = 0.0
    private var recoverySessionCounter = 0L

    @Volatile
    private var activeRecoverySession: RecoverySession? = null

    val enabled = MutableStateFlow(false)
    val running = MutableStateFlow(false)

    /** true с момента нажатия «Подключить» до запуска Go-процесса или ошибки/отмены. */
    val isConnecting = MutableStateFlow(false)
    /** Epoch ms когда текущий Go-процесс стал running; 0 если не подключён. */
    val connectedSinceMs = MutableStateFlow(0L)

    val logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val unreadErrorCount = MutableStateFlow(0)
    val config = MutableStateFlow<String?>(null)
    val stats = MutableStateFlow("Ожидание данных...")
    val activeWorkers = MutableStateFlow(0)
    val isReconnecting = MutableStateFlow(false)
val showBlockerWarning = MutableStateFlow(false)


    fun formatUptime(elapsedMs: Long): String {
        val totalSec = (elapsedMs.coerceAtLeast(0L)) / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private fun markRunning(value: Boolean) {
        running.value = value
        connectedSinceMs.value = if (value) System.currentTimeMillis() else 0L
    }

    private fun bindProcess(proc: Process): Long = synchronized(processLock) {
        process = proc
        val sessionId = ++nextSessionId
        activeSessionId = sessionId
        sessionId
    }

    private fun currentProcess(): Process? = synchronized(processLock) {
        process
    }

    private fun isActiveSession(sessionId: Long, proc: Process? = null): Boolean =
        synchronized(processLock) {
            activeSessionId == sessionId && (proc == null || process === proc)
        }

    private fun invalidateActiveSession(): Process? = synchronized(processLock) {
        activeSessionId = ++nextSessionId
        process.also { process = null }
    }

    private fun clearSessionIfCurrent(sessionId: Long, proc: Process?) {
        synchronized(processLock) {
            if (activeSessionId == sessionId && process === proc) {
                activeSessionId = ++nextSessionId
                process = null
            }
        }
        expectedStopSessionIds.remove(sessionId)
    }

    private fun markExpectedStopForActiveSession() {
        synchronized(processLock) {
            if (activeSessionId != 0L) {
                expectedStopSessionIds.add(activeSessionId)
            }
        }
    }

    private fun isExpectedStop(sessionId: Long): Boolean = expectedStopSessionIds.contains(sessionId)

    private fun formatDurationMs(elapsedMs: Long): String {
        val seconds = elapsedMs.coerceAtLeast(0L) / 1000.0
        return String.format(java.util.Locale.US, "%.1f с", seconds)
    }

    private fun beginRecoverySession(trigger: RecoveryTrigger): RecoverySession {
        val session = RecoverySession(
            id = ++recoverySessionCounter,
            startedAtMs = System.currentTimeMillis(),
        )
        activeRecoverySession = session
        recoveryLog(
            session,
            "header",
            "🔄 Автовосстановление TUN #${session.id} · ${formatRecoveryReason(trigger)}",
        )
        return session
    }

    private fun recoveryLog(
        session: RecoverySession,
        stepId: String,
        message: String,
        isError: Boolean = false,
    ) {
        val key = "recovery_${session.id}_$stepId"
        updateLog(
            key,
            "[TUN #${session.id}] $message",
            4,
            isError,
        )
    }

    private fun recoveryLogOnce(stepId: String, message: String, isError: Boolean = false) {
        val session = activeRecoverySession ?: return
        if (!session.loggedSteps.add(stepId)) return
        recoveryLog(session, stepId, message, isError)
    }

    private fun finishRecoverySession(success: Boolean, detail: String? = null) {
        val session = activeRecoverySession ?: return
        val elapsed = formatDurationMs(System.currentTimeMillis() - session.startedAtMs)
        val summary = if (success) {
            "✅ Выполнено за $elapsed · TUN восстановлен · DTLS активен · потоки активны"
        } else {
            "❌ Не удалось за $elapsed" +
                detail?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        }
        recoveryLog(
            session,
            if (success) "done_ok" else "done_fail",
            summary,
            isError = !success,
        )
        activeRecoverySession = null
    }

    private fun cancelRecoverySession(detail: String) {
        val session = activeRecoverySession ?: return
        val elapsed = formatDurationMs(System.currentTimeMillis() - session.startedAtMs)
        recoveryLog(
            session,
            "done_cancel",
            "⏹ Автовосстановление остановлено · $detail · $elapsed",
        )
        activeRecoverySession = null
    }

    private fun formatRecoveryReason(trigger: RecoveryTrigger): String {
        val reason = trigger.reason.trim()
        val details = trigger.details?.trim().orEmpty()
        return when {
            reason.equals("изменилась активная сеть", ignoreCase = true) && details.isNotEmpty() -> details
            reason.equals("подключились к Wi-Fi", ignoreCase = true) && details.isNotEmpty() -> details
            reason.equals("подключились к Wi-Fi", ignoreCase = true) -> "подключились к Wi-Fi"
            reason.equals("сеть вернулась после обрыва", ignoreCase = true) -> "интернет снова доступен"
            reason.equals("сеть восстановлена", ignoreCase = true) -> "интернет снова доступен"
            details.isNotEmpty() -> "$reason: $details"
            else -> reason
        }
    }

    private fun isExpectedReaderFailure(sessionId: Long, error: Exception): Boolean {
        if (isExpectedStop(sessionId)) return true
        val message = error.message?.lowercase().orEmpty()
        return error is kotlinx.coroutines.CancellationException ||
            message.contains("context canceled") ||
            message.contains("stream closed") ||
            message.contains("socket closed") ||
            message.contains("broken pipe")
    }


    val cooldownSeconds = MutableStateFlow(0)
    private var cooldownJob: Job? = null
    private val _connectionAttemptStartedAt = MutableStateFlow<Long?>(null)
    val connectionAttemptStartedAt = _connectionAttemptStartedAt.asStateFlow()
    private val startGate = Any()

    /** Диагностика входа без раскрытия секрета: plaintext никогда не пишется в лог. */
    private fun logConnectionCredentialFingerprint(params: TunnelParams) {
        val password = params.connectionPassword
        val fingerprint = if (password.isBlank()) {
            "none"
        } else {
            MessageDigest.getInstance("SHA-256")
                .digest(password.toByteArray(Charsets.UTF_8))
                .take(8)
                .joinToString("") { "%02x".format(it) }
        }
        android.util.Log.i(
            "WDTT",
            "[CREDENTIALS] present=${password.isNotBlank()}, length=${password.length}, " +
                "sha256_8=$fingerprint, profileId=${params.activeServerId.ifBlank { "none" }}, " +
                "endpoint=${params.peer}, transport=${params.transportMode.resolveForRuntime()}"
        )
    }

    /** Инкремент → MainActivity / SettingsTab открывают диалог ⚙️ настроек. */
    val openAppSettingsRequest = MutableStateFlow(0L)

    /** Запрос на повторный ввод credentials после потери Android Keystore. */
    val openSecretsRequest = MutableStateFlow(0L)

    fun requestOpenAppSettings() {
        openAppSettingsRequest.value = System.currentTimeMillis()
    }

    fun requestOpenSecrets() {
        openSecretsRequest.value = System.currentTimeMillis()
        openAppSettingsRequest.value = openSecretsRequest.value
    }

    /** Сразу показывает статус на вкладке «Логи», ещё до старта сервиса / VK auth. */
    fun beginConnecting(startedAtMs: Long = SystemClock.elapsedRealtime()) {
        synchronized(startGate) {
            if (enabled.value) return
            _connectionAttemptStartedAt.value = startedAtMs
            enabled.value = true
            isConnecting.value = true
            stats.value = "Подключение…"
        }
    }

    fun cancelConnectingIfNeeded() {
        if (!isConnecting.value || running.value) return
        stop(force = true)
    }


    fun startForced() {
        android.util.Log.d("WDTT", "startForced() called")
        showBlockerWarning.value = false
        val ctx = lastContext?.get()
        val params = currentParams
        android.util.Log.d(
            "WDTT",
            "startForced: ctxPresent=${ctx != null}, paramsPresent=${params != null}, " +
                "profileId=${params?.activeServerId?.ifBlank { "none" } ?: "none"}, " +
                "endpoint=${params?.peer ?: "none"}, transport=${params?.transportMode?.resolveForRuntime() ?: "none"}"
        )
        if (ctx != null && params != null) {
            scope.launch {
                val refreshed = refreshTransportSnapshot(params, ctx)
                start(ctx, refreshed, isSwitching = false, forceStart = true)
            }
        } else {
            android.util.Log.e("WDTT", "startForced failed: ctx or params is null")
        }
    }

    fun clearUnreadErrors() {
        unreadErrorCount.value = 0
    }

    // Добавляем лог с Деплоя
    fun addDeployErrorLog(message: String) {
        val hash = message.hashCode().toString()
        updateLog("deploy_err_$hash", "[ДЕПЛОЙ] $message", 99, true)
    }

    fun addDeploySuccessLog(message: String) {
        val hash = message.hashCode().toString() + System.currentTimeMillis()
        updateLog("deploy_ok_$hash", "[ДЕПЛОЙ] $message", 2, false)
    }

    fun addDeployLog(message: String) {
        val key = "deploy_info_${message.take(48).hashCode()}"
        updateLog(key, "[ДЕПЛОЙ] $message", 50, false)
    }

    fun addVkAuthLog(message: String, isError: Boolean = false, verbose: Boolean = false) {
        if (verbose && !isDetailedLogsEnabled && !isError) return
        if (verbose && !isDetailedLogsEnabled && !isError) return
        val key = "vk_auth_dbg_${message.hashCode()}_${System.nanoTime()}"
        updateLog(key, "[VK Auth] $message", 5, isError)
    }


    fun addNetworkLog(message: String) {
        updateLog("network_event", message, 2, false)
    }

    fun addRawDiagLog(message: String, isError: Boolean = false) {
        updateLog("raw_${message.hashCode()}", "[RAW] $message", 2, isError)
    }

    private fun updateLog(key: String, message: String, priority: Int, isError: Boolean = false) {
        if (isError) {
            val list = logs.value
            if (list.none { it.key == key }) {
                unreadErrorCount.value++
            }
        }
        logs.update { currentList ->
            val current = currentList.toMutableList()
            val index = current.indexOfFirst { it.key == key }

            if (index != -1) {
                // Обновляем текст и счётчик НА МЕСТЕ
                val entry = current[index]
                current[index] = entry.copy(
                    count = entry.count + 1,
                    message = message,
                    priority = priority,
                    isError = isError
                )
            } else {
                // Новая запись
                current.add(LogEntry(key, message, 1, priority, isError))
            }

            // Сортировка: по приоритету (наименьший сверху), затем ошибки
            // Приоритеты: Основной=1, Капча=5, Готов=10, Статы=100, Ошибки=200
            val sorted = current.sortedWith(
                compareBy(
                    { it.priority },
                    { if (it.isError) 1 else 0 },
                    { it.key })
            )

            // Лимит 100 записей
            if (sorted.size > 100) sorted.take(100) else sorted
        }
    }

    private suspend fun refreshTransportSnapshot(params: TunnelParams, context: Context): TunnelParams {
        val transportMode = SettingsStore(context).transportMode.first()
        val serverRawPort = SettingsStore(context).serverRawPort.first()
        return params.copy(
            transportMode = transportMode,
            serverRawPort = serverRawPort
        )
    }

    fun start(context: Context, params: TunnelParams, isSwitching: Boolean = false, forceStart: Boolean = false) {
        android.util.Log.d("WDTT", "TunnelManager.start() called. isSwitching=$isSwitching, forceStart=$forceStart, running=${running.value}, connecting=${isConnecting.value}")
        synchronized(startGate) {
            if (isSwitching && (!enabled.value || networkPaused)) return
            if (running.value && !isSwitching) return
            // Повторный START (сервис/UI) не должен убивать текущий вход в звонок.
            if (!isSwitching && startJob?.isActive == true) {
                android.util.Log.d("WDTT", "start() ignored: connect already in progress")
                return
            }
            if (!isSwitching) {
                recoveryGeneration++
                networkPaused = false
                subscriptionChecked = false
                teamsCallQueueUrl = null
            }
            val generation = recoveryGeneration

            val appContext = context.applicationContext // Защита от Memory Leak
            currentParams = params

            if (!isSwitching) {
                clearLogs()
                config.value = null
                if (!enabled.value || _connectionAttemptStartedAt.value == null) {
                    _connectionAttemptStartedAt.value = SystemClock.elapsedRealtime()
                }
                enabled.value = true
                isConnecting.value = true
                stats.value = "Ожидание данных..."
                updateLog("start_progress", "Подключение…", 0, false)
                ConnectionProgressManager.beginConnection(
                    transportLabel = transportDiagnosticLabel(params.transportMode.resolveForRuntime())
                )

                detailedLogsJob?.cancel()
                detailedLogsJob = scope.launch {
                    SettingsStore(appContext).detailedLogs.collect {
                        isDetailedLogsEnabled = it
                    }
                }
                floodCount = 0
                mismatchCount = 0
                refusedCount = 0
                currentHashErrorCount = 0
                wrapAuthTimeoutCount = 0
                processStartedAtMs = 0L
                lastActiveAtMs = 0L
                lastStatsReceivedAtMs = 0L
                activeHashIndex = 0
                currentParams = params
                lastContext = java.lang.ref.WeakReference(appContext)
                forceRegenerateUA = false
                currentCaptchaMode = params.captchaMode
                currentCaptchaSolveMethod = params.captchaSolveMethod
                activeProfileId = ""
                lastSavedTrafficMb = 0.0
                lastSessionTrafficMb = 0.0
            }

            val rawMode = params.transportMode.resolveForRuntime().isRawTun()
            rawTunSocketName = if (rawMode) TunFdBridge.newSocketName() else null
            wgHelper = if (rawMode) null else WireGuardHelper(appContext)

            startJob = scope.launch {
                fun failStart(clearEnabled: Boolean = !isSwitching) {
                    synchronized(startGate) {
                        if (isActive && canRecover(generation)) finishConnectingFailed(clearEnabled)
                    }
                }

                try {
                    isDetailedLogsEnabled = runCatching {
                        SettingsStore(appContext).detailedLogs.first()
                    }.getOrDefault(false)

                    if (!isSwitching) {
                    try {
                        activeProfileId = SettingsStore(appContext).currentProfileId.first()
                    } catch (_: Exception) {
                        activeProfileId = ""
                    }


                    if (!forceStart && !params.usesVkTeams && !SettingsStore(appContext).isWhitelist.first()) {
                        try {
                            if (!isNetworkBlocked()) {
                                val hideWarning =
                                    SettingsStore(appContext).hideBlockerWarning.first()
                                if (!hideWarning) {
                                    updateLog(
                                        "bs_check_fail",
                                        "❌ Подключение отклонено: БС не включены",
                                        99,
                                        true
                                    )
                                    failStart(clearEnabled = true)
                                    showBlockerWarning.value = true
                                    android.util.Log.d("WDTT", "Network blocked, returning.")
                                    return@launch
                                }
                            }
                        } catch (e: Exception) {
                            android.util.Log.e("WDTT", "Error during block check: ${e.message}")
                        }
                    }
                }
                val targetHash =
                    if (activeHashIndex == 0) params.vkHashes else params.secondaryVkHash

                // Robust hash parsing: split by comma, newline, or whitespace
                val hashList = targetHash
                    .split(Regex("[,\\s\\n]+"))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .take(SettingsStore.MAX_VK_HASHES)

                val teams = params.usesVkTeams
                if (hashList.isEmpty() && !teams) {
                    updateLog("hash_error", "Ошибка: Хеш не указан", 99, true)
                    failStart()
                    return@launch
                }
                if (params.connectionPassword.isBlank()) {
                    updateLog("password_error", "Ошибка: пароль подключения не указан", 99, true)
                    failStart()
                    return@launch
                }

                val hashCount = hashList.size.coerceIn(1, SettingsStore.MAX_VK_HASHES)
                val accountMode = params.vkAuthMode == "account"
                val useWorkerAccounts = accountMode && SettingsStore(appContext).vkWorkerAccounts.first()
                val workerAccounts = if (useWorkerAccounts) {
                    withContext(Dispatchers.Main) { VkAuthWebViewManager.readyWorkerSlots() }
                } else emptyList()
                if (useWorkerAccounts && workerAccounts.isEmpty()) {
                    updateLog("vk_worker_accounts", "[VK Auth] Войдите хотя бы в один аккаунт воркера в настройках VK.", 99, true)
                    failStart()
                    return@launch
                }
                val maxWorkers = when {
                    teams -> SettingsStore.TEAMS_MAX_WORKERS
                    accountMode -> SettingsStore.VK_ACCOUNT_MAX_WORKERS
                    else -> SettingsStore.maxAnonymousWorkers(hashCount)
                }
                val totalWorkers = if (useWorkerAccounts) workerAccounts.size * SettingsStore.VK_ACCOUNT_MAX_WORKERS
                else if (teams) SettingsStore.teamsWorkers(params.workersPerHash)
                else params.workersPerHash.coerceIn(1, maxWorkers)

                if (teams) {
                    updateLog("config_info", "[VK Teams] Потоков=$totalWorkers", 1)
                } else if (useWorkerAccounts) {
                    updateLog("config_info", "[VK Auth] Аккаунтов=${workerAccounts.size}, потоков=$totalWorkers", 1)
                } else {
                    val hashMode = if (activeHashIndex == 0) "Основной" else "Запасной"
                    updateLog("config_info", "[$hashMode] Хешей=$hashCount, Потоков=$totalWorkers", 1)
                }

                // CRITICAL FIX: Use nativeLibraryDir with extractNativeLibs="true"
                val binaryPath = context.applicationInfo.nativeLibraryDir + "/libclient.so"
                val binaryFile = File(binaryPath)

                if (!binaryFile.exists()) {
                    updateLog("binary_error", "Ошибка: Бинарный файл не найден", 99, true)
                    failStart()
                    return@launch
                }

                withContext(Dispatchers.IO) {
                    ensureTransportStopped(params.port)
                    if (!teams) VkCaptchaProfile.writeForGo(appContext)
                }

                val cmd = mutableListOf(
                    binaryPath,
                    "-peer", params.peer,
                    "-n", totalWorkers.toString(),
                    "-listen", "127.0.0.1:${params.port}"
                )
                if (useWorkerAccounts) cmd.add("-vk-worker-accounts")

                val androidId = android.provider.Settings.Secure.getString(
                    context.contentResolver,
                    android.provider.Settings.Secure.ANDROID_ID
                ) ?: "unknown"
                if (!subscriptionChecked) {
                    val subscription = ControlApi.checkSubscription(
                        PeerAddress.httpEndpoint(params.host, params.dtlsPort), params.connectionPassword, androidId,
                    )
                    synchronized(startGate) {
                        if (!isActive || !canRecover(generation)) return@launch
                        val error = subscription.error
                        if (error != null) {
                            updateLog("subscription_error", error, 99, true)
                            ConnectionProgressManager.failCurrent(error)
                            failStart(clearEnabled = true)
                            return@launch
                        }
                        teamsCallQueueUrl = subscription.teamsCallQueueUrl
                        subscriptionChecked = true
                    }
                }

                cmd.add("-device-id")
                cmd.add(androidId)

                cmd.add("-password")
                cmd.add(params.connectionPassword)
                logConnectionCredentialFingerprint(params)

                cmd.addAll(listOf("-go-dns", params.goDnsArg, "-vk-auth", params.vkAuthMode))
                if (teams) {
                    cmd.addAll(listOf("-teams-cache", SettingsStore.teamsCacheFile(appContext).absolutePath))
                    teamsCallQueueUrl?.let { cmd.addAll(listOf("-teams-queue-url", it)) }
                } else {
                    cmd.addAll(listOf("-vk", hashList.joinToString(","), "-captcha-mode", params.captchaMode))
                    if (!accountMode) cmd.addAll(listOf("-vk-anon-path", params.vkAnonPath))
                }
                val goDnsDisplay = SettingsStore.goDnsDisplayFromArg(params.goDnsArg)
                updateLog("go_dns", SettingsStore.formatGoDnsLogLine(goDnsDisplay), 1, false)

                cmd.add("-obfs")
                cmd.add(SettingsStore.normalizeObfsMode(params.obfsMode))
                updateLog(
                    "obfs_mode",
                    "[СЕТЬ] Маскировка: ${SettingsStore.obfsModeDisplay(params.obfsMode)}",
                    1,
                    false
                )

                val transportMode = params.transportMode.resolveForRuntime()
                cmd.add("-transport")
                cmd.add(transportMode.toPersistedValue())
                if (rawMode) {
                    cmd.add("-mode")
                    cmd.add("rawtun")
                    cmd.add("-tun-fd-sock")
                    cmd.add(TunFdBridge.goSockPath(requireNotNull(rawTunSocketName)))
                }

                run {
                    updateLog("go_dns_precheck_start", "[СЕТЬ] Проверка DNS перед запуском…", 1, false)
                    val dnsProbe = GoDnsProbe.check(params.goDnsArg, host = if (teams) "u.myteam.vmailru.net" else "login.vk.ru")
                    if (!dnsProbe.reachable) {
                        updateLog("go_dns_precheck_fail", "[СЕТЬ] DNS недоступен: ${dnsProbe.statusText}", 50, true)
                        updateLog("go_dns_tip", "[СЕТЬ] Смените DNS в ⚙️ → Сеть (Яндекс / Cloudflare / Google / DoH / Свой)", 50, true)
                    } else {
                        updateLog("go_dns_precheck_ok", "[СЕТЬ] DNS доступен: ${dnsProbe.statusText}", 1, false)
                    }
                }
                ConnectionProgressManager.completeStageAndRun(
                    ConnectionStage.DNS,
                    if (accountMode) ConnectionStage.VK else ConnectionStage.WRAP,
                )

                if (accountMode && !useWorkerAccounts) {
                    try {
                        stats.value = "VK: вход в звонок…"
                        updateLog("vk_auth_start", "[VK Auth] Вход в звонок…", 5, false)
                        val credsByHash = VkAuthWebViewManager.authenticateAll(appContext, hashList)
                        val credsFile = VkAuthWebViewManager.writeCredsFile(appContext, credsByHash)
                        cmd.add("-vk-creds-file")
                        cmd.add(credsFile.absolutePath)
                        stats.value = "Запуск туннеля…"
                        updateLog("vk_auth_ok", "[VK Auth] TURN OK (${credsByHash.size})", 5, false)
                        ConnectionProgressManager.completeStageAndRun(
                            ConnectionStage.VK,
                            ConnectionStage.WRAP
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        updateLog("start_cancelled", "Подключение отменено", 50, false)
                        failStart()
                        throw e
                    } catch (e: Exception) {
                        val msg = e.message ?: e::class.java.simpleName
                        updateLog("vk_auth_fail", "Ошибка авторизации VK: $msg", 99, true)
                        if (tryServerHashCacheFallback("vk_auth_fail", msg)) {
                            return@launch
                        }
                        ConnectionProgressManager.fail(ConnectionStage.VK, msg)
                        failStart()
                        return@launch
                    }
                }
                if (!isActive) {
                    return@launch
                }

                val pb = ProcessBuilder(cmd)
                pb.directory(context.filesDir) // Устанавливаем рабочую директорию
                pb.redirectErrorStream(true)

                // Set LD_LIBRARY_PATH
                val env = pb.environment()
                env["LD_LIBRARY_PATH"] = context.applicationInfo.nativeLibraryDir

                synchronized(startGate) {
                    if (!isActive || generation != recoveryGeneration || networkPaused || !enabled.value) {
                        return@launch
                    }
                    val proc = pb.start()
                    val sessionId = bindProcess(proc)
                    processStartedAtMs = System.currentTimeMillis()
                    wrapAuthTimeoutCount = 0
                    lastActiveAtMs = 0L
                    lastStatsReceivedAtMs = System.currentTimeMillis()
                    isConnecting.value = true
                    markRunning(false)
                    stats.value = "Ожидание данных..."
                    if (!isSwitching) {
                        updateLog("start_progress", "Туннель запускается…", 0, false)
                    }
                    val pendingWorkerAuth = AtomicInteger()
                    val teamsWaitUntil = AtomicLong()
                    startLogReader(proc, sessionId, generation, workerAccounts, pendingWorkerAuth, teamsWaitUntil)
                    startWatchdog(sessionId, pendingWorkerAuth, teamsWaitUntil)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                    if (generation != recoveryGeneration) return@launch
                    updateLog(
                        "critical_start_error",
                        "Критическая ошибка запуска: ${e.message}",
                        99,
                        true
                    )
                    e.printStackTrace()
                    failStart()
                }
            }
        }
    }

    private fun finishConnectingFailed(clearEnabled: Boolean = true) {
        isConnecting.value = false
        if (clearEnabled) {
            _connectionAttemptStartedAt.value = null
            enabled.value = false
        }
        markRunning(false)
        activeWorkers.value = 0
        if (ConnectionProgressManager.state.value.lifecycle == ConnectionLifecycle.CONNECTING) {
            ConnectionProgressManager.failCurrent("Подключение не удалось")
        }
        if (stats.value == "Подключение…" ||
            stats.value.startsWith("VK:") ||
            stats.value == "Запуск туннеля…"
        ) {
            stats.value = "Ожидание данных..."
        }
    }

    @SuppressLint("StaticFieldLeak")
    private fun startLogReader(
        proc: Process,
        sessionId: Long,
        generation: Long,
        workerAccounts: List<Int>,
        pendingWorkerAuth: AtomicInteger,
        teamsWaitUntil: AtomicLong,
    ) {
        readerJob = scope.launch {
            fun isCurrent() = canRecover(generation) && isActiveSession(sessionId, proc)

            val reader = proc.inputStream.bufferedReader()
            var collectingConfig = false
            val configBuilder = StringBuilder()
            val captchaGate = Any()
            var captchaInFlight = false

            try {
                var lastResetTime = System.currentTimeMillis()

                reader.forEachLine { line ->
                    if (!isCurrent()) return@forEachLine
                    // Периодический сброс счетчиков ошибок (раз в 60 сек)
                    val now = System.currentTimeMillis()
                    if (now - lastResetTime > 60000) {
                        refusedCount = 0
                        floodCount = 0
                        mismatchCount = 0
                        currentHashErrorCount = 0
                        lastResetTime = now
                    }

                    // Чистим лог от даты из Go (например, "2023/10/24 12:34:56.123456 [ВОРКЕР...")
                    val msgPrefixReplaced = line.replace(Regex("^\\d{4}/\\d{2}/\\d{2}\\s\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?\\s"), "")
                    val lineTrim = msgPrefixReplaced.trim()

                    if (lineTrim.startsWith("TEAMS_WAIT_MILLIS|")) {
                        val waitMs = lineTrim.substringAfter('|').toLongOrNull() ?: return@forEachLine
                        val nowMs = SystemClock.elapsedRealtime()
                        teamsWaitUntil.set(nowMs + waitMs.coerceIn(0L, Long.MAX_VALUE - nowMs))
                        if (waitMs > 0) {
                            val message = "Ожидание разрешения на звонок VK Teams…"
                            if (ConnectionProgressManager.state.value.lifecycle == ConnectionLifecycle.CONNECTING) {
                                ConnectionProgressManager.runStage(ConnectionStage.VK, statusText = message)
                            }
                            if (logs.value.none { it.key == "teams_call_wait" }) {
                                updateLog("teams_call_wait", message, 0)
                            }
                        } else {
                            logs.update { current -> current.filterNot { it.key == "teams_call_wait" } }
                        }
                        return@forEachLine
                    }

                    val isError = lineTrim.contains("Ошибка", true) || lineTrim.contains("error", true) || lineTrim.contains("FAIL", true) || lineTrim.contains("timeout", true) || lineTrim.contains("refused", true) || lineTrim.contains("FATAL_AUTH", true)

                    if (lineTrim == "VK_GUEST_LINKS_UNAVAILABLE") {
                        if (isCurrent()) {
                            val provider = "VK"
                            val reason = "$provider не выдал параметры TURN для гостевого входа ни по одной ссылке"
                            if (!tryServerHashCacheFallback("vk_guest_links", reason)) {
                                handleCriticalError("$reason. Проверьте ссылку в приватном окне браузера.")
                            }
                        }
                        return@forEachLine
                    }

                    // 0. FATAL AUTH — мгновенная остановка
                    if (lineTrim.contains("FATAL_AUTH")) {
                        val isWrapHandshakeTimeout = lineTrim.contains("DTLS timeout", true) ||
                            lineTrim.contains("WRAP_AUTH_TIMEOUT", true)
                        if (isWrapHandshakeTimeout) {
                            if (activeWorkers.value > 0) {
                                wrapAuthTimeoutCount = 0
                                updateLog(
                                    "wrap_timeout_recovered",
                                    "[WRAP] Один поток не прошёл handshake, активных=${activeWorkers.value}; повторяем",
                                    50,
                                    true
                                )
                            } else {
                                wrapAuthTimeoutCount++
                                updateLog(
                                    "wrap_timeout_wait",
                                    "[WRAP] Handshake не подтвердился, проверяем пароль/сеть ($wrapAuthTimeoutCount)",
                                    50,
                                    true
                                )
                            }
                            return@forEachLine
                        }

                        val reason = when {
                            lineTrim.contains("неверный пароль") -> "Неверный пароль подключения"
                            lineTrim.contains("истёк") -> "Срок действия пароля истёк"
                            lineTrim.contains("другому устройству") -> "Пароль привязан к другому устройству"
                            else -> "Ошибка авторизации"
                        }
                        if (
                            !lineTrim.contains("неверный пароль", true) &&
                            !lineTrim.contains("истёк", true) &&
                            !lineTrim.contains("другому устройству", true) &&
                            tryServerHashCacheFallback("fatal_auth", reason)
                        ) {
                            return@forEachLine
                        }
                        handleCriticalError("\uD83D\uDD12 $reason. Воркеры остановлены.")
                        return@forEachLine
                    }

                    // 0a. WRAP auth timeout — не фатально для отдельного воркера.
                    // Критичным считаем только ситуацию, когда за стартовое окно не поднялся ни один поток.
                    if (lineTrim.contains("WRAP_AUTH_TIMEOUT", true)) {
                        if (activeWorkers.value > 0) {
                            wrapAuthTimeoutCount = 0
                            updateLog(
                                "wrap_timeout_recovered",
                                "[WRAP] Один поток не прошёл handshake, активных=${activeWorkers.value}; повторяем",
                                50,
                                true
                            )
                        } else {
                            wrapAuthTimeoutCount++
                            updateLog(
                                "wrap_timeout_wait",
                                "[WRAP] Handshake не подтвердился, проверяем пароль/сеть ($wrapAuthTimeoutCount)",
                                50,
                                true
                            )
                        }
                        return@forEachLine
                    }

                    // 0b. CAPTCHA_SOLVE — запрос от Go для WBV-режима.
                    if (lineTrim.startsWith("CAPTCHA_SOLVE|")) {
                        if (!isCurrent()) return@forEachLine
                        val parts = lineTrim.substringAfter('|').split('|', limit = 3)
                        val accepted = synchronized(captchaGate) {
                            when {
                                captchaInFlight -> false
                                parts.size < 2 || parts.any { it.isBlank() } -> {
                                    writeCaptchaResult(proc, sessionId, "error:invalid CAPTCHA_SOLVE format")
                                    false
                                }
                                else -> {
                                    captchaInFlight = true
                                    true
                                }
                            }
                        }
                        if (accepted) {
                            val mode = if (parts.size == 3) parts.first() else "selected"
                            launch {
                                var reply: CaptchaReply? = null
                                try {
                                    if (isCurrent()) {
                                        reply = handleCaptchaSolve(proc, mode, parts[parts.lastIndex - 1], parts.last())
                                    }
                                } finally {
                                    synchronized(captchaGate) {
                                        try {
                                            reply?.let { writeCaptchaResult(proc, sessionId, it.value) }
                                        } finally {
                                            captchaInFlight = false
                                        }
                                    }
                                }
                                if (reply?.stopTunnel == true && isCurrent()) {
                                    stop(force = true)
                                }
                            }
                        }
                        return@forEachLine
                    }

                    if (lineTrim == "VK_WORKER_AUTH_UNAVAILABLE" && isCurrent()) {
                        val reason = "Аккаунты VK не получили параметры TURN. Проверьте вход в звонок и приглашение."
                        ConnectionProgressManager.fail(ConnectionStage.VK, reason)
                        handleCriticalError(reason)
                        return@forEachLine
                    }
                    if (lineTrim.startsWith("VK_WORKER_AUTH_REQUIRED|")) {
                        val request = lineTrim.substringAfter('|').split('|', limit = 3)
                        if (request.size == 3 && request[0].toULongOrNull() != null) {
                            val slot = request[1].toIntOrNull()?.let { workerAccounts.getOrNull(it - 1) }
                            launch {
                                pendingWorkerAuth.incrementAndGet()
                                try {
                                    handleVkWorkerAuth(proc, sessionId, request[0], slot, request[2])
                                } finally {
                                    pendingWorkerAuth.decrementAndGet()
                                }
                            }
                        }
                        return@forEachLine
                    }

                    // 0c. VK_AUTH_REQUIRED — обновление TURN через аккаунт VK
                    if (lineTrim.startsWith("VK_AUTH_REQUIRED|")) {
                        val hash = lineTrim.substringAfter("VK_AUTH_REQUIRED|").trim()
                        if (hash.isNotEmpty()) {
                            scope.launch {
                                handleVkAuthRequired(hash)
                            }
                        }
                        return@forEachLine
                    }

                    // 1. ПРЕДОХРАНИТЕЛЬ (Circuit Breaker)
                    if (isError) {
                        when {
                            lineTrim.contains("Flood control", true) -> {
                                floodCount++
                                if (floodCount >= 5) {
                                    handleCriticalError("Flood Control (ВК ограничил ваш IP). Попробуйте позже.")
                                    return@forEachLine
                                }
                            }
                            lineTrim.contains("ip mismatch", true) -> {
                                mismatchCount++
                                if (mismatchCount >= 5) {
                                    handleCriticalError("IP Mismatch (IP утерян). Попробуйте переподключиться.")
                                    return@forEachLine
                                }
                            }
                            lineTrim.contains("connection refused", true) || lineTrim.contains("timeout", true) -> {
                                // Огромный лимит, потому что каждый воркер кидает эту ошибку при смене сети
                                refusedCount++
                                if (refusedCount >= 400) {
                                    handleCriticalError("Критическое отсутствие сети (400+ таймаутов). Отключение.")
                                    return@forEachLine
                                }
                            }
                            activeWorkers.value == 0 &&
                                (lineTrim.contains("9000") || lineTrim.contains("Call not found", true)) -> {
                                currentHashErrorCount++
                                // Нужно больше попыток, так как 1 воркер может спамить
                                if (currentHashErrorCount >= 10) {
                                    handleHashError()
                                    return@forEachLine
                                }
                            }
                        }
                    }

                    // 1. Статистика (Обновляемая строка)
                    if (lineTrim.contains("[СТАТИСТИКА]")) {
                        val msg = lineTrim.substringAfter("[СТАТИСТИКА]").trim()
                        stats.value = msg
                        lastStatsReceivedAtMs = now

                        val match = Regex("Активных:\\s*(\\d+)").find(msg)
                        if (match != null) {
                            val active = match.groupValues[1].toIntOrNull() ?: 0
                            activeWorkers.value = active
                            if (active > 0) {
                                lastActiveAtMs = now
                                wrapAuthTimeoutCount = 0
                            }
                        }

                        // Парсинг и инкрементальное сохранение трафика для активного профиля
                        val matchTraffic = Regex("Трафик:\\s*([\\d.,]+)").find(msg)
                        val currentTraffic = matchTraffic?.groupValues?.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull()
                        if (currentTraffic != null) {
                            lastSessionTrafficMb = currentTraffic
                            val profId = activeProfileId
                            if (profId.isNotEmpty()) {
                                val diff = currentTraffic - lastSavedTrafficMb
                                if (diff >= 1.0) { // Каждые 1 МБ трафика
                                    val toSave = diff
                                    scope.launch {
                                        try {
                                            val ctx = lastContext?.get() ?: return@launch
                                            ProfilesStore(ctx).incrementProfileTraffic(profId, toSave)
                                        } catch (_: Exception) {}
                                    }
                                    lastSavedTrafficMb = currentTraffic
                                }
                            }
                        }

                        updateLog("stats", "[СТАТИСТИКА] $msg", 3, false)
                        return@forEachLine
                    }

                    // 2. Этапы подключения и Ошибки
                    when {

                        // ═══ Авто-оркестратор капчи ═══
                        lineTrim.contains("[КАПЧА] AUTO:") -> {
                            var text = lineTrim.substringAfter("[КАПЧА] AUTO:").trim()
                            text = text.replace(Regex("\\s*\\([^)]+\\)\\s*"), " ").trim()

                            val isErr = text.contains("ошибка", true) ||
                                text.contains("timeout", true) ||
                                text.contains("не решил", true)
                            val stableKey = when {
                                text.contains("старт") -> "captcha_auto_1"
                                text.contains("Go v2") && text.contains("2 попыт") -> "captcha_auto_2"
                                text.contains("WBV Auto попытка") -> "captcha_auto_3"
                                text.contains("финальная") -> "captcha_auto_4"
                                text.contains("ручной WebView") -> "captcha_auto_5"
                                text.contains("решил") || text.contains("решила") -> "captcha_auto_done"
                                else -> "captcha_auto_${text.take(18).hashCode()}"
                            }
                            updateLog(stableKey, "[КАПЧА AUTO] $text", 5, isErr)
                        }

                        // ═══ RJS капча логи: [КАПЧА RJS] со стабильными ключами-шагами ═══
                        lineTrim.contains("[КАПЧА] RJS:") -> {
                            // Удаляем тайминги и лишние скобки: (123мс), (diff=2), (общее время...)
                            var text = lineTrim.substringAfter("[КАПЧА] RJS:").trim()
                            text = text.replace(Regex("\\s*\\([^)]+\\)\\s*"), " ").trim()
                            
                            val stableKey = when {
                                text.contains("Загрузка") || text.contains("fetch") -> "captcha_rjs_1"
                                text.contains("PoW") -> "captcha_rjs_2"
                                text.contains("осматривает") || text.contains("человек") -> "captcha_rjs_3"
                                text.contains("captchaNotRobot") || text.contains("Отправка") -> "captcha_rjs_4"
                                text.contains("endSession") -> "captcha_rjs_5"
                                text.contains("решена") -> "captcha_rjs_6"
                                else -> "captcha_rjs_${text.take(15).hashCode()}"
                            }
                            updateLog(stableKey, "[КАПЧА RJS] $text", 5, false)
                        }

                        // ═══ WV капча логи от Go: [КАПЧА WBV] со стабильными ключами ═══
                        lineTrim.contains("[КАПЧА] WBV:") -> {
                            var text = lineTrim.substringAfter("[КАПЧА] WBV:").trim()
                            text = text.replace(Regex("\\s*\\([^)]+\\)\\s*"), " ").trim()
                            
                            val isErr = text.contains("Ошибка")
                            val stableKey = when {
                                text.contains("Запрос") -> "captcha_wv_step_2" // Step 2 (после создания WV)
                                text.contains("Токен") -> "captcha_wv_step_5"  // Step 5 (перед уничтожением)
                                isErr -> "captcha_wv_err"
                                else -> "captcha_wv_go_other"
                            }
                            updateLog(stableKey, "[КАПЧА WBV] $text", 5, isErr)
                        }

                        lineTrim.contains("Старт") || lineTrim.contains("Ожидайте") ->
                            updateLog("creds_start", "[ВК] Получение учетных данных...", 2, false)
                        lineTrim.contains("Креды получены") ->
                            updateLog("creds_lifetime", lineTrim, 2, false)
                        lineTrim.contains("Креды OK") || lineTrim.contains("Первые креды") ->
                            updateLog("creds_ok", "[ВК] Учетные данные проверены ✓", 2, false)
                        lineTrim.contains("Решаю VK Smart Captcha") ->
                            updateLog("captcha_start", "[КАПЧА] Решение капчи...", 5, false)
                        lineTrim.contains("Smart Captcha решена") ->
                            updateLog("captcha_done", "[КАПЧА] Капча решена ✓", 5, false)
                        lineTrim.contains("капча не решена") || lineTrim.contains("ошибка решения капчи") ->
                            updateLog("captcha_failed", "[КАПЧА] Ошибка решения капчи", 5, true)
                        lineTrim.contains("DNS для VK:") || lineTrim.contains("Go DNS:") -> {
                            val text = if (lineTrim.contains("[КЛИЕНТ]")) {
                                lineTrim
                            } else if (lineTrim.contains("DNS для VK:")) {
                                "[КЛИЕНТ] $lineTrim"
                            } else {
                                "[КЛИЕНТ] DNS для VK: ${lineTrim.substringAfter("Go DNS:").trim()}"
                            }
                            updateLog("go_dns", text, 1, false)
                        }
                        lineTrim.contains("[WRAP]") -> {
                            val text = lineTrim.substringAfter("[WRAP]").trim()
                            if (ConnectionProgressManager.state.value.lifecycle == ConnectionLifecycle.CONNECTING) {
                                val currentStage = ConnectionProgressManager.state.value.currentStage
                                if (currentStage == ConnectionStage.DNS || (currentStage == ConnectionStage.VK && workerAccounts.isEmpty())) {
                                    ConnectionProgressManager.runStage(ConnectionStage.WRAP)
                                }
                            }
                            updateLog("wrap_status", "[WRAP] $text", 1, false)
                        }
                        lineTrim.contains("[VK Teams]") -> {
                            val text = lineTrim.substringAfter("[VK Teams]").trim()
                            updateLog("vk_teams", "[VK Teams] $text", 1, text.startsWith("Не вышло"))
                        }
                        lineTrim.contains("[TURN]") -> {
                            val text = lineTrim.substringAfter("[TURN]").trim()
                            val turnError = text.contains("Ошибка", true) ||
                                text.contains("не удалось", true) ||
                                text.contains("неполный ответ", true)
                            if (ConnectionProgressManager.state.value.lifecycle == ConnectionLifecycle.CONNECTING) {
                                if (turnError) {
                                    ConnectionProgressManager.fail(ConnectionStage.TURN, text)
                                } else {
                                    ConnectionProgressManager.completeStageAndRun(
                                        ConnectionStage.WRAP,
                                        ConnectionStage.TURN
                                    )
                                }
                            }
                            updateLog("turn_${text.take(32).hashCode()}", "[TURN] $text", 2, turnError)
                        }
                        lineTrim.contains("Relay:") -> {
                            if (ConnectionProgressManager.state.value.lifecycle == ConnectionLifecycle.CONNECTING) {
                                ConnectionProgressManager.completeStageAndRun(
                                    ConnectionStage.TURN,
                                    ConnectionStage.DTLS
                                )
                            }
                            if (activeRecoverySession == null) {
                                val transport = currentTransportDiagnosticLabel()
                                updateLog(
                                    "transport_handshake_start",
                                    "[$transport] ${transportHandshakeText(transport)}",
                                    1,
                                    false
                                )
                            }
                        }
                        lineTrim.contains("[ПРЯМОЙ]") -> {
                            // Direct и RAW подтверждают AEAD-путь без DTLS.
                            if (ConnectionProgressManager.state.value.lifecycle == ConnectionLifecycle.CONNECTING) {
                                ConnectionProgressManager.completeStageAndRun(
                                    ConnectionStage.DTLS,
                                    ConnectionStage.STREAMS
                                )
                            }
                        }
                        lineTrim.contains("DTLS ОК") -> {
                            if (ConnectionProgressManager.state.value.lifecycle == ConnectionLifecycle.CONNECTING) {
                                ConnectionProgressManager.completeStageAndRun(
                                    ConnectionStage.DTLS,
                                    ConnectionStage.STREAMS
                                )
                            }
                            if (activeRecoverySession == null) {
                                updateLog("dtls_ok", "[DTLS] Соединение установлено ✓", 1, false)
                            }
                            recoveryLogOnce("dtls_ok", "🤝 DTLS восстановлен")
                        }
                        lineTrim.contains("Активна ✓") -> {
                            if (ConnectionProgressManager.state.value.lifecycle == ConnectionLifecycle.CONNECTING) {
                                ConnectionProgressManager.completeStage(
                                    ConnectionStage.STREAMS,
                                    "Подготовка TUN…"
                                )
                            }
                            if (activeRecoverySession == null) {
                                updateLog("ready", "[READY] Туннель готов к работе ✓", 2, false)
                            }
                            recoveryLogOnce("streams_ok", "📡 Потоки восстановлены")
                        }
                        
                        // Ошибки (в конец)
                        isError -> {
                            // Формируем уникальный ключ ошибки на основе её типа (группируем по типу ошибки)
                            val errorKey = when {
                                lineTrim.contains("lookup login.vk.ru", true) -> "err_vk_dns"
                                lineTrim.contains("connection refused") -> "err_conn_refused"
                                lineTrim.contains("timeout") -> "err_timeout"
                                lineTrim.contains("кредов") -> "err_creds"
                                lineTrim.contains("DTLS") -> "err_dtls"
                                else -> "general_error_" + lineTrim.take(15).hashCode()
                            }
                            val errorMessage = if (errorKey == "err_vk_dns") {
                                "[СЕТЬ] DNS до VK недоступен: login.vk.ru — смените DNS в ⚙️ → Сеть"
                            } else {
                                displayTransportError(lineTrim)
                            }
                            updateLog(errorKey, errorMessage, 99, true)
                            if (errorKey == "err_vk_dns") {
                                updateLog(
                                    "go_dns_tip",
                                    "[СЕТЬ] Откройте ⚙️ → Сеть и выберите другой DNS (Яндекс / Cloudflare / Google / Свой)",
                                    99,
                                    true
                                )
                            }
                        }
                    }

                    // 3. Обработка конфига (Скрываем от пользователя)
                    if (line.contains("╔") && (line.contains("WireGuard") || line.contains("RAW"))) {
                        collectingConfig = true
                        configBuilder.clear()
                        return@forEachLine
                    } else if (collectingConfig) {
                        if (line.contains("╚")) {
                            collectingConfig = false
                            val configStr = configBuilder.toString().trim()
                            config.value = configStr
                            val isRawConfig = currentParams?.transportMode?.resolveForRuntime()?.isRawTun() == true &&
                                configStr.lines().any { it.contains("IP =", ignoreCase = false) }
                            
                            launch(Dispatchers.Main) {
                                if (!isCurrent()) return@launch
                                try {
                                    ConnectionProgressManager.runStage(
                                        ConnectionStage.VPN,
                                        statusText = "Запуск TUN…"
                                    )
                                    if (isRawConfig) {
                                        val rawIp = configStr.lineSequence().firstOrNull { it.contains("IP =", ignoreCase = false) }
                                            ?.substringAfter("=")
                                            ?.trim()
                                            .orEmpty()
                                        val rawDns = configStr.lineSequence().firstOrNull { it.contains("DNS =", ignoreCase = false) }
                                            ?.substringAfter("=")
                                            ?.trim()
                                            .orEmpty()
                                        val rawMtu = configStr.lineSequence().firstOrNull { it.contains("MTU =", ignoreCase = false) }
                                            ?.substringAfter("=")
                                            ?.trim()
                                            ?.toIntOrNull()
                                            ?: 1300
                                        val rawContext = lastContext?.get()?.applicationContext ?: return@launch
                                        val sockName = rawTunSocketName ?: TunFdBridge.newSocketName()
                                        rawTunSocketName = sockName
                                        RawTunEngine.start(rawContext, rawIp, rawDns, rawMtu, sockName)
                                    } else {
                                        wgHelper?.startTunnel(configStr)
                                    }
                                    if (!isCurrent()) return@launch
                                    isConnecting.value = false
                                    markRunning(true)
                                    _connectionAttemptStartedAt.value = null
                                    ConnectionProgressManager.completeStage(ConnectionStage.VPN)
                                    ConnectionProgressManager.markConnected()
                                    if (currentParams?.usingServerHashFallback == true) {
                                        updateLog(
                                            "vkhash_server_fallback_ok",
                                            "[VKHASH] Fallback успешен: подключение выполнено через SERVER cache",
                                            2,
                                            false
                                        )
                                        android.util.Log.i("VKHASH", "SERVER cache fallback successful")
                                    }
                                    finishRecoverySession(
                                        success = true,
                                    )
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    if (!isCurrent()) return@launch
                                    ConnectionProgressManager.fail(
                                        ConnectionStage.VPN,
                                        e.readableMessage()
                                    )
                                    isConnecting.value = false
                                    updateLog("tun_start_error", "Ошибка запуска TUN: ${e.readableMessage()}", 99, true)
                                    finishRecoverySession(
                                        success = false,
                                        detail = "не удалось заново поднять TUN: ${e.readableMessage()}",
                                    )
                                }
                            }
                        } else if (line.contains("║")) {
                            val content = line.replace("║", "").trim()
                            if (content.isNotEmpty()) {
                                configBuilder.appendLine(content)
                            }
                        }
                        return@forEachLine
                    } else if (lineTrim.isNotEmpty() && !lineTrim.contains("ВОРКЕР") && !lineTrim.contains("ПИНГ") && !lineTrim.contains("Байт/сек")) {
                        // Если строка вообще ни подо что не подошла (например, panic или linker error)
                        if (isDetailedLogsEnabled || isError) {
                            updateLog("go_unhandled_${lineTrim.hashCode()}", "[Go] $lineTrim", 90, isError)
                        }
                    }
                }
            } catch (e: Exception) {
                if (isCurrent() && !isExpectedReaderFailure(sessionId, e)) {
                    updateLog("sys_error", "Процесс остановлен: ${e.message}", -1, true)
                }
            } finally {
                coroutineContext.cancelChildren()
                // Если процесс умер сам, ловим код выхода
                try {
                    val exitCode = proc.exitValue()
                    if (exitCode != 0 && isCurrent() && !isExpectedStop(sessionId)) {
                        updateLog("sys_exit", "Процесс крашнулся с кодом $exitCode", 99, true)
                    }
                } catch (_: IllegalThreadStateException) {
                    if (proc.isAlive) {
                        proc.destroy()
                    }
                }
                if (isCurrent() &&
                    ConnectionProgressManager.state.value.lifecycle == ConnectionLifecycle.CONNECTING
                ) {
                    ConnectionProgressManager.failCurrent("Подключение прервано")
                }
                if (isCurrent()) {
                    markRunning(false)
                    activeWorkers.value = 0
                }
                if (isExpectedStop(sessionId) || !enabled.value) {
                    clearSessionIfCurrent(sessionId, proc)
                }
            }
        }
    }

    private suspend fun isNetworkBlocked(): Boolean = withContext(Dispatchers.IO) {
        val hosts = listOf(
            "google.com" to 443,
            "amazon.com" to 443,
            "apple.com" to 443,
            "microsoft.com" to 443
        )
        
        val deferreds = hosts.map { (host, port) ->
            async {
                try {
                    java.net.Socket().use { socket ->
                        socket.connect(java.net.InetSocketAddress(host, port), 4000) // 4 сек таймаут
                        true
                    }
                } catch (e: Exception) {
                    false
                }
            }
        }
        
        val results = deferreds.awaitAll()
        val reachableCount = results.count { it }
        
        reachableCount == 0
    }

    private fun handleCriticalError(message: String) {
        updateLog("circuit_breaker", "[СТОП] $message", -1, true)
        stop(force = true)
    }

    private fun tryServerHashCacheFallback(reason: String, detail: String? = null): Boolean {
        val params = currentParams ?: return false
        val context = lastContext?.get() ?: return false
        if (!SettingsStore.isServerCallSource(params.vkHashSource)) return false

        if (params.usingServerHashFallback) {
            updateLog(
                "vkhash_server_fallback_failed",
                "[VKHASH] fallback отсутствует/не сработал: ${detail ?: reason}",
                99,
                true
            )
            android.util.Log.e("VKHASH", "SERVER cache fallback failed: reason=$reason, detail=$detail")
            return false
        }

        if (!params.serverHashesFetchedFreshFromApi) {
            return false
        }

        val fallbackHashes = SettingsStore.normalizeVkHashes(params.serverHashFallbackCache)
        if (fallbackHashes.isBlank()) {
            updateLog(
                "vkhash_server_fallback_missing",
                "[VKHASH] fallback отсутствует/не сработал",
                99,
                true
            )
            android.util.Log.e("VKHASH", "SERVER hash failed and fallback cache is unavailable: reason=$reason, detail=$detail")
            return false
        }

        val fallbackParams = params.copy(
            vkHashes = fallbackHashes,
            serverHashFallbackCache = "",
            serverHashesFetchedFreshFromApi = false,
            usedServerCacheOnResolve = false,
            usingServerHashFallback = true,
        )
        currentParams = fallbackParams
        activeHashIndex = 0
        updateLog(
            "vkhash_server_fallback_start",
            "Серверные приглашения не сработали. Пробуем предыдущий список.",
            50,
            true
        )
        stats.value = "Повторное подключение через сохранённый список…"
        isConnecting.value = true
        android.util.Log.w(
            "VKHASH",
            "SERVER hash failed, starting fallback: reason=$reason, detail=$detail"
        )
        stopOnlyProcess()
        start(context, fallbackParams, isSwitching = true)
        return true
    }

    private fun handleHashError() {
        val params = currentParams ?: return
        val context = lastContext?.get() ?: return

        currentHashErrorCount = 0
        forceRegenerateUA = true // Перегенерируем UA при следующих ошибках

        if (!params.usesVkTeams && params.secondaryVkHash.isNotEmpty() && activeHashIndex == 0) {
            updateLog("hash_switch", "Основной хеш мертв. Переключение на запасной...", 50, true)
            activeHashIndex = 1
            stopOnlyProcess()
            start(context, params, isSwitching = true)
        } else {
            if (tryServerHashCacheFallback("hash_error", "Текущий набор SERVER hash не прошел проверку")) {
                return
            }
            val msg = if (activeHashIndex == 1) "Запасной хеш тоже мертв. Отключение." else "Хеш умер, запасного нет. Отключение."
            handleCriticalError(msg)
        }
    }

    // ==================== WATCHDOG ====================
    // Проверяет, жив ли Go-процесс. Если умер — перезапускает.
    // Если процесс жив, но 0 воркеров уже 30 сек — тоже перезапуск (зомби).
    private fun startWatchdog(sessionId: Long, pendingWorkerAuth: AtomicInteger, teamsWaitUntil: AtomicLong) {
        val noWorkersTimeout = 90_000L
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            val startupAtMs = SystemClock.elapsedRealtime()
            var startupDeadline = startupAtMs + 120_000L
            var zeroWorkersSince = 0L
            delay(10_000) // Даём 10 сек на старт
            while (isActive && enabled.value && isActiveSession(sessionId)) {
                val proc = currentProcess()
                if (proc == null || !proc.isAlive) {
                    // Go-процесс мёртв! применяем экспоненциальный бэкофф перед перезапуском
                    val backoffMs = min(maxRestartBackoffSec * 1000L, (1000.0 * 2.0.pow(restartAttempts.toDouble())).toLong())
                    updateLog("watchdog", "⚠ Процесс упал. Перезапуск... (попытка ${restartAttempts + 1}, задержка ${backoffMs / 1000}s)", 50, true)
                    activeWorkers.value = 0
                    forceRegenerateUA = true
                    delay(backoffMs)
                    if (enabled.value && isActiveSession(sessionId)) {
                        restartAttempts = (restartAttempts + 1).coerceAtMost(6)
                        reconnectAll("процесс упал")
                    }
                    return@launch // startWatchdog будет перезапущен из start()
                }

                val nowElapsed = SystemClock.elapsedRealtime()
                val waitUntil = teamsWaitUntil.get()
                if (waitUntil > startupAtMs) {
                    startupDeadline = maxOf(startupDeadline, waitUntil.coerceAtMost(Long.MAX_VALUE - 120_000L) + 120_000L)
                }
                if (!running.value && nowElapsed > startupDeadline &&
                    pendingWorkerAuth.get() == 0 && !ManlCaptchaWebViewManager.isCaptchaPending
                ) {
                    updateLog("vpn_start_timeout", "Не удалось запустить VPN за 120 с. Переподключение…", 50, true)
                    reconnectAll("тайм-аут запуска VPN")
                    return@launch
                }

                // Детекция зомби: процесс жив, но 0 воркеров
                val workers = activeWorkers.value
                if (pendingWorkerAuth.get() > 0 || (workers <= 0 && nowElapsed < waitUntil)) {
                    zeroWorkersSince = 0L
                } else if (workers <= 0) {
                    if (zeroWorkersSince == 0L) {
                        zeroWorkersSince = System.currentTimeMillis()
                    } else if (
                        wrapAuthTimeoutCount >= 3 &&
                        processStartedAtMs > 0L &&
                        System.currentTimeMillis() - processStartedAtMs > 30_000 &&
                        lastActiveAtMs == 0L &&
                        !ManlCaptchaWebViewManager.isCaptchaPending
                    ) {
                        handleCriticalError(
                            "\u26a0\ufe0f WRAP/DTLS не подтвердился: сервер, сеть, endpoint или credentials. " +
                                "Воркеры остановлены."
                        )
                        return@launch
                    } else if (System.currentTimeMillis() - zeroWorkersSince > noWorkersTimeout && !ManlCaptchaWebViewManager.isCaptchaPending) {
                        updateLog("watchdog", "⚠ Нет активных потоков ${noWorkersTimeout / 1000}с. Перезапуск…", 50, true)
                        forceRegenerateUA = true
                        reconnectAll("зомби-процесс")
                        return@launch
                    }
                } else {
                    zeroWorkersSince = 0L
                    // Успешная активность — сбрасываем счётчик попыток рестарта
                    restartAttempts = 0

                    val now = System.currentTimeMillis()
                    if (
                        processStartedAtMs > 0L &&
                        now - processStartedAtMs > HEALTH_CHECK_GRACE_MS &&
                        lastStatsReceivedAtMs > 0L &&
                        now - lastStatsReceivedAtMs > STALE_STATS_MS &&
                        !ManlCaptchaWebViewManager.isCaptchaPending
                    ) {
                        updateLog(
                            "health_stale",
                            "⚠ Нет статистики от воркеров ${STALE_STATS_MS / 1000}с — переподключение...",
                            50,
                            true
                        )
                        reconnectAll("зависшее соединение")
                        return@launch
                    }
                }

                delay(5_000)
            }
        }
    }

    fun restartTransport(
        reason: String = "сменились параметры сети",
        details: String? = null,
        stabilizationDelayMs: Long = DEFAULT_RECOVERY_STABILIZATION_MS,
    ) {
        val generation = synchronized(startGate) {
            if (!enabled.value || currentParams == null) return
            networkPaused = false
            ++recoveryGeneration
        }
        reconnect(RecoveryTrigger(reason, details, stabilizationDelayMs), generation, networkChange = true)
    }

    fun reconnectAll(reason: String) {
        reconnectAll(reason, null, 0L)
    }

    fun reconnectAll(reason: String, details: String?, stabilizationDelayMs: Long = 0L) {
        reconnect(RecoveryTrigger(reason, details, stabilizationDelayMs), recoveryGeneration, networkChange = false)
    }

    private fun reconnect(trigger: RecoveryTrigger, generation: Long, networkChange: Boolean) {
        if (!canRecover(generation)) return
        val sourceSession = activeSessionId
        scope.launch {
            if (!networkChange && lastReconnectAtMs != 0L) {
                val remaining = MIN_RECONNECT_INTERVAL_MS - (SystemClock.elapsedRealtime() - lastReconnectAtMs)
                if (remaining > 0) delay(remaining)
            }
            reconnectMutex.withLock {
                if (!canRecover(generation) || (!networkChange && activeSessionId != sourceSession)) return@withLock
                val baseParams = currentParams ?: return@withLock
                val context = lastContext?.get() ?: return@withLock
                lastReconnectAtMs = SystemClock.elapsedRealtime()

                val session = beginRecoverySession(trigger)
                isReconnecting.value = true
                try {
                    if (trigger.stabilizationDelayMs > 0L) {
                        recoveryLog(session, "wait", "⏳ Ожидание стабилизации сети")
                        delay(trigger.stabilizationDelayMs)
                    }
                    if (!canRecover(generation)) return@withLock
                    recoveryLog(session, "restart", "🛡 Перезапуск TUN")
                    startJob?.cancelAndJoin()
                    if (!canRecover(generation)) return@withLock
                    val params = refreshTransportSnapshot(baseParams, context)
                    ensureTransportStopped(baseParams.port)
                    if (!canRecover(generation)) return@withLock
                    withContext(Dispatchers.Main) {
                        if (canRecover(generation) && config.value != null) {
                            wgHelper?.reloadTunnel()
                        }
                    }
                    synchronized(startGate) {
                        if (canRecover(generation)) start(context, params, isSwitching = true)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (canRecover(generation)) {
                        finishRecoverySession(success = false, detail = e.message ?: e::class.java.simpleName)
                    }
                } finally {
                    if (!canRecover(generation) && activeRecoverySession === session) {
                        cancelRecoverySession("состояние сети изменилось")
                    }
                    isReconnecting.value = networkPaused && enabled.value
                }
            }
        }
    }

    private fun canRecover(generation: Long): Boolean =
        enabled.value && !networkPaused && recoveryGeneration == generation

    fun pause() {
        val generation = synchronized(startGate) {
            if (!enabled.value || currentParams == null || networkPaused) return
            networkPaused = true
            isReconnecting.value = true
            isConnecting.value = true
            markRunning(false)
            activeWorkers.value = 0
            stats.value = "Ожидание сети..."
            ++recoveryGeneration
        }
        scope.launch {
            reconnectMutex.withLock {
                if (!enabled.value || !networkPaused || recoveryGeneration != generation) return@withLock
                startJob?.cancelAndJoin()
                if (!enabled.value || !networkPaused || recoveryGeneration != generation) return@withLock
                stopTransportProcess()
            }
        }
    }

    fun resume(
        reason: String = "сеть восстановлена",
        details: String? = null,
        stabilizationDelayMs: Long = DEFAULT_RECOVERY_STABILIZATION_MS,
    ) {
        restartTransport(reason, details, stabilizationDelayMs)
    }

    private fun killProcess(stopRaw: Boolean = true) {
        watchdogJob?.cancel()
        readerJob?.cancel()
        markExpectedStopForActiveSession()
        val rawCtx = lastContext?.get()
        if (stopRaw && currentParams?.rawTunEnabled == true && rawCtx != null) {
            scope.launch(Dispatchers.IO) {
                runCatching { RawTunEngine.stop(rawCtx) }
            }
        }
        stopGoProcessGracefully()
    }

    /** Вызывается из RawTunVpnService.onRevoke() — система сама отозвала VPN-разрешение. */
    fun onRawTunRevoked() {
        RawTunEngine.onVpnRevoked()
    }

    private fun stopGoProcessGracefully() {
        val proc = invalidateActiveSession()
        if (proc == null) return
        try {
            proc.outputStream.write("STOP\n".toByteArray(Charsets.UTF_8))
            proc.outputStream.flush()
        } catch (_: Exception) {
        }
        try {
            proc.waitFor(400, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
        }
        if (proc.isAlive) {
            try {
                proc.destroy()
            } catch (_: Exception) {
            }
            try {
                proc.waitFor(800, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }
        if (proc.isAlive) {
            try {
                proc.destroyForcibly()
            } catch (_: Exception) {
            }
            try {
                proc.waitFor(1500, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }
    }

    private fun canBindUdpPort(port: Int): Boolean {
        return try {
            DatagramSocket(null).use { socket ->
                socket.reuseAddress = true
                socket.bind(InetSocketAddress("127.0.0.1", port))
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun waitForUdpPortFree(port: Int, timeoutMs: Long = 6000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (canBindUdpPort(port)) return
            delay(100)
        }
        updateLog(
            "port_wait_warn",
            "Порт $port занят дольше обычного, пробуем запуск…",
            50,
            true
        )
    }

    private suspend fun stopTransportProcess() {
        killProcess(stopRaw = false)
        if (currentParams?.rawTunEnabled == true) {
            lastContext?.get()?.let { RawTunEngine.stop(it) }
        }
    }

    private suspend fun ensureTransportStopped(port: Int) {
        stopTransportProcess()
        waitForUdpPortFree(port)
    }

    private fun saveRemainingTraffic() {
        val id = activeProfileId
        val total = lastSessionTrafficMb
        val saved = lastSavedTrafficMb
        val diff = total - saved
        val context = lastContext?.get()
        if (id.isNotEmpty() && diff > 0.0 && context != null) {
            val appContext = context.applicationContext
            scope.launch {
                try {
                    ProfilesStore(appContext).incrementProfileTraffic(id, diff)
                } catch (_: Exception) {}
            }
        }
        activeProfileId = ""
        lastSavedTrafficMb = 0.0
        lastSessionTrafficMb = 0.0
    }

    private fun stopOnlyProcess() {
        saveRemainingTraffic()
        killProcess()
        markRunning(false)
        isConnecting.value = false
    }

    private fun log(message: String) {
        updateLog("internal_${message.hashCode()}", message, 50, false)
    }

    fun stop(force: Boolean = false, showDisconnecting: Boolean = true) {
        if (!force && !networkPaused && isConnecting.value && !running.value) {
            val age = _connectionAttemptStartedAt.value?.let { SystemClock.elapsedRealtime() - it }
            if (age != null && age in 0 until CONNECT_STOP_GRACE_MS) {
                android.util.Log.w("WDTT", "Ignoring STOP during connect grace (${age}ms)")
                return
            }
        }
        if (showDisconnecting) {
            ConnectionProgressManager.markDisconnecting(showWhileIdle = enabled.value || isConnecting.value)
        }
        synchronized(startGate) {
            enabled.value = false
            _connectionAttemptStartedAt.value = null
            networkPaused = false
            recoveryGeneration++
            isReconnecting.value = false
        }
        cancelRecoverySession("туннель выключен вручную")
        saveRemainingTraffic()
        startJob?.cancel()
        startJob = null

        try {
    VkAuthWebViewManager.notifyCancelled()
} catch (_: Exception) {
}
        if (currentParams?.rawTunEnabled == true) {
            val rawCtx = lastContext?.get()
            if (rawCtx != null) {
                scope.launch(Dispatchers.IO) {
                    runCatching { RawTunEngine.stop(rawCtx) }
                }
            }
        }
        scope.launch(Dispatchers.Main) {
            wgHelper?.stopTunnel()
        }
        killProcess()
        markRunning(false)
        isConnecting.value = false
        activeWorkers.value = 0
        currentParams = null
    }

    // Suspend-версия: гарантирует что процесс мёртв и UDP-порт свободен
    suspend fun stopAndWait() {
        ConnectionProgressManager.markDisconnecting()
        synchronized(startGate) {
            enabled.value = false
            _connectionAttemptStartedAt.value = null
            networkPaused = false
            recoveryGeneration++
            isReconnecting.value = false
        }
        cancelRecoverySession("туннель выключен вручную")
        saveRemainingTraffic()
        startJob?.cancel()
        startJob = null

        try {
    VkAuthWebViewManager.notifyCancelled()
} catch (_: Exception) {
        }
        val port = currentParams?.port ?: 9000
        if (currentParams?.rawTunEnabled == true) {
            lastContext?.get()?.let { rawCtx ->
                RawTunEngine.stop(rawCtx)
            }
        }
        withContext(Dispatchers.Main) {
            wgHelper?.stopTunnel()
        }
        withContext(Dispatchers.IO) {
            ensureTransportStopped(port)
            markRunning(false)
            isConnecting.value = false
            activeWorkers.value = 0
            currentParams = null
        }
    }

    fun reloadWireGuard() {
        val params = currentParams ?: return
        if (!enabled.value || !running.value) return
        if (params.rawTunEnabled) {
            reconnectAll("изменился список приложений VPN")
        } else {
            scope.launch { wgHelper?.reloadTunnel() }
        }
    }

    // ==================== CAPTCHA SOLVER (WebView Mode) ====================

    /**
     * Вызывается при получении CAPTCHA_SOLVE от Go-процесса.
     * auto: одна короткая скрытая попытка для Go-оркестратора.
     * manual: сразу видимый WebView.
     * selected: старое поведение из UI, когда пользователь сам выбрал режим.
     * Результат записывает читатель той сессии, которая запросила проверку.
     */
    private suspend fun handleCaptchaSolve(proc: Process, requestMode: String, redirectUri: String, sessionToken: String): CaptchaReply {
        val ctx = lastContext?.get() ?: return CaptchaReply("error:context is null")
        val mode = requestMode.lowercase()

        return try {
            val token = when (mode) {
                "auto" -> solveSingleAutoWebViewCaptcha(redirectUri, sessionToken)
                "manual" -> solveManualCaptcha(ctx, redirectUri, proc)
                else -> {
                    if (currentCaptchaSolveMethod == "auto") {
                        solveAutoWebViewCaptcha(ctx, redirectUri, sessionToken, proc)
                    } else {
                        solveManualCaptcha(ctx, redirectUri, proc)
                    }
                }
            }
            updateLog("captcha_wv_step_4", "[КАПЧА WBV] Капча решена ✓", 5, false)
            CaptchaReply(token)
        } catch (e: ManualCaptchaFailure) {
            updateLog("captcha_wv_err", "[КАПЧА WBV] ${e.reason.message}", 5, e.reason != ManualCaptchaEnd.USER_CANCELLED)
            CaptchaReply("error:${e.reason.protocolError}", stopTunnel = e.reason == ManualCaptchaEnd.USER_CANCELLED)
        } catch (e: IllegalStateException) {
            val errorMsg = e.message ?: "WV state error"
            updateLog("captcha_wv_err", "[КАПЧА WBV] $errorMsg", 5, true)
            CaptchaReply("error:$errorMsg")
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            if (!currentCoroutineContext().isActive) throw e
            updateLog("captcha_wv_err", "[КАПЧА WBV] Таймаут WebView", 5, true)
            CaptchaReply("error:timeout")
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            if (!currentCoroutineContext().isActive) throw e
            updateLog("captcha_wv_err", "[КАПЧА WBV] Отменено", 5, true)
            CaptchaReply("error:cancelled")
        } catch (e: Exception) {
            val errorMsg = e.message ?: "${e::class.simpleName}"
            if (errorMsg != "tunnel stopped") {
                updateLog("captcha_wv_err", "[КАПЧА WBV] Ошибка — $errorMsg", 5, true)
            }
            CaptchaReply("error:$errorMsg")
        }
    }

    private suspend fun solveManualCaptcha(context: Context, redirectUri: String, proc: Process): String {
        updateLog("captcha_wv_step_1", "[КАПЧА WBV] Ожидание ручной проверки VK", 5, false)
        return when (val result = ManlCaptchaWebViewManager.solveCaptcha(context, redirectUri, proc)) {
            is ManualCaptchaResult.Success -> result.token
            is ManualCaptchaResult.Failure -> throw ManualCaptchaFailure(result.reason)
        }
    }

    private suspend fun solveSingleAutoWebViewCaptcha(
        redirectUri: String,
        sessionToken: String
    ): String {
        updateLog("captcha_wv_step_1", "[КАПЧА WBV] Авто WebView попытка 10с...", 5, false)
        return CaptchaWebViewManager.solveCaptchaAsync(redirectUri, sessionToken) { step ->
            updateLog("captcha_wv_auto_step", "[КАПЧА WBV] $step", 5, false)
        }
    }

    private suspend fun solveAutoWebViewCaptcha(
        ctx: Context,
        redirectUri: String,
        sessionToken: String,
        proc: Process,
    ): String {
        for (attempt in 1..2) {
            updateLog("captcha_wv_step_1", "[КАПЧА WBV] Авто WebView попытка $attempt/2...", 5, false)
            try {
                return CaptchaWebViewManager.solveCaptchaAsync(redirectUri, sessionToken) { step ->
                    updateLog("captcha_wv_auto_step", "[КАПЧА WBV] $step", 5, false)
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                updateLog("captcha_wv_timeout_$attempt", "[КАПЧА WBV] Авто таймаут 10с ($attempt/2)", 5, attempt == 2)
                if (attempt == 2) {
                    updateLog("captcha_wv_fallback", "[КАПЧА WBV] 2 таймаута авто, открыт ручной WebView", 5, false)
                    return solveManualCaptcha(ctx, redirectUri, proc)
                }
            } catch (e: IllegalStateException) {
                if (e.message == CaptchaWebViewManager.ERROR_SLIDER_DETECTED) {
                    updateLog("captcha_wv_fallback", "[КАПЧА WBV] Обнаружен слайдер, открыт ручной WebView", 5, false)
                    return solveManualCaptcha(ctx, redirectUri, proc)
                }
                throw e
            }
        }
        return solveManualCaptcha(ctx, redirectUri, proc)
    }

    /**
     * Записывает результат решения капчи в stdin Go-процесса.
     */
    private fun writeCaptchaResult(proc: Process, sessionId: Long, result: String) {
        if (!isActiveSession(sessionId, proc) || !proc.isAlive) return
        try {
            val line = "CAPTCHA_RESULT|${result.replace('\r', ' ').replace('\n', ' ')}\n"
            proc.outputStream.write(line.toByteArray(Charsets.UTF_8))
            proc.outputStream.flush()
        } catch (e: Exception) {
            updateLog("captcha_write_err", "[КАПЧА] Ошибка записи: ${e.message}", 200, true)
        }
    }

    private suspend fun handleVkWorkerAuth(proc: Process, sessionId: Long, request: String, slot: Int?, hash: String) {
        if (!isActiveSession(sessionId, proc)) return
        val ctx = lastContext?.get()
        val encoded = if (ctx != null && slot != null) {
            try {
                val credentials = VkAuthWebViewManager.authenticateWorker(ctx, hash, slot).getOrThrow()
                if (ConnectionProgressManager.state.value.currentStage == ConnectionStage.VK) {
                    ConnectionProgressManager.completeStageAndRun(ConnectionStage.VK, ConnectionStage.WRAP)
                }
                updateLog("vk_worker_$slot", "[VK Auth] Аккаунт $slot вошёл в звонок", 5, false)
                VkAuthWebViewManager.encodeTurnCreds(credentials)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                updateLog("vk_worker_$slot", "[VK Auth] Аккаунт $slot не вошёл в звонок. Проверьте сессию VK и ссылку.", 99, true)
                "error"
            }
        } else "error"
        if (!isActiveSession(sessionId, proc) || !proc.isAlive) return
        try {
            proc.outputStream.write("VK_WORKER_TURN_RESULT|$request|$encoded\n".toByteArray(Charsets.UTF_8))
            proc.outputStream.flush()
        } catch (_: java.io.IOException) {
            updateLog("vk_auth_write_err", "[VK Auth] Не удалось передать параметры TURN воркеру", 99, true)
        }
    }

            private suspend fun handleVkAuthRequired(hash: String) {
                val ctx = lastContext?.get()
                if (ctx == null) {
                    writeTurnCredsError()
                    return
                }

                updateLog("vk_auth_refresh", "[VK Auth] Обновление TURN для ${hash.take(8)}…", 5, false)

                try {
                    val result = VkAuthWebViewManager.authenticate(ctx, hash)
                    val creds = result.getOrElse {
                        writeTurnCredsError()
                        updateLog("vk_auth_refresh_fail", "[VK Auth] Ошибка: ${it.message}", 99, true)
                        return
                    }

                    writeTurnCreds(hash, creds)
                    updateLog("vk_auth_refresh_ok", "[VK Auth] TURN обновлены", 5, false)
                } catch (e: Exception) {
                    writeTurnCredsError()
                    updateLog("vk_auth_refresh_fail", "VK auth: ${e.message}", 99, true)
                }
            }

            private fun writeTurnCreds(hash: String, creds: VkTurnCreds) {
                val proc = process
                if (proc == null || !proc.isAlive) return

                try {
                    val line = VkAuthWebViewManager.encodeTurnCredsPayload(hash, creds)
                    proc.outputStream.write(line.toByteArray(Charsets.UTF_8))
                    proc.outputStream.flush()
                } catch (e: Exception) {
                    updateLog("vk_auth_write_err", "Ошибка записи TURN: ${e.message}", 200, true)
                }
            }

            private fun writeTurnCredsError() {
                val proc = process
                if (proc == null || !proc.isAlive) return

                try {
                    proc.outputStream.write("TURN_CREDS|error:cancelled\n".toByteArray(Charsets.UTF_8))
                    proc.outputStream.flush()
                } catch (_: Exception) {
                }
            }

    fun clearLogs() {
        logs.value = emptyList()
        activeWorkers.value = 0
    }

    fun startCooldown(seconds: Int) {
        cooldownJob?.cancel()
        cooldownSeconds.value = seconds
        cooldownJob = scope.launch(Dispatchers.Main) {
            while (cooldownSeconds.value > 0) {
                delay(1000)
                cooldownSeconds.update { it - 1 }
            }
        }
    }

    private fun currentTransportDiagnosticLabel(): String =
        transportDiagnosticLabel(currentParams?.transportMode?.resolveForRuntime() ?: TransportMode.NORMAL)

    private fun transportDiagnosticLabel(mode: TransportMode): String = when (mode) {
        TransportMode.DIRECT -> "Direct"
        TransportMode.TURN_TCP -> "TURN TCP / DTLS"
        TransportMode.RAW_TUN -> "RAW"
        TransportMode.AUTO, TransportMode.NORMAL -> "DTLS"
    }

    /** Переписывает только пользовательскую подпись ошибки, сохраняя исходную классификацию. */
    private fun displayTransportError(message: String): String {
        val label = currentTransportDiagnosticLabel()
        if (label == "DTLS") return message
        return transportErrorLabel(message, label)
    }

    private fun transportHandshakeText(transport: String): String = when (transport) {
        "Direct" -> "Подготовка Direct-соединения..."
        "RAW" -> "Подготовка RAW-соединения..."
        else -> "Рукопожатие (Handshake)..."
    }

    private fun Throwable.readableMessage(): String {
        val text = message ?: localizedMessage
        return if (text.isNullOrBlank()) this::class.java.simpleName else "${this::class.java.simpleName}: $text"
    }
}

data class TunnelParams(
    val peer: String,
    val host: String = "",
    val vkHashes: String,
    val vkHashSource: String = SettingsStore.VK_HASH_SOURCE_LOCAL,
    val serverHashFallbackCache: String = "",
    val serverHashesFetchedFreshFromApi: Boolean = false,
    val usedServerCacheOnResolve: Boolean = false,
    val usingServerHashFallback: Boolean = false,
    val secondaryVkHash: String = "",
    val workersPerHash: Int,
    val port: Int,
    val dtlsPort: Int = 56000,
    val wgPort: Int = 56001,
    val directPort: Int = 56002,
    val serverRawPort: Int = 56003,
    val transportMode: TransportMode = TransportMode.NORMAL,
    val activeServerId: String = "",
    val sni: String = "",
    val connectionPassword: String = "",
    val protocol: String = "udp",
    val captchaMode: String = "auto", // "auto", "wv" или "rjs"
    val captchaSolveMethod: String = "auto", // "manual" или "auto"
    val vkAuthMode: String = "anonymous", // "account" или "anonymous"
    val vkAnonPath: String = "vkcalls", // "vkcalls" или "legacy" (только anonymous)
    val goDnsArg: String = "yandex", // yandex/cloudflare/google, doh-*, custom:IP, doh:URL
    val obfsMode: String = "audio", // "audio" or "video"
    val detailedLogs: Boolean = false,
) {
    internal val canStart: Boolean
        get() = peer.isNotBlank() && connectionPassword.isNotBlank() && (usesVkTeams || vkHashes.isNotBlank())

    internal val usesVkTeams: Boolean
        get() = vkAuthMode == SettingsStore.VK_AUTH_TEAMS

    val directEnabled: Boolean
        get() = transportMode.resolveForRuntime().isDirect()

    val turnTcpEnabled: Boolean
        get() = transportMode.resolveForRuntime().isTurnTcp()

    val rawTunEnabled: Boolean
        get() = transportMode.resolveForRuntime().isRawTun()
}
