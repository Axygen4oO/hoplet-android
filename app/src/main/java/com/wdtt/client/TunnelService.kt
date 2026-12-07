package com.wdtt.client

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest

private const val TUNNEL_NOTIFICATION_CHANNEL_ID = NotificationHelper.TUNNEL_CHANNEL_ID
private const val TUNNEL_NOTIFICATION_ID = 1

class TunnelService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var updateJob: Job? = null
    private var startupJob: Job? = null
    private var lastNotificationText: String? = null
    private var lastPublishedEnabled: Boolean? = null
    private lateinit var networkMonitor: TunnelNetworkMonitor
    private var lastVpnReconnectAttemptMs = 0L

    private fun resolvedVkHashesFromIntent(intent: Intent): ResolvedVkHashes? {
        val source = SettingsStore.normalizeVkHashSource(
            intent.getStringExtra("vk_hash_source") ?: SettingsStore.VK_HASH_SOURCE_SERVER
        )
        val hashes = SettingsStore.normalizeVkHashes(intent.getStringExtra("vk_hashes"))
        if (hashes.isBlank()) return null
        return ResolvedVkHashes(
            source = source,
            hashes = hashes,
            usedServerCache = intent.getBooleanExtra("server_hashes_used_cache", false),
            serverHashesFetchedFreshFromApi = intent.getBooleanExtra("server_hashes_fresh_from_api", false),
            serverCacheFallbackHashes = SettingsStore.normalizeVkHashes(intent.getStringExtra("server_hash_fallback_cache")),
        )
    }

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureTunnelChannel(this)
        createNotificationChannel()
        networkMonitor = TunnelNetworkMonitor(
            context = applicationContext,
            updateNotification = ::updateNotification,
            pauseTunnel = { TunnelManager.pause() },
            resumeTunnel = { reason, details, stabilizationDelayMs ->
                TunnelManager.resume(reason, details, stabilizationDelayMs)
            },
            restartTransport = { reason, details, stabilizationDelayMs ->
                TunnelManager.restartTransport(reason, details, stabilizationDelayMs)
            },
            stopTunnel = { stopTunnel(force = true) },
        )
        networkMonitor.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        android.util.Log.d("TUNNEL", "onStartCommand")
        if (intent == null) {
            restoreTunnel()
            return START_STICKY
        }

        when (intent.action) {
            "START", "START_FORCED" -> {
                if (startupJob?.isActive == true || TunnelManager.running.value) return START_STICKY
                val notification = createNotification("Запуск...")
                startPersistentForeground(notification)
                TunnelManager.beginConnecting()
                android.util.Log.d("TUNNEL", "Starting tunnel")
                val appContext = applicationContext
                startupJob = TunnelManager.scope.launch {
                    try {
                        val store = SettingsStore(appContext)
                        SettingsStore.awaitMigrations(appContext)
                        val basePeerRaw = intent.getStringExtra("peer")?.takeIf { it.isNotEmpty() } ?: store.peer.first()
                        val baseHost = PeerAddress.host(basePeerRaw)
                        val manualPortsEnabled = store.manualPortsEnabled.first()
                        val serverDtlsPort = if (manualPortsEnabled) store.serverDtlsPort.first() else 56000
                        val serverDirectPort = if (manualPortsEnabled) store.serverDirectPort.first() else 56002
                        val serverRawPort = if (manualPortsEnabled) store.serverRawPort.first() else 56003
                        val transportMode = normalizeTransportMode(
                            intent.getStringExtra("transport_mode") ?: store.transportMode.first().toPersistedValue()
                        )
                        val serverPort = when {
                            transportMode.isRawTun() -> serverRawPort
                            transportMode.isDirect() -> serverDirectPort
                            else -> serverDtlsPort
                        }
                        val peerWithPort = if (baseHost.isBlank()) baseHost else PeerAddress.ensurePort(baseHost, serverPort)
                        val vkAnonPath = SettingsStore.normalizeVkAnonPath(
                            intent.getStringExtra("vk_anon_path")?.takeIf { it.isNotEmpty() }
                                ?: store.vkAnonPath.first()
                        )
                        val goDnsArg = intent.getStringExtra("go_dns_arg")?.takeIf { it.isNotEmpty() }
                            ?: store.resolveGoDnsArg()
                        val obfsMode = SettingsStore.normalizeObfsMode(
                            intent.getStringExtra("obfs_mode")?.takeIf { it.isNotEmpty() }
                                ?: store.obfsMode.first()
                        )
                        val teams = store.vkTeamsCreds.first()
                        val resolvedHashes = if (teams) null else {
                            resolvedVkHashesFromIntent(intent) ?: VkHashSourceResolver.resolveForConnection(
                                context = appContext,
                                settingsStore = store,
                                peer = baseHost,
                            )
                        }
                        val currentProfileId = store.currentProfileId.first()
                        
                        val params = TunnelParams(
                            peer = peerWithPort,
                            host = baseHost,
                            vkHashes = resolvedHashes?.hashes.orEmpty(),
                            vkHashSource = resolvedHashes?.source ?: SettingsStore.VK_HASH_SOURCE_LOCAL,
                            serverHashFallbackCache = resolvedHashes?.serverCacheFallbackHashes.orEmpty(),
                            serverHashesFetchedFreshFromApi = resolvedHashes?.serverHashesFetchedFreshFromApi == true,
                            usedServerCacheOnResolve = resolvedHashes?.usedServerCache == true,

                            secondaryVkHash = intent.getStringExtra("secondary_vk_hash")?.takeIf { it.isNotEmpty() } ?: store.secondaryVkHash.first(),
                            workersPerHash = intent.getIntExtra("workers_per_hash", 0).takeIf { it > 0 } ?: store.workersPerHash.first(),
                            port = intent.getIntExtra("port", 0).takeIf { it > 0 } ?: store.listenPort.first(),
                            dtlsPort = serverDtlsPort,
                            wgPort = if (manualPortsEnabled) store.serverWgPort.first() else 56001,
                            directPort = serverDirectPort,
                            serverRawPort = serverRawPort,
                            transportMode = transportMode,
                            activeServerId = currentProfileId,
                            sni = intent.getStringExtra("sni")?.takeIf { it.isNotEmpty() } ?: store.sni.first(),
                            connectionPassword = intent.getStringExtra("connection_password")?.takeIf { it.isNotEmpty() } ?: store.connectionPassword.first(),
                            protocol = intent.getStringExtra("protocol")?.takeIf { it.isNotEmpty() } ?: store.protocol.first(),
                            captchaMode = sanitizeCaptchaMode(intent.getStringExtra("captcha_mode")?.takeIf { it.isNotEmpty() } ?: store.captchaMode.first()),
                            captchaSolveMethod = intent.getStringExtra("captcha_solve_method")?.takeIf { it.isNotEmpty() } ?: store.captchaSolveMethod.first(),
                            vkAuthMode = if (teams) SettingsStore.VK_AUTH_TEAMS else intent.getStringExtra("vk_auth_mode")?.takeIf { it.isNotEmpty() } ?: store.vkAuthMode.first(),
                            vkAnonPath = vkAnonPath,
                            goDnsArg = goDnsArg,
                            obfsMode = obfsMode,
                            detailedLogs = store.detailedLogs.first()
                        )
                        launch(Dispatchers.Main) {
                            if (params.canStart) {
                                if (intent.action == "START_FORCED") {
                                    TunnelManager.showBlockerWarning.value = false
                                    startTunnel(params, forceStart = true)
                                } else {
                                    startTunnel(params, forceStart = false)
                                }
                            } else {
                                failStartup(resolvedHashes?.errorMessage ?: "Проверьте параметры подключения")
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        launch(Dispatchers.Main) {
                            Log.e("TunnelService", "Не удалось подготовить подключение", e)
                            failStartup("Не удалось подготовить подключение")
                        }
                    }
                }
            }
            "STOP" -> stopTunnel(force = true)
            "DEPLOY_START" -> {
                val notification = createNotification("Установка на сервер...", "DEPLOY_CANCEL", "Отменить")
                startPersistentForeground(notification)
                acquireWakeLock()
            }
            "DEPLOY_CANCEL" -> {
                com.wdtt.client.DeployManager.writeError("[!] ❌ Установка отменена пользователем")
                com.wdtt.client.DeployManager.stopDeploy("error: Отменена пользователем")
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
            "DEPLOY_STOP" -> {
                releaseWakeLock()
                if (!TunnelManager.enabled.value) {
                    stopTunnel()
                } else {
                    updateNotification("Туннель активен")
                }
            }
        }
        return START_STICKY
    }

    private fun restoreTunnel() {
        if (startupJob?.isActive == true || TunnelManager.running.value) return
        val notification = createNotification("Восстановление соединения...")
        startPersistentForeground(notification)
        TunnelManager.beginConnecting()
        
        val appContext = applicationContext
        startupJob = TunnelManager.scope.launch {
            try {
                val store = SettingsStore(appContext)
                SettingsStore.awaitMigrations(appContext)
                val basePeer = store.peer.first()
                val baseHost = PeerAddress.host(basePeer)
                val manualPortsEnabled = store.manualPortsEnabled.first()
                val serverDtlsPort = if (manualPortsEnabled) store.serverDtlsPort.first() else 56000
                val serverDirectPort = if (manualPortsEnabled) store.serverDirectPort.first() else 56002
                val serverRawPort = if (manualPortsEnabled) store.serverRawPort.first() else 56003
                val transportMode = store.transportMode.first()
                val serverPort = when {
                    transportMode.isRawTun() -> serverRawPort
                    transportMode.isDirect() -> serverDirectPort
                    else -> serverDtlsPort
                }
                val peerWithPort = if (baseHost.isBlank()) baseHost else PeerAddress.ensurePort(baseHost, serverPort)
                val teams = store.vkTeamsCreds.first()
                val resolvedHashes = if (teams) null else VkHashSourceResolver.resolveForConnection(
                    context = appContext,
                    settingsStore = store,
                    peer = baseHost,
                )
                val currentProfileId = store.currentProfileId.first()
                val params = TunnelParams(
                    peer = peerWithPort,
                    host = baseHost,
                    vkHashes = resolvedHashes?.hashes.orEmpty(),
                    vkHashSource = resolvedHashes?.source ?: SettingsStore.VK_HASH_SOURCE_LOCAL,
                    serverHashFallbackCache = resolvedHashes?.serverCacheFallbackHashes.orEmpty(),
                    serverHashesFetchedFreshFromApi = resolvedHashes?.serverHashesFetchedFreshFromApi == true,
                    usedServerCacheOnResolve = resolvedHashes?.usedServerCache == true,

                    secondaryVkHash = store.secondaryVkHash.first(),
                    workersPerHash = store.workersPerHash.first(),
                    port = store.listenPort.first(),
                    dtlsPort = serverDtlsPort,
                    wgPort = if (manualPortsEnabled) store.serverWgPort.first() else 56001,
                    directPort = serverDirectPort,
                    serverRawPort = serverRawPort,
                    transportMode = transportMode,
                    activeServerId = currentProfileId,
                    sni = store.sni.first(),
                    connectionPassword = store.connectionPassword.first(),
                    captchaMode = sanitizeCaptchaMode(store.captchaMode.first()),
                    captchaSolveMethod = store.captchaSolveMethod.first(),
                    vkAuthMode = if (teams) SettingsStore.VK_AUTH_TEAMS else store.vkAuthMode.first(),
                    vkAnonPath = SettingsStore.normalizeVkAnonPath(store.vkAnonPath.first()),
                    goDnsArg = store.resolveGoDnsArg(),
                    obfsMode = SettingsStore.normalizeObfsMode(store.obfsMode.first()),
                    detailedLogs = store.detailedLogs.first()
                )
                if (params.canStart) {
                    launch(Dispatchers.Main) {
                        startTunnel(params)
                    }
                } else {
                    launch(Dispatchers.Main) {
                        failStartup(resolvedHashes?.errorMessage ?: "Проверьте параметры подключения")
                    }
                }
                } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                launch(Dispatchers.Main) {
                    Log.e("TunnelService", "Не удалось восстановить подключение", e)
                    failStartup("Не удалось восстановить подключение")
                }
            }
        }
    }

    private fun startTunnel(params: TunnelParams, forceStart: Boolean = false) {
        updateNotification("Подключение...")
        acquireWakeLock()
        ServerNotificationManager.startForTunnel(applicationContext)

        // WebView при необходимости создаётся во время подключения через звонок VK.
        if (!params.usesVkTeams) {
            CaptchaWebViewManager.onTunnelStart(applicationContext)
        }


        TunnelManager.start(
            this,
            params,
            isSwitching = false,
            forceStart = forceStart
        )
        networkMonitor.onTunnelStarted()
        startStatsUpdater()
    }

    private fun failStartup(message: String) {
        stopTunnel(force = true)
        TunnelManager.addNetworkLog(message)
        ConnectionProgressManager.failCurrent(message)
    }

    private fun stopTunnel(force: Boolean = false) {
        startupJob?.cancel()
        startupJob = null
        updateJob?.cancel()
        ServerNotificationManager.stopForTunnel()

        // Уничтожаем текущий WebView (если капча решается) и чистим контекст
        CaptchaWebViewManager.onTunnelStop()

        TunnelManager.stop(force)
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(TUNNEL_NOTIFICATION_ID)
        TunnelWidgetProvider.updateWidgetState(applicationContext, false, "Нажмите для подключения")
        QuickToggleTileService.requestTileUpdate(applicationContext)
        AppShortcuts.refreshAsync(applicationContext)
        stopSelf()
    }

    private fun sanitizeCaptchaMode(mode: String?): String {
        return when (mode?.lowercase()) {
            "auto" -> "auto"
            "rjs" -> "rjs"
            "wv" -> "wv"
            else -> "auto"
        }
    }


    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "wdtt:tunnel_cpu"
        ).apply { 
            setReferenceCounted(false)
            acquire(120_000L)
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
        wakeLock = null
    }

    private fun startStatsUpdater() {
        updateJob?.cancel()
        updateJob = TunnelManager.scope.launch(Dispatchers.Main) {
            // Сторож следит за пропажей уже поднятого TUN-интерфейса, а не за его
            // отсутствием во время подключения (капча, VK-креды и т.д.).
            val wireGuard = WireGuardHelper(applicationContext)
            var wasEverUp = false
            delay(1000)

            val reconnectObserver = launch {
                TunnelManager.isReconnecting.collectLatest { reconnecting ->
                    if (reconnecting && TunnelManager.enabled.value && !networkMonitor.isTunnelPaused) {
                        updateNotification("Автовосстановление TUN...")
                    }
                }
            }

            try {
                while (isActive) {
                    if (!TunnelManager.enabled.value) {
                        // Пользователь полностью выключил туннель — сервис больше не нужен.
                        stopSelf()
                        break
                    }
                    if (TunnelManager.running.value && !networkMonitor.isTunnelPaused) {
                        releaseWakeLock()
                        when (wireGuard.watchdogState()) {
                            WireGuardHelper.WatchdogState.UP -> wasEverUp = true
                            WireGuardHelper.WatchdogState.DISABLED_BY_EMPTY_WHITELIST -> Unit
                            WireGuardHelper.WatchdogState.DOWN -> {
                                if (wasEverUp) {
                                    val now = System.currentTimeMillis()
                                    if (now - lastVpnReconnectAttemptMs >= 15_000) {
                                        lastVpnReconnectAttemptMs = now
                                        Log.w(
                                            "TunnelService",
                                            "TUN-интерфейс пропал — пробуем переподключение"
                                        )
                                        updateNotification("Восстановление TUN-интерфейса...")
                                        TunnelManager.reconnectAll(
                                            reason = "пропал TUN-интерфейс",
                                        )
                                        wasEverUp = false
                                    }
                                }
                            }
                        }
                    }
                    if (TunnelManager.enabled.value && !networkMonitor.isTunnelPaused && !TunnelManager.isReconnecting.value) {
                        updateNotification(buildTunnelNotificationText())
                    }
                    delay(2000)
                }
            } finally {
                reconnectObserver.cancel()
            }
        }
    }

    private fun buildTunnelNotificationText(): String {
        val statsText = TunnelManager.stats.value.trim()
        return when {
            statsText.isEmpty() -> "Туннель активен"
            statsText == "Ожидание данных..." -> "Туннель активен"
            else -> statsText
        }
    }

    private fun createNotificationChannel() {
        NotificationHelper.ensureTunnelChannel(this)
    }

    private fun createNotification(text: String, actionName: String = "STOP", actionTitle: String = "Отключить"): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        
        val stopIntent = PendingIntent.getService(
            this, if (actionName == "STOP") 1 else 2,
            Intent(this, TunnelService::class.java).apply { action = actionName },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, TUNNEL_NOTIFICATION_CHANNEL_ID)
            .setContentTitle("Hoplet")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_connected)
            .setOngoing(true)
            .setLocalOnly(true)
            .setContentIntent(openIntent)
            .addAction(R.drawable.ic_stop, actionTitle, stopIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFAULT)
            // ВАЖНО: Делаем уведомление публичным (видимым на локскрине)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // Категория SERVICE помогает системе понять важность
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(true)
            .setUsesChronometer(false)
            .setWhen(System.currentTimeMillis())
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }

    private fun startPersistentForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(TUNNEL_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(TUNNEL_NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(text: String) {
        val enabled = TunnelManager.enabled.value
        val stateChanged = lastPublishedEnabled != enabled
        if (lastNotificationText == text && !stateChanged) return
        if (lastNotificationText != text) {
            lastNotificationText = text
            val notification = createNotification(text)
            // Обновляем через startForeground — так надёжнее на Android 13+ и китайских прошивках.
            startPersistentForeground(notification)
        }
        TunnelWidgetProvider.updateWidgetState(applicationContext, enabled, text)
        if (stateChanged) {
            lastPublishedEnabled = enabled
            QuickToggleTileService.requestTileUpdate(applicationContext)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        networkMonitor.stop()
        if (startupJob?.isActive == true || TunnelManager.enabled.value || TunnelManager.running.value) {
            stopTunnel(force = true)
        } else {
            updateJob?.cancel()
            ServerNotificationManager.stopForTunnel()
            TunnelManager.stop(force = true, showDisconnecting = false)
            releaseWakeLock()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
