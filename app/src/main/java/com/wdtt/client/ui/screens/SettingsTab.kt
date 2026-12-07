package com.wdtt.client.ui.screens

import com.wdtt.client.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.automirrored.outlined.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.PeerAddress
import com.wdtt.client.ConnectionLifecycle
import com.wdtt.client.TunnelControl
import com.wdtt.client.connectionCancelRemainingMs
import com.wdtt.client.ConnectionProgressManager
import com.wdtt.client.HopletTheme




import com.wdtt.client.ServerVkHashes
import com.wdtt.client.SettingsStore
import com.wdtt.client.TunnelManager
import com.wdtt.client.TunnelService
import com.wdtt.client.VkHashSourceResolver
import com.wdtt.client.WDTTColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wdtt.client.VkAccount
import com.wdtt.client.VkAccountInfo
import com.wdtt.client.VkAuthWebViewManager
import kotlin.math.roundToInt
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.material3.HorizontalDivider
import com.wdtt.client.NotificationHelper
import com.wdtt.client.HashCheckHelper
import com.wdtt.client.HashCheckResult
import com.wdtt.client.isNewerVersion
import com.wdtt.client.isNewerRelease
import com.wdtt.client.isProductionOtaRelease
import com.wdtt.client.isDirect
import com.wdtt.client.isRawTun
import com.wdtt.client.TransportMode
import com.wdtt.client.stripVkUrlStatic
import com.wdtt.client.transportModeDescription
import com.wdtt.client.transportModeTitle
import com.wdtt.client.toPersistedValue
import com.wdtt.client.resolveForRuntime

import androidx.compose.ui.res.stringResource

import java.net.HttpURLConnection
import java.net.URL

import com.wdtt.client.AdminSession
import com.wdtt.client.PushRegistrationClient
import org.json.JSONObject
import java.io.OutputStreamWriter


import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.text.withStyle
import com.wdtt.client.ui.components.AppCardDefaults
import com.wdtt.client.ui.components.AppSectionCard
import com.wdtt.client.ui.components.ConnectionControlState
import com.wdtt.client.ui.components.ConnectionProgressCard
import com.wdtt.client.ui.components.HopletAlertDialog
import com.wdtt.client.ui.components.HopletDialog
import com.wdtt.client.ui.components.HopletDialogBodyText
import com.wdtt.client.ui.components.HopletDropdownMenu
import com.wdtt.client.ui.components.HopletDropdownMenuItem
import com.wdtt.client.ui.components.HopletGlassSurface
import com.wdtt.client.ui.components.HopletModalDefaults
import com.wdtt.client.ui.components.HopletModalSurface
import com.wdtt.client.ui.components.HopletPrimaryButton
import com.wdtt.client.ui.components.HopletRevealEasing
import com.wdtt.client.ui.components.HopletSecondaryButton
import com.wdtt.client.ui.components.HopletSectionTitle
import com.wdtt.client.ui.components.HopletSwitch
import com.wdtt.client.ui.components.TunnelConnectionButton
import com.wdtt.client.ui.components.hopletOutlinedTextFieldColors
import com.wdtt.client.ui.dialogs.WelcomeDialog
import com.wdtt.client.ui.dialogs.WelcomeDialogContext
import com.wdtt.client.ui.dialogs.notificationBadgeLabel


private const val WORKERS_PER_GROUP = 9

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SettingsTab(
    onConnectRequested: () -> Unit = {},
    onUpdatesClick: () -> Unit = {},
    onNotificationsClick: () -> Unit = {},
	unreadNotificationCount: Int = 0,
    updateVersionLabel: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsStore = remember { SettingsStore(context) }

    val currentDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(currentDensity.density, fontScale = 1f)
    ) {
        SettingsTabContent(
            context = context,
            scope = scope,
            settingsStore = settingsStore,
            onConnectRequested = onConnectRequested,
            onUpdatesClick = onUpdatesClick,
            onNotificationsClick = onNotificationsClick,
			unreadNotificationCount = unreadNotificationCount,
            updateVersionLabel = updateVersionLabel
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SettingsTabContent(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    settingsStore: SettingsStore,
    onConnectRequested: () -> Unit = {},
    onUpdatesClick: () -> Unit = {},
    onNotificationsClick: () -> Unit = {},
	unreadNotificationCount: Int = 0,
    updateVersionLabel: String? = null,
) {
    val savedConnectionPassword by settingsStore.connectionPassword.collectAsStateWithLifecycle(initialValue = "")
    val savedManualPortsEnabled by settingsStore.manualPortsEnabled.collectAsStateWithLifecycle(initialValue = false)
    val savedServerDtlsPort by settingsStore.serverDtlsPort.collectAsStateWithLifecycle(initialValue = 56000)
    val savedServerWgPort by settingsStore.serverWgPort.collectAsStateWithLifecycle(initialValue = 56001)
    val savedServerDirectPort by settingsStore.serverDirectPort.collectAsStateWithLifecycle(initialValue = 56002)
    val savedServerRawPort by settingsStore.serverRawPort.collectAsStateWithLifecycle(initialValue = 56003)
    val savedTransportMode by settingsStore.transportMode.collectAsStateWithLifecycle(initialValue = TransportMode.NORMAL)
    val savedListenPort by settingsStore.listenPort.collectAsStateWithLifecycle(initialValue = 9000)

    val tunnelRunning by TunnelManager.running.collectAsStateWithLifecycle()
    val isConnecting by TunnelManager.isConnecting.collectAsStateWithLifecycle()
    val isReconnecting by TunnelManager.isReconnecting.collectAsStateWithLifecycle()
    val connectedSinceMs by TunnelManager.connectedSinceMs.collectAsStateWithLifecycle()
    val tunnelStats by TunnelManager.stats.collectAsStateWithLifecycle()
    val activeWorkers by TunnelManager.activeWorkers.collectAsStateWithLifecycle()
    val connectionProgressState by ConnectionProgressManager.state.collectAsStateWithLifecycle()
    val serviceAttemptStartedAt by TunnelManager.connectionAttemptStartedAt.collectAsStateWithLifecycle()
    val autoSwitchToLogs by settingsStore.autoSwitchToLogs.collectAsStateWithLifecycle(initialValue = true)
    val stopOnWifi by settingsStore.stopOnWifi.collectAsStateWithLifecycle(initialValue = false)
    val showSpeedGraph by settingsStore.showSpeedGraph.collectAsStateWithLifecycle(initialValue = true)
    val detailedLogs by settingsStore.detailedLogs.collectAsStateWithLifecycle(initialValue = false)
    val updateCheckIntervalHours by settingsStore.updateCheckIntervalHours.collectAsStateWithLifecycle(
        initialValue = com.wdtt.client.DEFAULT_UPDATE_CHECK_INTERVAL_HOURS
    )
    val pushEnabled by settingsStore.pushEnabled.collectAsStateWithLifecycle(initialValue = true)
	val pushSubscriptionUpdates by settingsStore.pushSubscriptionUpdates.collectAsStateWithLifecycle(initialValue = true)
    val pushSubscriptionReminders by settingsStore.pushSubscriptionReminders.collectAsStateWithLifecycle(initialValue = true)
    val pushUpdates by settingsStore.pushUpdates.collectAsStateWithLifecycle(initialValue = true)
    val pushSecurity by settingsStore.pushSecurity.collectAsStateWithLifecycle(initialValue = true)
    val pushPromotions by settingsStore.pushPromotions.collectAsStateWithLifecycle(initialValue = false)

    val currentProfileId by settingsStore.currentProfileId.collectAsStateWithLifecycle(initialValue = "")
    val currentProfileName by settingsStore.currentProfileName.collectAsStateWithLifecycle(initialValue = "")
    val savedPeer by settingsStore.peer.collectAsStateWithLifecycle(initialValue = "")
    val savedWorkers by settingsStore.workersPerHash.collectAsStateWithLifecycle(initialValue = 18)

    val profilesStore = remember { com.wdtt.client.ProfilesStore(context) }
    val profiles by profilesStore.profiles.collectAsStateWithLifecycle(initialValue = emptyList())

    val tunnelBusy by TunnelManager.enabled.collectAsStateWithLifecycle()

    val cooldownSeconds by TunnelManager.cooldownSeconds.collectAsStateWithLifecycle()
    var wasRunning by remember { mutableStateOf(false) }

    LaunchedEffect(tunnelRunning) {
        if (wasRunning && !tunnelRunning) {
            TunnelManager.startCooldown(5)
        }
        wasRunning = tunnelRunning
    }

    var peerInput by rememberSaveable { mutableStateOf("") }
    var workersInput by rememberSaveable { mutableFloatStateOf(18f) }
    var showLocalHashesDialog by rememberSaveable { mutableStateOf(false) }
    var autoCaptchaEnabled by rememberSaveable { mutableStateOf(true) }
    var useWVCaptcha by rememberSaveable { mutableStateOf(false) }
    var isManualMode by rememberSaveable { mutableStateOf(true) }
    var wbvManualMode by rememberSaveable { mutableStateOf(true) }
    var vkAccountAuth by rememberSaveable { mutableStateOf(false) }
    var vkAuthBusy by remember { mutableStateOf(false) }
    var vkLoggedIn by remember { mutableStateOf(false) }
    var vkAccount by remember { mutableStateOf<VkAccount?>(null) }
    var manualPortsEnabled by rememberSaveable { mutableStateOf(false) }
    var serverDtlsPortInput by rememberSaveable { mutableStateOf("56000") }
    var serverWgPortInput by rememberSaveable { mutableStateOf("56001") }
    var serverDirectPortInput by rememberSaveable { mutableStateOf("56002") }
    var serverRawPortInput by rememberSaveable { mutableStateOf("56003") }
    var transportMode by rememberSaveable { mutableStateOf(TransportMode.NORMAL) }
    var showAppSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var showGeneralSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var generalSettingsPage by rememberSaveable { mutableStateOf(SettingsPage.GENERAL) }
    var isAdminMode by rememberSaveable { mutableStateOf(false) }
    var adminServerEndpoint by remember { mutableStateOf<String?>(null) }
    var serverListsPage by remember { mutableStateOf<ServerListsPage?>(null) }
    var showPinDialog by rememberSaveable { mutableStateOf(false) }
    var versionClickCount by rememberSaveable { mutableIntStateOf(0) }
    var aboutClickCount by remember { mutableIntStateOf(0) }
    var showRolePickerDialog by remember { mutableStateOf(false) }
    var showSecretsDialog by rememberSaveable { mutableStateOf(false) }
    var showTransportModeDialog by rememberSaveable { mutableStateOf(false) }
    val openAppSettingsRequest by TunnelManager.openAppSettingsRequest.collectAsStateWithLifecycle()
    val openSecretsRequest by TunnelManager.openSecretsRequest.collectAsStateWithLifecycle()
    var lastHandledOpenSettings by rememberSaveable { mutableLongStateOf(0L) }
    var lastHandledOpenSecrets by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(openAppSettingsRequest) {
        if (openAppSettingsRequest > 0L && openAppSettingsRequest != lastHandledOpenSettings) {
            lastHandledOpenSettings = openAppSettingsRequest
            showAppSettingsDialog = true
        }
    }
    LaunchedEffect(openSecretsRequest) {
        if (openSecretsRequest > 0L && openSecretsRequest != lastHandledOpenSecrets) {
            lastHandledOpenSecrets = openSecretsRequest
            showSecretsDialog = true
        }
    }

    val activeHashesRaw by settingsStore.vkHashes.collectAsStateWithLifecycle(initialValue = "")
    val localHashesRaw by settingsStore.localVkHashes.collectAsStateWithLifecycle(initialValue = "")
    val serverVkHashesCache by settingsStore.serverVkHashesCache.collectAsStateWithLifecycle(initialValue = "")
    val vkHashSource by settingsStore.vkHashSource.collectAsStateWithLifecycle(initialValue = SettingsStore.DEFAULT_CALL_SOURCE)
    val vkTeamsCreds by settingsStore.vkTeamsCreds.collectAsStateWithLifecycle(initialValue = true)
    val vkWorkerAccounts by settingsStore.vkWorkerAccounts.collectAsStateWithLifecycle(initialValue = false)
    val useVkAccountForTunnel = !vkTeamsCreds && vkAccountAuth
    LaunchedEffect(vkLoggedIn, useVkAccountForTunnel) {
        vkAccount = if (vkLoggedIn && useVkAccountForTunnel) VkAccountInfo.current(context) else null
    }
    val localUniqueHashes = remember(localHashesRaw) {
        localHashesRaw.split(Regex("[,\\s\\n]+"))
            .filter { it.isNotBlank() && it.length >= 16 }
            .distinct()
    }
    val localFilledHashCount = localUniqueHashes.size
    val combinedLocalHashes = localUniqueHashes.joinToString(",")
    val sourceHashesForWorkerLimit = remember(vkHashSource, localHashesRaw, serverVkHashesCache, activeHashesRaw) {
        if (vkHashSource == SettingsStore.VK_HASH_SOURCE_LOCAL) {
            localHashesRaw
        } else {
            serverVkHashesCache.ifBlank { activeHashesRaw }
        }
    }
    val sourceUniqueHashes = remember(sourceHashesForWorkerLimit) {
        sourceHashesForWorkerLimit.split(Regex("[,\\s\\n]+"))
            .filter { it.isNotBlank() && it.length >= 16 }
            .distinct()
    }
    val dynamicMaxWorkers = when {
        vkTeamsCreds -> SettingsStore.TEAMS_MAX_WORKERS
        useVkAccountForTunnel -> SettingsStore.VK_ACCOUNT_MAX_WORKERS
        else -> SettingsStore.maxAnonymousWorkers(sourceUniqueHashes.size)
    }.toFloat()

    val vkAnonPath by settingsStore.vkAnonPath.collectAsStateWithLifecycle(initialValue = "vkcalls")
    val goDnsPreset by settingsStore.goDnsPreset.collectAsStateWithLifecycle(initialValue = "yandex")
    val goDnsCustomStored by settingsStore.goDnsCustom.collectAsStateWithLifecycle(initialValue = "")
    val goDnsDohCustomStored by settingsStore.goDnsDohCustom.collectAsStateWithLifecycle(initialValue = "")
    val obfsMode by settingsStore.obfsMode.collectAsStateWithLifecycle(initialValue = "audio")
    val interfaceRole by settingsStore.interfaceRole.collectAsStateWithLifecycle(initialValue = "admin")
    var goDnsCustomInput by rememberSaveable { mutableStateOf("") }
    var goDnsDohCustomInput by rememberSaveable { mutableStateOf("") }
    val useVKCallsAuth = !vkAnonPath.equals("legacy", ignoreCase = true)
    var portInput by rememberSaveable { mutableStateOf("9000") }
    var sniInput by rememberSaveable { mutableStateOf("") }
    var showWelcomeDialog by rememberSaveable {
        mutableStateOf(false)
    }


    val currentWorkers = if (useVkAccountForTunnel) {
        workersInput.coerceIn(1f, dynamicMaxWorkers)
    } else {
        workersInput.coerceIn(WORKERS_PER_GROUP.toFloat(), dynamicMaxWorkers)
    }

    val localHashErrors = remember(localHashesRaw) {
        buildList {
            val parts = localHashesRaw.split(Regex("[,\\s\\n]+")).filter { it.isNotEmpty() }
            parts.forEachIndexed { i, h ->
                if (h.isNotBlank() && h.length < 16) add("Хеш ${i + 1} — короткий")
            }
            val filled = parts.filter { it.isNotBlank() && it.length >= 16 }
            if (filled.size != filled.distinct().size) add("Есть дубликаты хешей")
        }
    }
    val hasLocalHashErrors = localHashErrors.isNotEmpty()

    var initialized by remember { mutableStateOf(false) }

    fun normalizeHashes(vararg hashes: String): String {
        return hashes
            .map { stripVkUrlStatic(it) }
            .filter { it.isNotBlank() && it.length >= 16 }
            .distinct()
            .joinToString(",")
    }

    LaunchedEffect(Unit) {
        val peer = settingsStore.peer.first()
        val hashes = settingsStore.vkHashes.first()
        val hashSource = settingsStore.vkHashSource.first()
        val localHashes = settingsStore.localVkHashes.first()
        val serverHashes = settingsStore.serverVkHashesCache.first()
        val workers = settingsStore.workersPerHash.first()
        val port = settingsStore.listenPort.first()
        val manualPorts = settingsStore.manualPortsEnabled.first()
        val serverDtlsPort = settingsStore.serverDtlsPort.first()
        val serverWgPort = settingsStore.serverWgPort.first()
        val serverDirectPort = settingsStore.serverDirectPort.first()
        val currentTransportMode = settingsStore.transportMode.first()
        val sni = settingsStore.sni.first()
        val captchaMode = settingsStore.captchaMode.first()
        val captchaMethod = settingsStore.captchaSolveMethod.first()
        val wbvCaptchaMethod = settingsStore.captchaWbvSolveMethod.first()
        val vkAuthMode = settingsStore.vkAuthMode.first()

        val embeddedPort = PeerAddress.port(peer)
        peerInput = PeerAddress.host(peer)
        val workerLimitHashes = if (hashSource == SettingsStore.VK_HASH_SOURCE_LOCAL) {
            localHashes
        } else {
            serverHashes.ifBlank { hashes }
        }
        val initialHashesList = workerLimitHashes.split(Regex("[,\\s\\n]+"))
            .filter { it.isNotBlank() && it.length >= 16 }
            .distinct()
        val teamsAtStart = settingsStore.vkTeamsCreds.first()
        workersInput = when {
            teamsAtStart -> SettingsStore.teamsWorkers(workers).toFloat()
            vkAuthMode == "account" -> workers.coerceIn(1, SettingsStore.VK_ACCOUNT_MAX_WORKERS).toFloat()
            else -> roundToGroup(workers.toFloat(), SettingsStore.maxAnonymousWorkers(initialHashesList.size).toFloat())
        }
        portInput = port.toString()
        manualPortsEnabled = manualPorts
        serverDtlsPortInput = (embeddedPort ?: serverDtlsPort).toString()
        serverWgPortInput = serverWgPort.toString()
        serverDirectPortInput = serverDirectPort.toString()
        transportMode = currentTransportMode
        if (embeddedPort != null && PeerAddress.hasExplicitPort(peer)) {
            if (embeddedPort != 56000) {
                settingsStore.saveManualPortsEnabled(true)
                manualPortsEnabled = true
            }
            settingsStore.savePorts(embeddedPort, serverWgPort, serverDirectPort, if (manualPortsEnabled) serverRawPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56003 else 56003, port)
            settingsStore.save(
                PeerAddress.host(peer), hashes, "",
                workers, "udp", port, sni, false, transportMode = currentTransportMode
            )
        }
        sniInput = sni
        autoCaptchaEnabled = captchaMode == "auto"
        useWVCaptcha = captchaMode != "rjs"
        wbvManualMode = wbvCaptchaMethod != "auto"
        isManualMode = if (captchaMode == "wv") wbvManualMode else captchaMethod != "auto"
        vkAccountAuth = !vkAuthMode.equals("anonymous", ignoreCase = true)
        goDnsCustomInput = settingsStore.goDnsCustom.first()
        goDnsDohCustomInput = settingsStore.goDnsDohCustom.first().ifBlank {
            val legacy = settingsStore.goDnsCustom.first()
            if (legacy.startsWith("https://", ignoreCase = true)) legacy else ""
        }

        initialized = true
        vkLoggedIn = VkAuthWebViewManager.hasVkSessionCookie()
    }

    LaunchedEffect(goDnsCustomStored) {
        if (goDnsCustomInput != goDnsCustomStored) {
            goDnsCustomInput = goDnsCustomStored
        }
    }

    LaunchedEffect(goDnsDohCustomStored) {
        if (goDnsDohCustomInput != goDnsDohCustomStored) {
            goDnsDohCustomInput = goDnsDohCustomStored
        }
    }

    LaunchedEffect(currentProfileId, savedPeer, savedWorkers, savedListenPort, useVkAccountForTunnel, dynamicMaxWorkers) {
        if (currentProfileId.isBlank()) return@LaunchedEffect
        if (savedPeer.isNotBlank()) {
            peerInput = PeerAddress.host(savedPeer)
            PeerAddress.port(savedPeer)?.let { embedded ->
                if (savedTransportMode.isDirect()) {
                    serverDirectPortInput = embedded.toString()
                } else {
                    serverDtlsPortInput = embedded.toString()
                }
            }
        }
        portInput = savedListenPort.toString()
        workersInput = roundToGroup(savedWorkers.toFloat(), dynamicMaxWorkers, useVkAccountForTunnel)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vkLoggedIn = VkAuthWebViewManager.hasVkSessionCookie()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(vkAuthBusy) {
        if (!vkAuthBusy) {
            vkLoggedIn = VkAuthWebViewManager.hasVkSessionCookie()
        }
    }

    LaunchedEffect(vkAccountAuth) {
        if (vkAccountAuth) {
            vkLoggedIn = VkAuthWebViewManager.hasVkSessionCookie()
        }
    }

    LaunchedEffect(savedManualPortsEnabled) {
        manualPortsEnabled = savedManualPortsEnabled
    }

    LaunchedEffect(savedServerDtlsPort) {
        serverDtlsPortInput = savedServerDtlsPort.toString()
    }

    LaunchedEffect(savedServerWgPort) {
        serverWgPortInput = savedServerWgPort.toString()
    }

    LaunchedEffect(savedServerDirectPort) {
        serverDirectPortInput = savedServerDirectPort.toString()
    }

    LaunchedEffect(savedServerRawPort) {
        serverRawPortInput = savedServerRawPort.toString()
    }

    LaunchedEffect(savedTransportMode) {
        transportMode = savedTransportMode
    }

    LaunchedEffect(savedListenPort) {
        portInput = savedListenPort.toString()
    }

    LaunchedEffect(aboutClickCount) {
        if (aboutClickCount > 0) {
            delay(3000)
            aboutClickCount = 0
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            aboutClickCount = 0
            showRolePickerDialog = false
        }
    }

    if (!initialized) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    var saveJob by remember { mutableStateOf<Job?>(null) }

    fun activeHashesForPersistence(localOverride: String? = null): String {
        return if (vkHashSource == SettingsStore.VK_HASH_SOURCE_LOCAL) {
            SettingsStore.normalizeVkHashes(localOverride ?: combinedLocalHashes)
        } else {
            SettingsStore.normalizeVkHashes(
                localOverride ?: serverVkHashesCache.ifBlank { activeHashesRaw }
            )
        }
    }

    fun saveTunnelSettingsNow(activeHashesOverride: String? = null, onSaved: (() -> Unit)? = null) {
        saveJob?.cancel()
        scope.launch {
            val savedLocalPort = if (manualPortsEnabled) portInput.toIntOrNull()?.coerceIn(1, 65535) ?: 9000 else 9000
            val savedDirectPort = if (manualPortsEnabled) serverDirectPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56002 else 56002
            val hashes = activeHashesForPersistence(activeHashesOverride)
            val hashesList = hashes.split(Regex("[,\\s\\n]+")).filter { it.isNotBlank() && it.length >= 16 }.distinct()
            val hashesCount = hashesList.size.coerceAtLeast(1)
            val maxW = if (useVkAccountForTunnel) {
                SettingsStore.VK_ACCOUNT_MAX_WORKERS
            } else if (vkTeamsCreds) {
                SettingsStore.TEAMS_MAX_WORKERS
            } else {
                SettingsStore.maxAnonymousWorkers(hashesCount)
            }
            val finalWorkers = if (useVkAccountForTunnel) {
                workersInput.toInt().coerceIn(1, maxW)
            } else {
                workersInput.toInt().coerceIn(9, maxW)
            }
            val host = PeerAddress.host(peerInput.trim())
            settingsStore.save(
                host, hashes, "",
                finalWorkers, "udp", savedLocalPort, sniInput, false, transportMode = transportMode
            )
            settingsStore.saveTransportMode(transportMode)
            settingsStore.savePorts(
                serverDtlsPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56000,
                serverWgPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56001,
                savedDirectPort,
                if (manualPortsEnabled) serverRawPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56003 else 56003,
                savedLocalPort
            )
            onSaved?.invoke()
        }
    }

    fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(300)
            val savedLocalPort = if (manualPortsEnabled) portInput.toIntOrNull()?.coerceIn(1, 65535) ?: 9000 else 9000
            val savedDirectPort = if (manualPortsEnabled) serverDirectPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56002 else 56002
            val hashes = activeHashesForPersistence()
            val hashesList = hashes.split(Regex("[,\\s\\n]+")).filter { it.isNotBlank() && it.length >= 16 }.distinct()
            val hashesCount = hashesList.size.coerceAtLeast(1)
            val maxW = if (useVkAccountForTunnel) {
                SettingsStore.VK_ACCOUNT_MAX_WORKERS
            } else if (vkTeamsCreds) {
                SettingsStore.TEAMS_MAX_WORKERS
            } else {
                SettingsStore.maxAnonymousWorkers(hashesCount)
            }
            val finalWorkers = if (useVkAccountForTunnel) {
                workersInput.toInt().coerceIn(1, maxW)
            } else {
                workersInput.toInt().coerceIn(9, maxW)
            }
            val host = PeerAddress.host(peerInput.trim())
            settingsStore.save(
                host, hashes, "",
                finalWorkers, "udp", savedLocalPort, sniInput, false, transportMode = transportMode
            )
            settingsStore.saveTransportMode(transportMode)
            settingsStore.savePorts(
                serverDtlsPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56000,
                serverWgPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56001,
                savedDirectPort,
                if (manualPortsEnabled) serverRawPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56003 else 56003,
                savedLocalPort
            )
        }
    }

    val scrollState = rememberScrollState()

    val speedHistory = remember { mutableStateListOf<Float>() }
    var currentSpeedKbps by remember { mutableFloatStateOf(0f) }
    var lastTraffic by remember { mutableDoubleStateOf(-1.0) }
    var lastTime by remember { mutableLongStateOf(0L) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(tunnelRunning, connectedSinceMs) {
        if (!tunnelRunning || connectedSinceMs <= 0L) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000)
        }
    }

    val uptimeText = if (tunnelRunning && connectedSinceMs > 0L) {
        TunnelManager.formatUptime(nowMs - connectedSinceMs)
    } else {
        null
    }
    val trafficSummaryText = remember(tunnelStats) {
        parseTrafficMb(tunnelStats)?.let { String.format("%.2f МБ", it) } ?: "0.00 МБ"
    }

    LaunchedEffect(tunnelRunning) {
        if (tunnelRunning) {
            speedHistory.clear()
            repeat(30) { speedHistory.add(0f) }
            lastTraffic = -1.0
            lastTime = System.currentTimeMillis()
            currentSpeedKbps = 0f

            while (true) {
                delay(1000)
                val now = System.currentTimeMillis()
                val statsText = TunnelManager.stats.value
                val currentTraffic = parseTrafficMb(statsText)

                if (currentTraffic != null) {
                    if (lastTraffic >= 0.0) {
                        val deltaTrafficMb = currentTraffic - lastTraffic
                        if (deltaTrafficMb > 0.0) {
                            val deltaTimeSec = (now - lastTime) / 1000.0
                            if (deltaTimeSec > 0) {
                                val rawSpeed = ((deltaTrafficMb * 1024.0) / deltaTimeSec).toFloat()
                                currentSpeedKbps = rawSpeed
                                lastTraffic = currentTraffic
                                lastTime = now
                            }
                        } else {
                            if (now - lastTime > 3800) {
                                currentSpeedKbps = 0f
                            }
                        }
                    } else {
                        lastTraffic = currentTraffic
                        lastTime = now
                    }
                }

                var speedPoint = currentSpeedKbps
                if (speedPoint > 2f) {
                    val oscillation = (Math.random() * 0.12 - 0.06).toFloat()
                    speedPoint = (speedPoint + speedPoint * oscillation).coerceAtLeast(0f)
                }
                if (speedHistory.size >= 30) speedHistory.removeAt(0)
                speedHistory.add(speedPoint)
            }
        } else {
            currentSpeedKbps = 0f
            speedHistory.clear()
        }
    }

    val isPeerValid = peerInput.isNotBlank()
    val relaySettingsValid = when {
        vkTeamsCreds -> true
        vkHashSource == SettingsStore.VK_HASH_SOURCE_LOCAL -> combinedLocalHashes.isNotBlank() && !hasLocalHashErrors
        else -> true
    }
    val isValid = isPeerValid && relaySettingsValid && savedConnectionPassword.isNotBlank()
    val effectiveServerDtlsPort = if (manualPortsEnabled) serverDtlsPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56000 else 56000
    val effectiveServerWgPort = if (manualPortsEnabled) serverWgPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56001 else 56001
    val effectiveServerDirectPort = if (manualPortsEnabled) serverDirectPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56002 else 56002
    val effectiveLocalPort = if (manualPortsEnabled) portInput.toIntOrNull()?.coerceIn(1, 65535) ?: 9000 else 9000
    var pendingStartAfterVpnPermission by rememberSaveable { mutableStateOf(false) }
    var vpnPermissionInFlight by rememberSaveable { mutableStateOf(false) }
    var localAttemptStartedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var preparationJob by remember { mutableStateOf<Job?>(null) }
    val preparingConnection = preparationJob?.isActive == true
    val attemptStartedAt = if (pendingStartAfterVpnPermission || preparingConnection) {
        localAttemptStartedAt
    } else {
        serviceAttemptStartedAt
    }

    fun startTunnelService() {
        if (preparationJob?.isActive == true || TunnelManager.enabled.value || TunnelManager.isConnecting.value) return
        val startedAt = localAttemptStartedAt ?: return
        val effectiveCaptchaMode = if (autoCaptchaEnabled) "auto" else if (useWVCaptcha) "wv" else "rjs"
        val effectiveCaptchaSolveMethod = if (!autoCaptchaEnabled && effectiveCaptchaMode == "wv" && isManualMode) "manual" else "auto"
        val host = PeerAddress.host(peerInput.trim())
        if (transportMode.isDirect() && (
            effectiveServerDirectPort == effectiveServerDtlsPort ||
                effectiveServerDirectPort == effectiveServerWgPort
            )
        ) {
            localAttemptStartedAt = null
            ConnectionProgressManager.failCurrent("Порт Direct должен отличаться от портов DTLS и WireGuard")
            return
        }
        val peerPort = when {
            transportMode.isRawTun() -> if (manualPortsEnabled) serverRawPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56003 else 56003
            transportMode.isDirect() -> effectiveServerDirectPort
            else -> effectiveServerDtlsPort
        }
        val peerForTunnel = PeerAddress.ensurePort(host, peerPort)
        saveJob?.cancel()
        preparationJob = scope.launch {
            try {
                val teamsForStart = settingsStore.vkTeamsCreds.first()
                val effectiveVkAnonPath = SettingsStore.resolveVkAnonPath(context)
                val resolvedHashes = if (teamsForStart) null else VkHashSourceResolver.resolveForConnection(
                    context = context,
                    settingsStore = settingsStore,
                    // /api/vkhashes is served by the HTTP control API on the
                    // DTLS/control port, never by the transport-specific RAW port.
                    // peerForTunnel is intentionally used only for the Go client.
                    peer = host,
                )
                val finalHashes = resolvedHashes?.hashes.orEmpty()
                val useVkAccount = !teamsForStart && vkAccountAuth
                if (resolvedHashes != null && finalHashes.isBlank()) {
                    val message = if (resolvedHashes.source == SettingsStore.VK_HASH_SOURCE_SERVER) {
                        android.util.Log.e(
                            "VKHASH",
                            "UI connect aborted: resolved server VK hashes are blank, peer=$peerForTunnel, source=${resolvedHashes.source}"
                        )
                        resolvedHashes.errorMessage ?: "Не удалось получить серверные VK hash"
                    } else {
                        resolvedHashes.errorMessage ?: "Локальные VK hash не заданы"
                    }
                    ensureActive()
                    ConnectionProgressManager.failCurrent(message)
                    return@launch
                }
                val hashesList = finalHashes.split(Regex("[,\\s\\n]+")).filter { it.isNotBlank() && it.length >= 16 }.distinct()
                val hashesCount = hashesList.size.coerceAtLeast(1)
                val maxW = when {
                    teamsForStart -> SettingsStore.TEAMS_MAX_WORKERS
                    useVkAccount -> SettingsStore.VK_ACCOUNT_MAX_WORKERS
                    else -> SettingsStore.maxAnonymousWorkers(hashesCount)
                }
                val finalWorkers = if (teamsForStart) {
                    SettingsStore.teamsWorkers(workersInput.toInt())
                } else if (useVkAccount) {
                    workersInput.toInt().coerceIn(1, maxW)
                } else {
                    workersInput.toInt().coerceIn(9, maxW)
                }

                settingsStore.save(
                    host,
                    if (teamsForStart) settingsStore.vkHashes.first() else finalHashes,
                    "",
                    finalWorkers,
                    "udp",
                    effectiveLocalPort,
                    sniInput,
                    false,
                    transportMode = transportMode
                )
                settingsStore.saveTransportMode(transportMode)
                settingsStore.savePorts(
                    effectiveServerDtlsPort,
                    effectiveServerWgPort,
                    effectiveServerDirectPort,
                    if (manualPortsEnabled) serverRawPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 56003 else 56003,
                    effectiveLocalPort
                )
                android.util.Log.d("VKHASH", "settingsStore.save OK")

                settingsStore.saveCaptchaMode(effectiveCaptchaMode)
                settingsStore.saveCaptchaSolveMethod(effectiveCaptchaSolveMethod)
                settingsStore.saveVkAnonPath(effectiveVkAnonPath)

                val effectiveGoDns = try {
                    settingsStore.resolveGoDnsArg()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("VKHASH", "resolveGoDnsArg failed", e)
                    ""
                }

                android.util.Log.d("VKHASH", "resolveGoDnsArg OK")


                val intent = Intent(context, TunnelService::class.java).apply {
                    action = "START"
                    putExtra("peer", peerForTunnel)
                    if (resolvedHashes != null) {
                        putExtra("vk_hashes", finalHashes)
                        putExtra("vk_hash_source", resolvedHashes.source)
                        putExtra("server_hash_fallback_cache", resolvedHashes.serverCacheFallbackHashes)
                        putExtra("server_hashes_fresh_from_api", resolvedHashes.serverHashesFetchedFreshFromApi)
                        putExtra("server_hashes_used_cache", resolvedHashes.usedServerCache)
                    }
                    putExtra("secondary_vk_hash", "")
                    putExtra("workers_per_hash", finalWorkers)
                    putExtra("port", effectiveLocalPort)
                    putExtra("sni", sniInput)
                    putExtra("connection_password", savedConnectionPassword)
                    putExtra("captcha_mode", effectiveCaptchaMode)
                    putExtra("captcha_solve_method", effectiveCaptchaSolveMethod)
                    putExtra("vk_auth_mode", if (teamsForStart) SettingsStore.VK_AUTH_TEAMS else if (useVkAccount) "account" else "anonymous")
                    putExtra("vk_anon_path", effectiveVkAnonPath)
                    putExtra("go_dns_arg", effectiveGoDns)
                    putExtra("obfs_mode", obfsMode)
                    putExtra("transport_mode", transportMode.toPersistedValue())
                }
                ensureActive()
                if (localAttemptStartedAt != startedAt) return@launch
                TunnelManager.beginConnecting(startedAtMs = startedAt)
                context.startForegroundService(intent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("VKHASH", "Не удалось запустить туннель", e)
                if (localAttemptStartedAt == startedAt) {
                    if (TunnelManager.enabled.value) TunnelManager.stop(force = true)
                    ConnectionProgressManager.failCurrent("Не удалось запустить подключение")
                }
            } finally {
                if (localAttemptStartedAt == startedAt) {
                    preparationJob = null
                    localAttemptStartedAt = null
                }
            }
        }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        vpnPermissionInFlight = false
        if (pendingStartAfterVpnPermission) {
            pendingStartAfterVpnPermission = false
            if (VpnService.prepare(context) == null) {
                startTunnelService()
            } else {
                localAttemptStartedAt = null
                ConnectionProgressManager.failCurrent("VPN-разрешение не выдано")
            }
        }
    }

    fun requestVpnAndStart() {
        if (vpnPermissionInFlight || preparationJob?.isActive == true || TunnelManager.enabled.value) return
        ConnectionProgressManager.resetToWaiting()
        localAttemptStartedAt = SystemClock.elapsedRealtime()
        (context as? com.wdtt.client.MainActivity)?.requestNotificationPermissionIfNeeded()
        val vpnIntent = VpnService.prepare(context)
        if (vpnIntent != null) {
            pendingStartAfterVpnPermission = true
            vpnPermissionInFlight = true
            try {
                vpnPermissionLauncher.launch(vpnIntent)
            } catch (e: Exception) {
                pendingStartAfterVpnPermission = false
                vpnPermissionInFlight = false
                localAttemptStartedAt = null
                ConnectionProgressManager.failCurrent("Не удалось запросить разрешение VPN")
            }
        } else {
            startTunnelService()
        }
    }

    fun cancelPendingConnection(startedAt: Long) {
        if (startedAt != (localAttemptStartedAt ?: TunnelManager.connectionAttemptStartedAt.value) ||
            connectionCancelRemainingMs(startedAt, SystemClock.elapsedRealtime()) > 0L ||
            TunnelManager.running.value ||
            ConnectionProgressManager.state.value.lifecycle == ConnectionLifecycle.ERROR
        ) return

        ConnectionProgressManager.markDisconnecting(showWhileIdle = true)
        pendingStartAfterVpnPermission = false
        localAttemptStartedAt = null
        preparationJob?.cancel()
        preparationJob = null
        if (TunnelManager.enabled.value) {
            TunnelControl.stop(context)
        }
    }

    @Composable
    fun GeneralBehaviorSettingsSection() {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Поведение",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        "Логи при подключении",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Переключаться на вкладку «Логи» при запуске туннеля",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HopletSwitch(
                    checked = autoSwitchToLogs,
                    onCheckedChange = { enabled ->
                        scope.launch { settingsStore.saveAutoSwitchToLogs(enabled) }
                    }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        "Отключать на Wi-Fi",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Автоматически отключать туннель при подключении к Wi-Fi (удобно для обхода БС только в мобильной сети)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HopletSwitch(
                    checked = stopOnWifi,
                    onCheckedChange = { enabled ->
                        scope.launch { settingsStore.saveStopOnWifi(enabled) }
                    }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        "График скорости",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Отображать график скорости на вкладке туннеля при активном соединении",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HopletSwitch(
                    checked = showSpeedGraph,
                    onCheckedChange = { enabled ->
                        scope.launch { settingsStore.saveShowSpeedGraph(enabled) }
                    }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        "Подробные логи",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Записывать больше диагностической информации (замедляет работу)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HopletSwitch(
                    checked = detailedLogs,
                    onCheckedChange = { enabled ->
                        scope.launch { settingsStore.saveDetailedLogs(enabled) }
                    }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        "Проверять обновления",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Автоматически проверять наличие обновлений при открытии приложения",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HopletSwitch(
                    checked = updateCheckIntervalHours != com.wdtt.client.UPDATE_CHECK_NEVER,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            val newInterval = if (enabled) {
                                com.wdtt.client.DEFAULT_UPDATE_CHECK_INTERVAL_HOURS
                            } else {
                                com.wdtt.client.UPDATE_CHECK_NEVER
                            }
                            settingsStore.saveUpdateCheckIntervalHours(newInterval)
                        }
                    }
                )
            }

            val notificationsEnabled = NotificationHelper.areNotificationsEnabled(context)
            Text("Уведомления", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Тут вы можете настроить какие уведомления получать",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
                //Text("Push-уведомления", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
			fun persistPush(enabled: Boolean = pushEnabled, subscriptionUpdates: Boolean = pushSubscriptionUpdates, reminders: Boolean = pushSubscriptionReminders, updates: Boolean = pushUpdates, security: Boolean = pushSecurity, promotions: Boolean = pushPromotions) {
                scope.launch {
					settingsStore.savePushPreferences(enabled, subscriptionUpdates, reminders, updates, security, promotions)
					com.wdtt.client.PushRegistrationClient.updatePreferences(context, enabled, subscriptionUpdates, reminders, updates, security, promotions)
                }
            }
            @Composable
            fun PushPreferenceRow(label: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    HopletSwitch(checked = checked, onCheckedChange = onChanged)
                }
            }
            PushPreferenceRow("Push-уведомления", pushEnabled) { persistPush(enabled = it) }
			PushPreferenceRow("Обновления подписки", pushSubscriptionUpdates) { persistPush(subscriptionUpdates = it) }
            PushPreferenceRow("Напоминания о подписке", pushSubscriptionReminders) { persistPush(reminders = it) }
            PushPreferenceRow("Обновления", pushUpdates) { persistPush(updates = it) }
            PushPreferenceRow("Безопасность", pushSecurity) { persistPush(security = it) }
            PushPreferenceRow("Акции", pushPromotions) { persistPush(promotions = it) }
            if (!notificationsEnabled) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Уведомления отключены",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            "Без них не видно статус туннеля, капчу и вход VK. На Xiaomi/Samsung включите уведомления для Hoplet вручную.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        OutlinedButton(
                            onClick = {
                                (context as? com.wdtt.client.MainActivity)?.let { activity ->
                                    if (Build.VERSION.SDK_INT >= 33 &&
                                        !NotificationHelper.hasPostNotificationsPermission(context)
                                    ) {
                                        activity.requestNotificationPermissionIfNeeded()
                                    } else {
                                        activity.openNotificationSettings()
                                    }
                                } ?: NotificationHelper.openAppNotificationSettings(context)
                            },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Включить уведомления")
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun VkHashSourceSettingsSection() {
        val local = vkHashSource == SettingsStore.VK_HASH_SOURCE_LOCAL
        val count = if (local) localUniqueHashes.size else serverVkHashesCache
            .split(',').count { it.isNotBlank() }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            InvitationSourcePicker(
                local = local,
                enabled = !tunnelBusy,
                onChange = { useLocal ->
                    scope.launch {
                        settingsStore.saveCallSource(
                            if (useLocal) SettingsStore.VK_HASH_SOURCE_LOCAL
                            else SettingsStore.VK_HASH_SOURCE_SERVER
                        )
                    }
                },
            )
            Text(
                if (local) "Локальных хешей: $count"
                else if (count > 0) "Сохранено с сервера: $count"
                else "Список загружается с сервера при подключении",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (local) {
                OutlinedButton(
                    onClick = { showLocalHashesDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Локальные хеши")
                }
            }
        }
    }

    @Composable
    fun CallProviderPicker() {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("VK Teams")
            Switch(
                checked = vkTeamsCreds,
                enabled = !tunnelBusy,
                onCheckedChange = { enabled -> scope.launch { settingsStore.saveVkTeamsCreds(enabled) } },
            )
        }
    }

    @Composable
    fun VkConnectionSettingsSection() {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Вход через аккаунт VK",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Если анонимный режим не работает — включите и войдите в свой аккаунт VK. Подключение стабильнее.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HopletSwitch(
                    checked = vkAccountAuth,
                    enabled = !tunnelBusy && !vkAuthBusy,
                    onCheckedChange = { enabled ->
                        vkAccountAuth = enabled
                        scope.launch {
                            settingsStore.saveVkAuthMode(if (enabled) "account" else "anonymous")
                        }
                    }
                )
            }

            if (vkAccountAuth) {
                VkWorkerAccountsSettings(settingsStore, enabled = !tunnelBusy && !vkAuthBusy)
            }
            if (vkAccountAuth && !vkWorkerAccounts) {
                Button(
                    onClick = {
                        scope.launch {
                            vkAuthBusy = true
                            try {
                                val result = VkAuthWebViewManager.loginOnly(context)
                                result.onSuccess {
                                    vkLoggedIn = true
                                    Toast.makeText(
                                        context,
                                        vkAccount?.let { "${it.name.ifBlank { "VK" }} · id${it.id}" } ?: "Вход в VK выполнен",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }.onFailure {
                                    vkLoggedIn = VkAuthWebViewManager.hasVkSessionCookie()
                                    Toast.makeText(
                                        context,
                                        "VK: ${it.message ?: "ошибка"}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } finally {
                                vkAuthBusy = false
                            }
                        }
                    },
                    enabled = !tunnelBusy && !vkAuthBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (vkAuthBusy) "Ожидание входа VK..." else "Войти в VK")
                }
                if (vkLoggedIn) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF43A047),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "Вход в VK выполнен",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF43A047),
                            fontWeight = FontWeight.Medium
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            VkAuthWebViewManager.clearVkAuthCookies()
                            vkAccount = null
                            vkLoggedIn = false
                        },
                        enabled = !tunnelBusy && !vkAuthBusy,
                    ) { Text("Выйти из аккаунта VK") }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "Вход в VK не выполнен",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )

            AnimatedVisibility(visible = !vkAccountAuth) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Режим VK",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ProtocolChip("Звонок", useVKCallsAuth, enabled = !tunnelBusy) {
                                scope.launch { settingsStore.saveVkAnonPath("vkcalls") }
                            }
                            ProtocolChip("Капча", !useVKCallsAuth, enabled = !tunnelBusy) {
                                scope.launch { settingsStore.saveVkAnonPath("legacy") }
                            }
                        }
                    }
                    if (useVKCallsAuth) {
                        Text(
                            "TURN через «Звонок», обычно без капчи. При ошибке — запасной режим «Капча».",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = !useVKCallsAuth,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    if (autoCaptchaEnabled) "Авто капча" else "Ручная капча",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                HopletSwitch(
                                    checked = autoCaptchaEnabled,
                                    onCheckedChange = { enabled ->
                                        autoCaptchaEnabled = enabled
                                        scope.launch {
                                            if (enabled) {
                                                settingsStore.saveCaptchaMode("auto")
                                                settingsStore.saveCaptchaSolveMethod("auto")
                                            } else {
                                                val mode = if (useWVCaptcha) "wv" else "rjs"
                                                settingsStore.saveCaptchaMode(mode)
                                                settingsStore.saveCaptchaSolveMethod(if (mode == "wv" && isManualMode) "manual" else "auto")
                                            }
                                        }
                                    }
                                )
                            }

                            AnimatedVisibility(
                                visible = !autoCaptchaEnabled,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 4.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "Метод обхода капчи",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            ProtocolChip("WBV", useWVCaptcha, enabled = true) {
                                                useWVCaptcha = true
                                                isManualMode = wbvManualMode
                                                scope.launch {
                                                    settingsStore.saveCaptchaMode("wv")
                                                    settingsStore.saveCaptchaSolveMethod(if (wbvManualMode) "manual" else "auto")
                                                }
                                            }
                                            ProtocolChip("RJS", !useWVCaptcha, enabled = true, isError = false) {
                                                useWVCaptcha = false
                                                isManualMode = false
                                                scope.launch {
                                                    settingsStore.saveCaptchaMode("rjs")
                                                    settingsStore.saveCaptchaSolveMethod("auto")
                                                }
                                            }
                                        }
                                    }

                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 4.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "Режим обхода",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (useWVCaptcha) {
                                                ProtocolChip(
                                                    "РУЧ",
                                                    isManualMode,
                                                    enabled = true,
                                                    isError = false
                                                ) {
                                                    isManualMode = true
                                                    wbvManualMode = true
                                                    scope.launch { settingsStore.saveWbvCaptchaSolveMethod("manual") }
                                                }
                                                ProtocolChip(
                                                    "АВТ",
                                                    !isManualMode,
                                                    enabled = true,
                                                    isError = false
                                                ) {
                                                    isManualMode = false
                                                    wbvManualMode = false
                                                    scope.launch { settingsStore.saveWbvCaptchaSolveMethod("auto") }
                                                }
                                            } else {
                                                ProtocolChip(
                                                    "АВТ",
                                                    selected = true,
                                                    enabled = true,
                                                    isError = false
                                                ) {}
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun GeneralNetworkSettingsSection() {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "Сеть",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )

            run {
                GoDnsSettingsSection(
                    goDnsPreset = goDnsPreset,
                    goDnsCustomInput = goDnsCustomInput,
                    goDnsDohCustomInput = goDnsDohCustomInput,
                    probeHost = if (vkTeamsCreds) "u.myteam.vmailru.net" else "login.vk.ru",
                    tunnelBusy = tunnelBusy,
                    onPresetChange = { preset ->
                        scope.launch {
                            settingsStore.saveGoDns(
                                preset = preset,
                                custom = goDnsCustomInput,
                                dohCustom = goDnsDohCustomInput,
                            )
                        }
                    },
                    onCustomChange = { value ->
                        goDnsCustomInput = value
                        scope.launch {
                            settingsStore.saveGoDns(
                                preset = goDnsPreset,
                                custom = goDnsCustomInput,
                                dohCustom = goDnsDohCustomInput,
                            )
                        }
                    },
                    onDohCustomChange = { value ->
                        goDnsDohCustomInput = value
                        scope.launch {
                            settingsStore.saveGoDns(
                                preset = goDnsPreset,
                                custom = goDnsCustomInput,
                                dohCustom = goDnsDohCustomInput,
                            )
                        }
                    },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Маскировка трафика",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "Профиль RTP-пакетов туннеля.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("audio" to "Аудио", "video" to "Видео", "unified" to "Голос + видео").forEach { (mode, label) ->
                        FilterChip(
                            selected = obfsMode == mode,
                            onClick = {
                                if (!tunnelBusy) {
                                    scope.launch { settingsStore.saveObfsMode(mode) }
                                }
                            },
                            label = { Text(label) },
                            enabled = !tunnelBusy,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (tunnelBusy) {
                    Text(
                        "Смена режима — после отключения туннеля",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    @Composable
    fun GeneralSettingsEntryCard() {
        AppSectionCard(
            modifier = Modifier.clickable {
                generalSettingsPage = SettingsPage.GENERAL
                showGeneralSettingsDialog = true
            },
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            color = AppCardDefaults.containerColor(),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(12.dp).size(22.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Общие настройки",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Сеть • Поведение",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForwardIos,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // ═══ Dialogs ═══

    if (showPinDialog) {
        var pin by rememberSaveable { mutableStateOf("") }
        var signingIn by remember { mutableStateOf(false) }

        HopletAlertDialog(
            onDismissRequest = {
                if (!signingIn) {
                    showPinDialog = false
                    pin = ""
                }
            },
            title = {
                HopletSectionTitle("Вход администратора")
            },
            text = {
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        if (it.length <= 12) pin = it
                    },
                    singleLine = true,
                    enabled = !signingIn,
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text("PIN")
                    },
                    shape = HopletModalDefaults.fieldShape,
                    colors = hopletOutlinedTextFieldColors()
                )
            },
            confirmButton = {
                HopletPrimaryButton(
                    onClick = {
                        if (peerInput.isBlank()) {
                            Toast.makeText(context, "Укажите адрес сервера", Toast.LENGTH_SHORT).show()
                            return@HopletPrimaryButton
                        }
                        val endpoint = PeerAddress.httpEndpoint(peerInput, effectiveServerDtlsPort)
                        val password = pin
                        signingIn = true
                        scope.launch(Dispatchers.IO) {
                            try {
                                val url = URL("https://$endpoint/api/admin/login")

                                val conn = url.openConnection() as HttpURLConnection
                                conn.requestMethod = "POST"
                                conn.instanceFollowRedirects = false
                                conn.doOutput = true
                                conn.connectTimeout = 5000
                                conn.readTimeout = 5000
                                conn.setRequestProperty("Content-Type", "application/json")

                                val body = JSONObject().apply {
                                    put("password", password)
                                }

                                val json = try {
                                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                                        it.write(body.toString())
                                    }
                                    val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                                    stream?.bufferedReader()?.use { JSONObject(it.readText()) }
                                        ?: throw java.io.IOException("Недоступен вход администратора")
                                } finally {
                                    conn.disconnect()
                                }

                                withContext(Dispatchers.Main) {
                                    if (json.optBoolean("success")) {
                                        val token = json.getString("token")

                                        AdminSession.saveToken(context, token)
                                        adminServerEndpoint = endpoint
                                        isAdminMode = true
                                        showPinDialog = false
                                        serverListsPage = ServerListsPage.PICKER

                                        Toast.makeText(
                                            context,
                                            "Авторизация выполнена",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "Неверный пароль",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }

                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(
                                        context,
                                        e.message ?: "Ошибка подключения",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } finally {
                                withContext(Dispatchers.Main) { signingIn = false }
                            }
                        }
                    },
                    enabled = pin.isNotBlank() && !signingIn,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (signingIn) "Входим…" else "Войти")
                }
            }
        )
    }

    if (showRolePickerDialog) {
        val interfaceOptions = listOf(
            "user" to "Пользователь",
            "admin" to "Админ"
        )

        HopletAlertDialog(
            onDismissRequest = {
                showRolePickerDialog = false
            },
            title = {
                HopletSectionTitle("Режим приложения")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HopletDialogBodyText("Выберите режим приложения.")

                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        interfaceOptions.forEachIndexed { index, (value, title) ->
                            SegmentedButton(
                                selected = interfaceRole == value,
                                onClick = {
                                    scope.launch {
                                        settingsStore.saveInterfaceRole(value)
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = interfaceOptions.size
                                )
                            ) {
                                Text(title)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                HopletSecondaryButton(
                    onClick = {
                        showRolePickerDialog = false
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Закрыть")
                }
            }
        )
    }



    if (showSecretsDialog) {
        SecretsDialog(
            settingsStore = settingsStore,
            initialPassword = savedConnectionPassword,
            initialServerDtlsPort = serverDtlsPortInput,
            initialServerWgPort = serverWgPortInput,
            initialServerDirectPort = serverDirectPortInput,
            initialServerRawPort = serverRawPortInput,
            initialLocalPort = portInput,
            onSaved = { dtls, wg, direct, raw, local ->
                serverDtlsPortInput = dtls
                serverWgPortInput = wg
                serverDirectPortInput = direct
                serverRawPortInput = raw
                portInput = local
            },
            onDismiss = { showSecretsDialog = false }
        )
    }

    if (showTransportModeDialog) {
        TransportModeDialog(
            initialMode = transportMode.resolveForRuntime(),
            onModeSelected = { selected ->
                transportMode = selected
                scope.launch { settingsStore.saveTransportMode(selected) }
                showTransportModeDialog = false
            },
            onDismiss = { showTransportModeDialog = false }
        )
    }

    if (showWelcomeDialog) {
        WelcomeDialog(
            context = WelcomeDialogContext.SETTINGS,
            onDismiss = {
                showWelcomeDialog = false
            },
            onFinish = {
                showWelcomeDialog = false
            },
        )
    }


    if (showLocalHashesDialog) {
        val localParts = localHashesRaw.split(Regex("[,\\s\\n]+")).filter { it.isNotEmpty() }
        val captchaModeForCheck by settingsStore.captchaMode.collectAsStateWithLifecycle(initialValue = "auto")
        val goDnsArgForCheck = remember(goDnsPreset, goDnsCustomInput, goDnsDohCustomInput) {
            when (SettingsStore.normalizeGoDnsPreset(goDnsPreset)) {
                "custom" -> {
                    val servers = SettingsStore.normalizeGoDnsServers(goDnsCustomInput)
                    if (servers.isNotEmpty()) "custom:$servers" else "yandex"
                }
                "doh-custom" -> {
                    val urls = SettingsStore.normalizeGoDnsDohUrls(goDnsDohCustomInput)
                    if (urls.isNotEmpty()) "doh:$urls" else "doh-yandex"
                }
                else -> goDnsPreset
            }
        }
        HashesDialog(
            title = "Локальные VK Хеши",
            hash1 = localParts.getOrElse(0) { "" },
            hash2 = localParts.getOrElse(1) { "" },
            hash3 = localParts.getOrElse(2) { "" },
            hash4 = localParts.getOrElse(3) { "" },
            captchaMode = captchaModeForCheck,
            useVkAccount = vkAccountAuth,
            vkAnonPath = vkAnonPath,
            goDnsArg = goDnsArgForCheck,
            onSave = { h1, h2, h3, h4 ->
                val cleaned1 = stripVkUrlStatic(h1)
                val cleaned2 = stripVkUrlStatic(h2)
                val cleaned3 = stripVkUrlStatic(h3)
                val cleaned4 = stripVkUrlStatic(h4)
                val combined = normalizeHashes(cleaned1, cleaned2, cleaned3, cleaned4)

                scope.launch {
                    settingsStore.saveLocalVkHashes(combined)

                    if (vkHashSource == SettingsStore.VK_HASH_SOURCE_LOCAL) {
                        saveTunnelSettingsNow(activeHashesOverride = combined) {
                            showLocalHashesDialog = false
                        }
                    } else {
                        showLocalHashesDialog = false
                    }
                }
            },
            onDismiss = { showLocalHashesDialog = false }
        )
    }

    val adminEndpoint = adminServerEndpoint
    val serverAdminToken = if (serverListsPage != null) AdminSession.getToken(context).orEmpty() else ""
    if (serverListsPage == ServerListsPage.PICKER && adminEndpoint != null && serverAdminToken.isNotBlank()) {
        HopletAlertDialog(
            onDismissRequest = { serverListsPage = null },
            title = { HopletSectionTitle("Серверные списки") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(adminEndpoint, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(
                        onClick = { serverListsPage = ServerListsPage.VK },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Хеши VK") }

                }
            },
            confirmButton = { TextButton(onClick = { serverListsPage = null }) { Text("Закрыть") } },
        )
    }

    if (serverListsPage == ServerListsPage.VK && adminEndpoint != null && serverAdminToken.isNotBlank()) {
        val closeEditor = { serverListsPage = ServerListsPage.PICKER }
        var serverHashes by remember(adminEndpoint) { mutableStateOf<List<String>?>(null) }
        var loadError by remember(adminEndpoint) { mutableStateOf<String?>(null) }
        var loadAttempt by remember(adminEndpoint) { mutableIntStateOf(0) }
        var saving by remember(adminEndpoint) { mutableStateOf(false) }
        LaunchedEffect(adminEndpoint, loadAttempt) {
            loadError = null
            val result = ServerVkHashes.load(adminEndpoint, token = "", allowEmpty = true)
            if (result.isSuccess) {
                serverHashes = result.hashes
            } else {
                loadError = result.errorMessage ?: "Не удалось получить серверные хеши VK"
            }
        }
        val captchaModeForCheck by settingsStore.captchaMode.collectAsStateWithLifecycle(initialValue = "auto")
        val goDnsArgForCheck = remember(goDnsPreset, goDnsCustomInput, goDnsDohCustomInput) {
            when (SettingsStore.normalizeGoDnsPreset(goDnsPreset)) {
                "custom" -> {
                    val servers = SettingsStore.normalizeGoDnsServers(goDnsCustomInput)
                    if (servers.isNotEmpty()) "custom:$servers" else "yandex"
                }
                "doh-custom" -> {
                    val urls = SettingsStore.normalizeGoDnsDohUrls(goDnsDohCustomInput)
                    if (urls.isNotEmpty()) "doh:$urls" else "doh-yandex"
                }
                else -> goDnsPreset
            }
        }
        val serverParts = serverHashes
        if (serverParts == null) {
            AlertDialog(
                onDismissRequest = closeEditor,
                title = { Text("Серверные хеши VK") },
                text = { Text(loadError ?: "Загрузка…") },
                confirmButton = {
                    if (loadError != null) TextButton(onClick = { loadAttempt++ }) { Text("Повторить") }
                },
                dismissButton = { TextButton(onClick = closeEditor) { Text("Закрыть") } },
            )
        } else {
            HashesDialog(
                title = "Серверные хеши VK",
                hash1 = serverParts.getOrElse(0) { "" },
                hash2 = serverParts.getOrElse(1) { "" },
                hash3 = serverParts.getOrElse(2) { "" },
                hash4 = serverParts.getOrElse(3) { "" },
                captchaMode = captchaModeForCheck,
                useVkAccount = vkAccountAuth,
                vkAnonPath = vkAnonPath,
                goDnsArg = goDnsArgForCheck,
                saving = saving,
                onSave = { h1, h2, h3, h4 ->
                    val combined = normalizeHashes(h1, h2, h3, h4)
                    val hashes = combined.split(',').filter { it.isNotBlank() }
                    saving = true
                    scope.launch {
                        try {
                            ServerVkHashes.update(adminEndpoint, serverAdminToken, hashes).fold(
                                onSuccess = {
                                    settingsStore.saveServerVkHashesCacheSnapshot(combined)
                                    closeEditor()
                                    Toast.makeText(context, "Хеши сохранены на сервере", Toast.LENGTH_SHORT).show()
                                },
                                onFailure = {
                                    Toast.makeText(context, it.message ?: "Не удалось сохранить хеши", Toast.LENGTH_LONG).show()
                                },
                            )
                        } finally {
                            saving = false
                        }
                    }
                },
                onDismiss = { if (!saving) closeEditor() },
            )
        }
    }

    if (showAppSettingsDialog) {
        HopletDialog(
            onDismissRequest = {
                showGeneralSettingsDialog = false
                showAppSettingsDialog = false
            },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = true
            )
        ) {
            HopletModalSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HopletSectionTitle("Настройки")
                        IconButton(onClick = {
                            showGeneralSettingsDialog = false
                            showAppSettingsDialog = false
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Закрыть")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GeneralSettingsEntryCard()

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        // ═══ Раздел: О приложении ═══
                        Text(
                            "О приложении",
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    aboutClickCount++
                                    if (aboutClickCount >= 5) {
                                        aboutClickCount = 0
                                        showRolePickerDialog = true
                                    }
                                },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )

                    val currentVersion = remember { "v${com.wdtt.client.BuildConfig.VERSION_NAME.removePrefix("v")}" }
                    var checkingForUpdates by remember { mutableStateOf(false) }
                    val checkedRelease by settingsStore.checkedAppRelease.collectAsStateWithLifecycle(initialValue = null)
                    val availableRelease = checkedRelease?.takeIf {
                        isNewerRelease(currentVersion, com.wdtt.client.BuildConfig.VERSION_CODE.toLong(), it)
                    }
                    val updateLatestVersion by settingsStore.updateLatestVersion.collectAsStateWithLifecycle(initialValue = "")
                    val updateLastError by settingsStore.updateLastError.collectAsStateWithLifecycle(initialValue = "")
                    val updateDownloadState by settingsStore.updateDownloadState.collectAsStateWithLifecycle(
                        initialValue = com.wdtt.client.AppUpdateDownloadSnapshot()
                    )
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                showWelcomeDialog = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Как начать")
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                        )
                        Column {
                            Text(
                                text = "Hoplet",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Версия $currentVersion",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable {
                                    versionClickCount++

                                    if (versionClickCount >= 7) {
                                        versionClickCount = 0
                                        showPinDialog = true
                                    }
                                }
                            )
                        }

                        Text(
                            text = "Не забывайте проверять обновления.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                        // Проверка обновлений
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val snapshotUiState = updateDownloadState.toUpdateUiState()
                            val visibleUiState = when {
                                snapshotUiState !is com.wdtt.client.UpdateUiState.Idle -> snapshotUiState
                                checkingForUpdates -> com.wdtt.client.UpdateUiState.Checking
                                availableRelease != null -> com.wdtt.client.UpdateUiState.UpdateAvailable(availableRelease)
                                else -> com.wdtt.client.UpdateUiState.Idle
                            }
                            val releaseForAction = when (visibleUiState) {
                                is com.wdtt.client.UpdateUiState.UpdateAvailable -> visibleUiState.release
                                is com.wdtt.client.UpdateUiState.Downloading -> visibleUiState.release
                                is com.wdtt.client.UpdateUiState.Verifying -> visibleUiState.release
                                is com.wdtt.client.UpdateUiState.ReadyToInstall -> visibleUiState.release
                                is com.wdtt.client.UpdateUiState.Error -> visibleUiState.release
                                else -> updateDownloadState.toReleaseInfo()
                            }?.takeIf(::isProductionOtaRelease)
                            val updateStatusText = remember(
                                visibleUiState,
                                updateLatestVersion,
                                updateLastError,
                                updateDownloadState
                            ) {
                                when {
                                    visibleUiState is com.wdtt.client.UpdateUiState.Checking -> "Проверка обновлений..."
                                    visibleUiState is com.wdtt.client.UpdateUiState.Downloading ->
                                        com.wdtt.client.formatAppUpdateStatus(updateDownloadState)
                                    visibleUiState is com.wdtt.client.UpdateUiState.Verifying ->
                                        "Проверяем целостность APK"
                                    visibleUiState is com.wdtt.client.UpdateUiState.ReadyToInstall ->
                                        "APK готов к установке"
                                    visibleUiState is com.wdtt.client.UpdateUiState.UpdateAvailable ->
                                        "Доступна ${visibleUiState.release.versionTag}"
                                    visibleUiState is com.wdtt.client.UpdateUiState.Error ->
                                        visibleUiState.message
                                    updateLastError.isNotBlank() -> updateLastError
                                    updateLatestVersion.isNotBlank() -> "✓ Последняя известная версия: $updateLatestVersion"
                                    else -> "Не проверено"
                                }
                            }

                            Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                                Text(
                                    "Обновления",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = updateStatusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color =
                                        if (visibleUiState is com.wdtt.client.UpdateUiState.UpdateAvailable ||
                                            visibleUiState is com.wdtt.client.UpdateUiState.ReadyToInstall
                                        ) {
                                            MaterialTheme.colorScheme.primary
                                        } else if (visibleUiState is com.wdtt.client.UpdateUiState.Error) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                )
                                val updateDetails = remember(updateDownloadState) {
                                    com.wdtt.client.formatAppUpdateDetails(updateDownloadState)
                                }
                                AnimatedVisibility(
                                    visible = updateDetails.isNotBlank(),
                                    enter = fadeIn() + expandVertically(),
                                    exit = fadeOut() + shrinkVertically()
                                ) {
                                    Text(
                                        text = updateDetails,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {

                                Button(
                                    onClick = {
                                        scope.launch {
                                            checkingForUpdates = true
                                            try {
                                                val outcome = requireNotNull(com.wdtt.client.checkAppUpdate(settingsStore))
                                                val release = outcome.release
                                                val message = when {
                                                    release == null -> outcome.errorMessage
                                                    isNewerRelease(
                                                        currentVersion, com.wdtt.client.BuildConfig.VERSION_CODE.toLong(), release,
                                                    ) -> "Доступна новая версия " + release.versionTag
                                                    else -> "Установлена последняя версия"
                                                }
                                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                            } finally {
                                                checkingForUpdates = false
                                            }
                                        }
                                    },
                                    enabled = !checkingForUpdates,
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {

                                    if (checkingForUpdates) {

                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )

                                    } else {

                                        Text(
                                            "Проверить",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }

                                AnimatedVisibility(
                                    visible = releaseForAction != null ||
                                        updateDownloadState.phase != com.wdtt.client.AppUpdatePhase.IDLE,
                                    enter = fadeIn() + expandHorizontally(),
                                    exit = fadeOut() + shrinkHorizontally()
                                ) {

                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {

                                        AnimatedVisibility(
                                            visible = updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.DOWNLOADING ||
                                                updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.WAITING_FOR_NETWORK ||
                                                updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.VERIFYING,
                                            enter = fadeIn(),
                                            exit = fadeOut()
                                        ) {

                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                if (updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.DOWNLOADING &&
                                                    updateDownloadState.totalBytes > 0L
                                                ) {
                                                    LinearProgressIndicator(
                                                        progress = { updateDownloadState.progressFraction },
                                                        modifier = Modifier.width(120.dp)
                                                    )
                                                } else {
                                                    LinearProgressIndicator(
                                                        modifier = Modifier.width(120.dp)
                                                    )
                                                }

                                                Spacer(Modifier.height(4.dp))

                                                Text(
                                                    when {
                                                        updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.DOWNLOADING &&
                                                            updateDownloadState.totalBytes > 0L ->
                                                            "${updateDownloadState.progressPercent}%"
                                                        updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.WAITING_FOR_NETWORK ->
                                                            "Сеть..."
                                                        else -> "Проверка..."
                                                    },
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                val release = releaseForAction
                                                    ?: return@OutlinedButton
                                                when (updateDownloadState.phase) {
                                                    com.wdtt.client.AppUpdatePhase.DOWNLOADING,
                                                    com.wdtt.client.AppUpdatePhase.WAITING_FOR_NETWORK -> {
                                                        com.wdtt.client.pauseAppUpdateDownload(context)
                                                    }

                                                    com.wdtt.client.AppUpdatePhase.PAUSED -> {
                                                        com.wdtt.client.resumeAppUpdateDownload(context)
                                                    }

                                                    com.wdtt.client.AppUpdatePhase.ERROR -> {
                                                        com.wdtt.client.retryAppUpdateDownload(context)
                                                    }

                                                    com.wdtt.client.AppUpdatePhase.READY_TO_INSTALL -> {
                                                        com.wdtt.client.requestInstallDownloadedUpdate(context)
                                                    }

                                                    else -> {
                                                        if (isProductionOtaRelease(release)) {
                                                            com.wdtt.client.startAppUpdateDownload(context, release)
                                                        }
                                                    }
                                                }
                                            },
                                            enabled = updateDownloadState.phase != com.wdtt.client.AppUpdatePhase.VERIFYING,
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(
                                                horizontal = 8.dp,
                                                vertical = 4.dp
                                            )
                                        ) {

                                            Text(
                                                when {
                                                    updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.DOWNLOADING ||
                                                        updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.WAITING_FOR_NETWORK -> "Пауза"
                                                    updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.PAUSED -> "Продолжить"
                                                    updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.ERROR -> "Повторить"
                                                    updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.READY_TO_INSTALL -> "Установить"
                                                    updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.VERIFYING -> "Проверяем..."
                                                    else -> "Скачать"
                                                },
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }

                                        AnimatedVisibility(
                                            visible = updateDownloadState.phase != com.wdtt.client.AppUpdatePhase.IDLE &&
                                                updateDownloadState.phase != com.wdtt.client.AppUpdatePhase.VERIFYING,
                                            enter = fadeIn(),
                                            exit = fadeOut()
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    when (updateDownloadState.phase) {
                                                        com.wdtt.client.AppUpdatePhase.DOWNLOADING,
                                                        com.wdtt.client.AppUpdatePhase.WAITING_FOR_NETWORK -> {
                                                            com.wdtt.client.cancelAppUpdateDownload(context)
                                                        }

                                                        else -> {
                                                            com.wdtt.client.clearAppUpdateDownload(context)
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(
                                                    horizontal = 8.dp,
                                                    vertical = 4.dp
                                                )
                                            ) {
                                                Text(
                                                    if (updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.DOWNLOADING ||
                                                        updateDownloadState.phase == com.wdtt.client.AppUpdatePhase.WAITING_FOR_NETWORK
                                                    ) {
                                                        "Отменить"
                                                    } else {
                                                        "Очистить"
                                                    },
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                            }
                                        }
                                    }
                                }


                                    }
                                }



                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                        // Копия отчета
                        OutlinedButton(
                            onClick = {
                                val reportText = """
                                    Приложение: Hoplet
                                    Версия: $currentVersion
                                    Android API: ${Build.VERSION.SDK_INT}
                                    Архитектура (ABI): ${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"}
                                    Устройство: ${Build.MANUFACTURER} ${Build.MODEL}
                                """.trimIndent()
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Hoplet Report", reportText))
                                Toast.makeText(context, "Отчёт о системе скопирован!", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Скопировать системный отчёт")
                        }

                        Spacer(Modifier.height(12.dp))

                            if (isAdminMode) {

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )

                            Text(
                                "Администрирование",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )

                            Spacer(modifier = Modifier.height(16.dp))


                            OutlinedTextField(
                                value = peerInput,
                                onValueChange = {
                                    var cleaned = it.filter { c -> c != ' ' }
                                    if (PeerAddress.hasExplicitPort(cleaned)) {
                                        cleaned = PeerAddress.host(cleaned)
                                    }
                                    peerInput = cleaned
                                    scheduleSave()
                                },
                                label = { Text("IP сервера или домен") },
                                placeholder = { Text("31.76.102.29") },
                                singleLine = true,
                                isError = !isPeerValid && peerInput.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                )
                            )

                            Button(
                                onClick = {
                                    val endpoint = PeerAddress.httpEndpoint(peerInput, effectiveServerDtlsPort)
                                    if (endpoint == adminServerEndpoint && AdminSession.isLoggedIn(context)) {
                                        serverListsPage = ServerListsPage.PICKER
                                    } else {
                                        showPinDialog = true
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Серверные списки")
                            }
                            }

                        }

                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            showGeneralSettingsDialog = false
                            showAppSettingsDialog = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Готово")
                    }
                }
            }
        }
    }

    if (showGeneralSettingsDialog && !showSecretsDialog) {
        val showGeneral = generalSettingsPage == SettingsPage.GENERAL
        val providerTitle = if (vkTeamsCreds) "VK Teams" else "ВКонтакте"
        val goBack = {
            if (showGeneral) {
                showGeneralSettingsDialog = false
            } else {
                generalSettingsPage = SettingsPage.GENERAL
            }
        }
        HopletDialog(
            onDismissRequest = goBack,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = true
            )
        ) {
            HopletModalSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .imePadding()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            if (!showGeneral) {
                                IconButton(onClick = goBack) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                                }
                            }
                            HopletSectionTitle(if (showGeneral) "Общие настройки" else providerTitle)
                        }
                        IconButton(onClick = { showGeneralSettingsDialog = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Закрыть")
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    key(generalSettingsPage) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 480.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            if (showGeneral) {
                                TunnelCompactActionButton(
                                    text = "Секреты",
                                    icon = Icons.Default.Key,
                                    onClick = { showSecretsDialog = true },
                                    isAlert = savedConnectionPassword.isBlank(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            CallProviderPicker()
                            if (showGeneral) {
                                Text(providerTitle, style = MaterialTheme.typography.titleMedium)
                            }
                            if (!vkTeamsCreds) {
                                VkHashSourceSettingsSection()
                                HorizontalDivider()
                                VkConnectionSettingsSection()
                            }
                            if (showGeneral) {
                                HorizontalDivider()
                                GeneralNetworkSettingsSection()
                                HorizontalDivider()
                                GeneralBehaviorSettingsSection()
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { showGeneralSettingsDialog = false },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Готово")
                    }
                }
            }
        }
    }

    val tunnelSecretsMissing = savedConnectionPassword.isBlank()
    val connectionLifecycle = connectionProgressState.lifecycle
    val connectionControlState = when {
        connectionLifecycle == ConnectionLifecycle.DISCONNECTING -> ConnectionControlState.DISCONNECTING
        tunnelBusy && isReconnecting && serviceAttemptStartedAt == null -> ConnectionControlState.RECONNECTING
        tunnelBusy && tunnelRunning -> ConnectionControlState.CONNECTED
        cooldownSeconds > 0 && !tunnelBusy && !isConnecting &&
            !preparingConnection && !pendingStartAfterVpnPermission -> ConnectionControlState.DISABLED
        connectionLifecycle == ConnectionLifecycle.ERROR -> ConnectionControlState.ERROR
        pendingStartAfterVpnPermission || preparingConnection || tunnelBusy || isConnecting ||
            connectionLifecycle == ConnectionLifecycle.CONNECTING -> ConnectionControlState.CONNECTING
        tunnelRunning -> ConnectionControlState.DISCONNECTING
        else -> ConnectionControlState.READY
    }
    val showModeSelector = !tunnelBusy && !pendingStartAfterVpnPermission &&
        (connectionLifecycle == ConnectionLifecycle.IDLE || connectionLifecycle == ConnectionLifecycle.ERROR)
    val heroStatusLabel = when (connectionControlState) {
        ConnectionControlState.DISCONNECTING -> "Отключение"
        ConnectionControlState.RECONNECTING -> "Переподключение"
        ConnectionControlState.CONNECTED -> "Подключено"
        ConnectionControlState.CONNECTING -> "Подключение"
        ConnectionControlState.ERROR -> "Ошибка"
        ConnectionControlState.DISABLED -> "Пауза"
        ConnectionControlState.READY -> if (isValid) "Готово" else "Настройка"
    }
    val heroStatusColor = when (connectionControlState) {
        ConnectionControlState.DISCONNECTING, ConnectionControlState.DISABLED -> WDTTColors.warning
        ConnectionControlState.CONNECTED -> MaterialTheme.colorScheme.primary
        ConnectionControlState.ERROR -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.secondary
    }
    val heroStatusIcon = when (connectionControlState) {
        ConnectionControlState.DISCONNECTING -> Icons.Default.Stop
        ConnectionControlState.CONNECTED -> Icons.Default.Verified
        ConnectionControlState.CONNECTING, ConnectionControlState.RECONNECTING -> Icons.Default.PowerSettingsNew
        ConnectionControlState.ERROR -> Icons.Default.Error
        ConnectionControlState.DISABLED -> Icons.Default.Warning
        ConnectionControlState.READY -> Icons.Default.Info
    }
    val heroTitle = when {
        connectionLifecycle == ConnectionLifecycle.DISCONNECTING -> "Отключение"
        connectionControlState == ConnectionControlState.RECONNECTING -> "Восстанавливаем соединение"
        connectionControlState == ConnectionControlState.CONNECTED -> "Туннель активен"
        connectionControlState == ConnectionControlState.CONNECTING -> "Идёт подключение"
        connectionLifecycle == ConnectionLifecycle.ERROR -> "Подключение не удалось"
        connectionControlState == ConnectionControlState.DISABLED -> "Небольшая пауза"
        tunnelSecretsMissing -> "Нужны секреты"
        !isValid -> "Проверьте параметры"
        else -> "Готово к запуску"
    }
    val heroSubtitle = when {
        connectionLifecycle == ConnectionLifecycle.DISCONNECTING -> "Останавливаем текущий сеанс."
        connectionControlState == ConnectionControlState.RECONNECTING -> "Ожидаем восстановления туннеля."
        connectionControlState == ConnectionControlState.CONNECTED -> "TURN и TUN работают в текущем профиле."
        pendingStartAfterVpnPermission -> "Подтвердите разрешение на VPN."
        preparingConnection -> "Подготавливаем параметры туннеля."
        connectionControlState == ConnectionControlState.CONNECTING -> connectionProgressState.statusText
        connectionLifecycle == ConnectionLifecycle.ERROR -> connectionProgressState.errorReason ?: "Повторите подключение еще раз."
        connectionControlState == ConnectionControlState.DISABLED -> "Завершаем предыдущий сеанс."
        tunnelSecretsMissing -> "Добавьте секрет подключения перед запуском туннеля."
        !isValid -> "Заполните обязательные параметры перед подключением."
        currentProfileName.isNotEmpty() -> "Текущий профиль: $currentProfileName"
        else -> "Выберите профиль и запустите подключение."
    }
    val cancellableAttempt = attemptStartedAt.takeIf { connectionControlState == ConnectionControlState.CONNECTING }
    val cancelRemainingMs by key(cancellableAttempt) {
        produceState(
            initialValue = cancellableAttempt?.let { connectionCancelRemainingMs(it, SystemClock.elapsedRealtime()) } ?: 0L,
        ) {
            val startedAt = cancellableAttempt ?: return@produceState
            while (true) {
                val remaining = connectionCancelRemainingMs(startedAt, SystemClock.elapsedRealtime())
                value = remaining
                if (remaining == 0L) break
                delay((remaining - 1L) % 1_000L + 1L)
            }
        }
    }
    val canCancelConnection = cancellableAttempt != null && cancelRemainingMs == 0L
    val heroButtonLabel = when (connectionControlState) {
        ConnectionControlState.CONNECTED -> "Отключить"
        ConnectionControlState.CONNECTING -> if (canCancelConnection) "Отменить подключение" else "Подключение…"
        ConnectionControlState.RECONNECTING -> "Переподключение…"
        ConnectionControlState.DISCONNECTING -> "Отключение…"
        ConnectionControlState.ERROR -> if (tunnelBusy) "Остановить" else "Повторить"
        ConnectionControlState.DISABLED -> "Подождите"
        ConnectionControlState.READY -> if (tunnelSecretsMissing) "Настроить подключение" else "Подключить"
    }
    val heroButtonCaption = when (connectionControlState) {
        ConnectionControlState.CONNECTED -> uptimeText.orEmpty()
        ConnectionControlState.CONNECTING -> if (cancellableAttempt != null && !canCancelConnection) {
            "Отмена через ${(cancelRemainingMs + 999L) / 1_000L} с"
        } else {
            ""
        }
        ConnectionControlState.DISABLED -> "Повтор через $cooldownSeconds с"
        ConnectionControlState.RECONNECTING -> "Нажмите, чтобы остановить"
        else -> ""
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Компактный брендовый asset занимает фиксированное место и не
            // конкурирует с кнопками за ширину.
            Image(
                painter = painterResource(R.drawable.hoplet_logo),
                contentDescription = "Hoplet",
                modifier = Modifier.size(40.dp)
            )

            Text(
                text = "Hoplet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.padding(start = 6.dp)
            )

            if (!updateVersionLabel.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(6.dp))
                ) {
                    Text(
                        text = updateVersionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = HopletTheme.colors.info.copy(alpha = 0.90f),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .basicMarquee(
                                iterations = Int.MAX_VALUE,
                                repeatDelayMillis = 900,
                                initialDelayMillis = 500,
                                velocity = 30.dp
                            )
                    )
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            val updateAvailable = !updateVersionLabel.isNullOrBlank()
            val headerColors = MaterialTheme.colorScheme
            HopletGlassSurface(
                shape = RoundedCornerShape(20.dp),
                tint = headerColors.surfaceContainer.copy(alpha = 0.62f),
                shadowElevation = 2.dp,
            ) {
                Row {
                    TunnelHeaderAction(
                        onClick = onUpdatesClick,
                        icon = Icons.Outlined.FileDownload,
                        label = "Обновления",
                        status = if (updateAvailable) "Доступна новая версия" else null,
                        highlighted = updateAvailable,
                    )
                    TunnelHeaderAction(
                        onClick = onNotificationsClick,
                        icon = Icons.Outlined.NotificationsNone,
                        label = "Уведомления",
                        status = if (unreadNotificationCount > 0) {
                            "Непрочитанных: $unreadNotificationCount"
                        } else {
                            null
                        },
                        unreadCount = unreadNotificationCount,
                    )
                    TunnelHeaderAction(
                        onClick = { showAppSettingsDialog = true },
                        icon = Icons.Outlined.Settings,
                        label = "Настройки Tunnel",
                    )
                }
            }
        }

        AppSectionCard(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            shadowElevation = 3.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TunnelStatusBadge(
                    label = heroStatusLabel,
                    icon = heroStatusIcon,
                    containerColor = heroStatusColor.copy(alpha = 0.14f),
                    contentColor = heroStatusColor,
                    modifier = Modifier.weight(1f)
                )
                TunnelMetricTile(
                    label = "Потоки",
                    value = "$activeWorkers / ${currentWorkers.roundToInt()}",
                    modifier = Modifier.widthIn(min = 84.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AnimatedContent(
                    targetState = heroTitle,
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInVertically(tween(260, easing = HopletRevealEasing)) { it / 3 }) togetherWith
                            (fadeOut(tween(120)) + slideOutVertically(tween(150)) { -it / 5 })
                    },
                    label = "tunnel_status_title",
                ) { title ->
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = heroSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Условный rendering не оставляет пустого места после подключения.
            if (showModeSelector) {
                TransportModeButton(
                    value = transportMode.resolveForRuntime(),
                    onClick = { showTransportModeDialog = true }
                )
            }

            if (profiles.isNotEmpty()) {
                var expanded by remember { mutableStateOf(false) }

                Box(modifier = Modifier.fillMaxWidth()) {
                    TunnelProfileButton(
                        title = if (currentProfileName.isNotEmpty()) currentProfileName else "Быстрый выбор профиля",
                        onClick = { expanded = true },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    HopletDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                        modifier = Modifier.fillMaxWidth(0.88f)
                    ) {
                        profiles.forEach { p ->
                            HopletDropdownMenuItem(
                                text = {
                                    Text(
                                        text = p.name,
                                        fontWeight = if (p.id == currentProfileId) FontWeight.Bold else FontWeight.Normal,
                                        color = if (p.id == currentProfileId) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                },
                                onClick = {
                                    expanded = false
                                    scope.launch {
                                        profilesStore.applyProfile(context, p.id)

                                        peerInput = PeerAddress.host(settingsStore.peer.first())
                                        portInput = settingsStore.listenPort.first().toString()
                                        workersInput = roundToGroup(
                                            settingsStore.workersPerHash.first().toFloat(),
                                            dynamicMaxWorkers,
                                            useVkAccountForTunnel
                                        )

                                        if (tunnelBusy) {
                                            context.startService(
                                                Intent(
                                                    context,
                                                    TunnelService::class.java
                                                ).apply { action = "STOP" }
                                            )
                                            kotlinx.coroutines.delay(800)
                                            requestVpnAndStart()
                                        }

                                        Toast.makeText(
                                            context,
                                            "Профиль «${p.name}» применен!",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = if (p.id == currentProfileId) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
            }

            TunnelConnectionButton(
                title = heroButtonLabel,
                subtitle = heroButtonCaption,
                enabled = when (connectionControlState) {
                    ConnectionControlState.READY, ConnectionControlState.ERROR -> !vpnPermissionInFlight
                    ConnectionControlState.CONNECTING -> canCancelConnection
                    ConnectionControlState.CONNECTED, ConnectionControlState.RECONNECTING -> tunnelBusy
                    else -> false
                },
                state = connectionControlState,
                onClick = {
                    when (connectionControlState) {
                        ConnectionControlState.CONNECTING -> cancellableAttempt?.let(::cancelPendingConnection)
                        ConnectionControlState.CONNECTED,
                        ConnectionControlState.RECONNECTING -> TunnelControl.stop(context)
                        ConnectionControlState.READY, ConnectionControlState.ERROR -> when {
                            TunnelManager.enabled.value -> TunnelControl.stop(context)
                            tunnelSecretsMissing -> {
                                generalSettingsPage = SettingsPage.GENERAL
                                showGeneralSettingsDialog = true
                            }
                            !isValid -> Toast.makeText(
                                context, "Проверьте параметры подключения", Toast.LENGTH_SHORT,
                            ).show()
                            else -> {
                                if (autoSwitchToLogs) onConnectRequested()
                                requestVpnAndStart()
                            }
                        }
                        ConnectionControlState.DISCONNECTING, ConnectionControlState.DISABLED -> Unit
                    }
                }
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = tunnelRunning && showSpeedGraph,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()
            ) {
                SpeedGraphCard(speedHistory = speedHistory, currentSpeed = currentSpeedKbps)
            }
        }

        ConnectionProgressCard(
            state = connectionProgressState,
            activeConnections = activeWorkers,
            trafficText = trafficSummaryText,
            uptimeText = uptimeText
        )

        AnimatedVisibility(
            visible = !tunnelRunning,
            enter = fadeIn(tween(190)) + expandVertically(tween(300, easing = HopletRevealEasing), expandFrom = Alignment.Top),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(220), shrinkTowards = Alignment.Top)
        ) {
            val accent = HopletTheme.colors.accent
            HopletGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                tint = AppCardDefaults.containerColor(),
                shadowElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val animatedWorkers by animateFloatAsState(
                        targetValue = currentWorkers,
                        animationSpec = tween(durationMillis = 220),
                        label = "power-value"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.size(42.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = accent.copy(alpha = 0.12f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = "Мощность",
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Мощность",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Увеличение повышает потребление батареи.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                        Surface(
                            modifier = Modifier.widthIn(min = 70.dp, max = 86.dp),
                            shape = RoundedCornerShape(22.dp),
                            color = accent.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.18f))
                        ) {
                            Text(
                                text = androidx.compose.ui.text.buildAnnotatedString {
                                    withStyle(
                                        style = androidx.compose.ui.text.SpanStyle(
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                            fontWeight = FontWeight.Medium
                                        )
                                    ) { append("# ") }
                                    withStyle(
                                        style = androidx.compose.ui.text.SpanStyle(
                                            color = accent,
                                            fontWeight = FontWeight.Bold
                                        )
                                    ) { append(animatedWorkers.roundToInt().toString()) }
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.titleSmall,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }

                    val maxWorkers = dynamicMaxWorkers
                    val minWorkers = if (useVkAccountForTunnel) 1f else WORKERS_PER_GROUP.toFloat()
                    val workerStep = if (useVkAccountForTunnel) 1f else WORKERS_PER_GROUP.toFloat()
                    val currentWorkersVal = if (useVkAccountForTunnel) {
                        currentWorkers.coerceIn(1f, maxWorkers).roundToInt().toFloat()
                    } else {
                        roundToGroup(currentWorkers.coerceIn(minWorkers, maxWorkers), maxWorkers)
                    }

                    if (useVkAccountForTunnel && vkWorkerAccounts) {
                        Text("До ${SettingsStore.VK_ACCOUNT_MAX_WORKERS} потоков на каждый аккаунт VK", style = MaterialTheme.typography.bodySmall)
                    } else CompactSteppedSlider(
                        value = currentWorkersVal,
                        onValueChange = { raw ->
                            workersInput = if (useVkAccountForTunnel) {
                                raw.coerceIn(1f, maxWorkers).roundToInt().toFloat()
                            } else {
                                roundToGroup(raw, maxWorkers)
                            }
                            scheduleSave()
                        },
                        valueRange = minWorkers..maxWorkers,
                        stepSize = workerStep,
                        enabled = !tunnelBusy,
                        modifier = Modifier.fillMaxWidth()
                    )

                    PowerRecommendationInfoBlock(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun TunnelStatusBadge(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.18f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TunnelMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = AppCardDefaults.containerColor(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TunnelProfileButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(8.dp).size(16.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = "Профиль",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TunnelCompactActionButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    isAlert: Boolean,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isAlert) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    }
    val contentColor = if (isAlert) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (isAlert) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.42f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    }

    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 14.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun TunnelHeaderAction(
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    status: String? = null,
    highlighted: Boolean = false,
    unreadCount: Int = 0,
) {
    val colors = MaterialTheme.colorScheme
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .semantics {
                contentDescription = label
                if (status != null) stateDescription = status
            },
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = if (highlighted) colors.primary else colors.onSurfaceVariant,
        ),
    ) {
        BadgedBox(
            badge = {
                if (unreadCount > 0) {
                    Badge(modifier = Modifier.clearAndSetSemantics {}) {
                        Text(notificationBadgeLabel(unreadCount))
                    }
                }
            },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

// ═══ Reusable mode chip ═══
@Composable
private fun ProtocolChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    isError: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        label = {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (isError) MaterialTheme.colorScheme.error else Color.Unspecified,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        },
        shape = RoundedCornerShape(16.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            labelColor = MaterialTheme.colorScheme.onSurface,
            disabledLabelColor = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
            selectedBorderColor = MaterialTheme.colorScheme.primary
        )
    )
}

@Composable
private fun CompactSteppedSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    stepSize: Float,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    fun snap(raw: Float): Float {
        val min = valueRange.start
        val max = valueRange.endInclusive
        val snapped = (((raw - min) / stepSize).roundToInt() * stepSize) + min
        return snapped.coerceIn(min, max)
    }

    val steps = (((valueRange.endInclusive - valueRange.start) / stepSize).roundToInt() - 1).coerceAtLeast(0)
    val clampedValue = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val valueLabel = clampedValue.toInt().toString()
    val fraction = ((clampedValue - valueRange.start) /
        (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(durationMillis = 220),
        label = "power-track"
    )
    val accent = HopletTheme.colors.accent
    val inactiveTrack = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.24f)
    val inactiveLabel = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
    val quietLabel = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.48f)
    val disabledThumbColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.48f)
    val markerInactive = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
    val trackHeight = 8.dp
    // Подсветка подписи появляется только у фактических крайних положений.
    val atMinimum = fraction <= 0.05f
    val atMaximum = fraction >= 0.95f

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Экономия",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 13.sp,
                color = if (atMinimum) accent else inactiveLabel,
                fontWeight = if (atMinimum) FontWeight.SemiBold else FontWeight.Medium
            )
            Text(
                text = "Максимальная",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 13.sp,
                color = if (atMaximum) accent else quietLabel,
                fontWeight = if (atMaximum) FontWeight.SemiBold else FontWeight.Medium,
                textAlign = TextAlign.End
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
            ) {
                val horizontalPadding = 8.dp.toPx()
                val trackWidth = (size.width - horizontalPadding * 2f).coerceAtLeast(0f)
                val centerY = size.height / 2f
                val trackHeightPx = trackHeight.toPx()
                val startX = horizontalPadding
                val thumbX = startX + trackWidth * animatedFraction
                drawRoundRect(
                    color = inactiveTrack,
                    topLeft = Offset(startX, centerY - trackHeightPx / 2f),
                    size = androidx.compose.ui.geometry.Size(trackWidth, trackHeightPx),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackHeightPx / 2f)
                )
                // Равномерные точки соответствуют реальным дискретным шагам.
                val markerCount = (
                    ((valueRange.endInclusive - valueRange.start) / stepSize).roundToInt() + 1
                    ).coerceAtLeast(2)
                for (index in 0 until markerCount) {
                    val markerFraction = index.toFloat() / (markerCount - 1)
                    val markerX = startX + trackWidth * markerFraction
                    drawCircle(
                        color = if (markerFraction <= animatedFraction) {
                            accent.copy(alpha = if (enabled) 0.62f else 0.28f)
                        } else {
                            markerInactive
                        },
                        radius = 1.8.dp.toPx(),
                        center = Offset(markerX, centerY)
                    )
                }
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            accent.copy(alpha = if (enabled) 0.94f else 0.36f),
                            accent.copy(alpha = if (enabled) 0.68f else 0.28f)
                        )
                    ),
                    topLeft = Offset(startX, centerY - trackHeightPx / 2f),
                    size = androidx.compose.ui.geometry.Size(trackWidth * animatedFraction, trackHeightPx),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackHeightPx / 2f)
                )
                drawCircle(
                    color = accent.copy(alpha = if (enabled) 0.16f else 0.06f),
                    radius = 11.dp.toPx(),
                    center = Offset(thumbX, centerY)
                )
                drawCircle(
                    color = if (enabled) accent else disabledThumbColor,
                    radius = 7.dp.toPx(),
                    center = Offset(thumbX, centerY)
                )
            }
            Slider(
                value = clampedValue,
                onValueChange = { onValueChange(snap(it)) },
                valueRange = valueRange,
                steps = steps,
                enabled = enabled,
                colors = SliderDefaults.colors(
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                    disabledActiveTrackColor = Color.Transparent,
                    disabledInactiveTrackColor = Color.Transparent,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                    thumbColor = Color.Transparent,
                    disabledThumbColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .semantics {
                        contentDescription = "Количество потоков"
                        stateDescription = "$valueLabel, от ${valueRange.start.toInt()} до ${valueRange.endInclusive.toInt()}"
                    }
            )
        }
    }
}

@Composable
private fun PowerRecommendationInfoBlock(
    modifier: Modifier = Modifier
) {
    val accentColor = HopletTheme.colors.accent
    val containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 40.dp)
                .padding(horizontal = 9.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(20.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentColor.copy(alpha = 0.72f))
            )
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = "Рекомендация",
                tint = accentColor.copy(alpha = 0.86f),
                modifier = Modifier.size(17.dp)
            )

            Text(
                modifier = Modifier.weight(1f),
                text = androidx.compose.ui.text.buildAnnotatedString {
                    append("Рекомендуется не более ")
                    withStyle(
                        style = androidx.compose.ui.text.SpanStyle(
                            color = accentColor,
                            fontWeight = FontWeight.Bold
                        )
                    ) {
                        append("18")
                    }
                    append(" потоков.")
                },
                style = MaterialTheme.typography.bodySmall,
                color = textColor
            )
        }
    }
}

// ═══ Important Info Dialog ═══
@Composable
fun ImportantInfoDialog(onDismiss: () -> Unit) {
    HopletDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        HopletModalSurface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(8.dp),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp)
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HopletSectionTitle("Важная информация")
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, null)
                    }
                }

                Spacer(Modifier.height(16.dp))

                InfoSection("Капча ВК",
                    "По умолчанию в приложении установлен ручной режим (WBV + РУЧ), но его можно заменить на RJS-АВТ. Это продвинутый автоматический метод решения капчи без всплывающих окон и участия человека, основанный на реверс-инжиниринге JS-кода капчи. Он имитирует действия пользователя в фоновом режиме, обеспечивая бесперебойную работу.\n\nВАЖНО: Если в вашем случае RJS не проходит капчу или выдает ошибки (проблемы со связью или изменения на стороне ВК) — переключитесь обратно в ручной режим."
                )
                InfoSection("Как решать капчу",
                    "Она не сложная: нужно просто потянуть слайдер вправо так, чтобы все элементы (обычно это 3 слова) идеально сошлись в пазле."
                )
                InfoSection("Сетевое окружение",
                    "Отключите другие VPN/Прокси и «Приватный DNS» перед использованием."
                )
                InfoSection("Связь потоков и капч",
                    "Рекомендую выбирать 12-36 потока для меньшего количества капч. Если вам всё равно на частоту ввода капчи в фоне — ставьте 48 и более ради скорости."
                )

                Spacer(Modifier.height(20.dp))
                HopletPrimaryButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Понятно")
                }
            }
        }
    }
}

@Composable
private fun InfoSection(title: String, body: String) {
    Spacer(Modifier.height(12.dp))
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold
    )
    Spacer(Modifier.height(4.dp))
    Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    Spacer(Modifier.height(4.dp))
}

// Округление до ближайшего кратного WORKERS_PER_GROUP (анонимный режим) или 1..max (аккаунт VK)
private fun roundToGroup(value: Float, maxW: Float = 96f, accountMode: Boolean = false): Float {
    if (accountMode || maxW < WORKERS_PER_GROUP) {
        return value.coerceIn(1f, maxW.coerceAtLeast(1f))
    }
    val rounded = (Math.round(value / WORKERS_PER_GROUP) * WORKERS_PER_GROUP).toFloat()
    return rounded.coerceIn(WORKERS_PER_GROUP.toFloat(), maxW)
}

// ═══ Модальное окно хешей ═══
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HashesDialog(
    title: String = "VK Хеши",
    hash1: String,
    hash2: String,
    hash3: String,
    hash4: String,
    captchaMode: String = "auto",
    vkAnonPath: String = "vkcalls",
    goDnsArg: String = "yandex",
    useVkAccount: Boolean = false,
    saving: Boolean = false,
    onSave: (String, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var h1 by remember { mutableStateOf(hash1) }
    var h2 by remember { mutableStateOf(hash2) }
    var h3 by remember { mutableStateOf(hash3) }
    var h4 by remember { mutableStateOf(hash4) }
    var isChecking by remember { mutableStateOf(false) }
    var isGenerating by remember { mutableStateOf(false) }
    var checkJob by remember { mutableStateOf<Job?>(null) }
    var checkResults by remember { mutableStateOf<Map<Int, HashCheckResult>>(emptyMap()) }
    var menuExpanded by remember { mutableStateOf(false) }

    val currentHashes = remember(h1, h2, h3, h4) {
        listOf(h1, h2, h3, h4).map { stripVkUrlStatic(it) }
    }

    val filledHashes = remember(currentHashes) {
        currentHashes.filter { it.isNotBlank() }
    }
    val checkableHashes = remember(currentHashes) {
        currentHashes.mapIndexedNotNull { index, hash ->
            if (hash.length >= 16)
                index + 1 to hash
            else
                null
        }
    }
    val completedChecks = checkResults.values.count {
        it.status !in setOf("pending", "checking", "solving_captcha")
    }
    val okCount = checkResults.values.count { it.status == "ok" }
    val badCount = checkResults.values.count {
        it.status in setOf("dead", "error", "network", "limited", "captcha", "auth_required")
    }
    val tunnelBusy by TunnelManager.enabled.collectAsStateWithLifecycle()
    val vkLoggedIn = remember { mutableStateOf(VkAuthWebViewManager.hasVkSessionCookie()) }
    LaunchedEffect(Unit) {
        vkLoggedIn.value = VkAuthWebViewManager.hasVkSessionCookie()
    }
    val progress = if (checkableHashes.isEmpty()) {
        0f
    } else {
        completedChecks.toFloat() / checkableHashes.size.toFloat()
    }

    fun startHashGeneration() {
        if (isGenerating || isChecking || tunnelBusy || filledHashes.size >= SettingsStore.MAX_VK_HASHES) return
        if (!VkAuthWebViewManager.hasVkSessionCookie()) {
            Toast.makeText(context, "Сначала войдите в аккаунт VK", Toast.LENGTH_SHORT).show()
            return
        }
        checkJob = scope.launch {
            isGenerating = true
            val emptyCount = (SettingsStore.MAX_VK_HASHES - filledHashes.size).coerceAtLeast(1)
            try {
                val result = withContext(Dispatchers.IO) {
                    com.wdtt.client.VkCallHashGenerator.generateHashes(context, emptyCount)
                }
                result.fold(
                    onSuccess = { newHashes ->
                        val slots = mutableListOf(h1, h2, h3, h4)
                        newHashes.forEach { hash ->
                            val idx = slots.indexOfFirst { it.isBlank() }
                            if (idx >= 0) slots[idx] = hash
                        }
                        h1 = slots[0]
                        h2 = slots[1]
                        h3 = slots[2]
                        h4 = slots[3]
                        Toast.makeText(
                            context,
                            "Создано хешей: ${newHashes.size}",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onFailure = { e ->
                        Toast.makeText(
                            context,
                            e.message ?: "Не удалось создать звонок VK",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                )
            } finally {
                isGenerating = false
                checkJob = null
            }
        }
    }

    fun cancelHashCheck(updateUi: Boolean = true) {
        checkJob?.cancel()
        if (updateUi) {
            val active = checkResults.filterValues {
                it.status in setOf("pending", "checking", "solving_captcha")
            }
            if (active.isNotEmpty()) {
                checkResults = checkResults + active.mapValues { (_, r) ->
                    r.copy(status = "cancelled", message = "Остановлено")
                }
            }
        }
    }

    fun closeDialog() {
        cancelHashCheck()
        onDismiss()
    }

    fun startHashCheck() {
        if (isChecking || isGenerating || tunnelBusy || checkableHashes.isEmpty()) return
        checkJob = scope.launch {
            isChecking = true
            checkResults = checkableHashes.associate { (slot, hash) ->
                slot to HashCheckResult(
                    hash = hash,
                    status = "pending",
                    message = "В очереди"
                )
            }
            try {
                checkResults = HashCheckHelper.checkHashes(
                    context = context,
                    hashes = checkableHashes,
                    captchaMode = captchaMode,
                    vkAnonPath = vkAnonPath,
                    goDnsArg = goDnsArg,
                    useVkAccount = useVkAccount,
                    onUpdate = { slot, result ->
                        withContext(Dispatchers.Main.immediate) {
                            checkResults = checkResults + (slot to result)
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = e.message ?: "Сбой диагностики"
                checkResults = checkableHashes.associate { (slot, hash) ->
                    val result = checkResults[slot]?.takeUnless {
                        it.status in setOf("pending", "checking", "solving_captcha")
                    }
                    slot to (result ?: HashCheckResult(hash, "error", message))
                }
            } finally {
                isChecking = false
                checkJob = null
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { cancelHashCheck(updateUi = false) }
    }

    HopletDialog(
        onDismissRequest = { closeDialog() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        HopletModalSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .fillMaxHeight(0.92f),
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // ─── Header (fixed) ───
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Tag,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            enabled = filledHashes.isNotEmpty(),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Действия")
                        }
                        HopletDropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            HopletDropdownMenuItem(
                                text = { Text("Копировать через запятую") },
                                onClick = {
                                    menuExpanded = false
                                    copyText(context, "VK Хеши", filledHashes.joinToString(","))
                                },
                                enabled = filledHashes.isNotEmpty()
                            )
                            HopletDropdownMenuItem(
                                text = { Text("Копировать по строкам") },
                                onClick = {
                                    menuExpanded = false
                                    copyText(context, "VK Хеши", filledHashes.joinToString("\n"))
                                },
                                enabled = filledHashes.isNotEmpty()
                            )
                            HopletDropdownMenuItem(
                                text = { Text("Сбросить статусы") },
                                onClick = {
                                    menuExpanded = false
                                    if (!isChecking) checkResults = emptyMap()
                                },
                                enabled = checkResults.isNotEmpty() && !isChecking
                            )
                        }
                    }
                    IconButton(onClick = { closeDialog() }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                    }
                }

                AnimatedVisibility(visible = isChecking || checkResults.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { if (isChecking) progress.coerceIn(0.05f, 1f) else 1f },
                            modifier = Modifier.weight(1f).height(4.dp),
                            color = when {
                                badCount > 0 && !isChecking -> MaterialTheme.colorScheme.error
                                okCount > 0 -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.tertiary
                            },
                            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                        )
                        Text(
                            if (isChecking) {
                                "$completedChecks/${checkableHashes.size}"
                            } else {
                                "✓$okCount ✕$badCount"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // ─── Slots (scroll) ───
                Column(
                    modifier = Modifier
                        .weight(1f, fill = true)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (vkLoggedIn.value) {
                        HopletSecondaryButton(
                            onClick = { startHashGeneration() },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isGenerating && !isChecking && !tunnelBusy && filledHashes.size < SettingsStore.MAX_VK_HASHES,
                        ) {
                            if (isGenerating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isGenerating) "Создаём звонок VK…" else "Сгенерировать хеш VK",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            "Создаёт новый групповой звонок через ваш аккаунт VK и подставляет хеш автоматически",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Для автогенерации хешей войдите в аккаунт в разделе «ВКонтакте»",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    listOf(
                        Triple("1", h1) { v: String -> h1 = v },
                        Triple("2", h2) { v: String -> h2 = v },
                        Triple("3", h3) { v: String -> h3 = v },
                        Triple("4", h4) { v: String -> h4 = v }
                    ).forEachIndexed { idx, (label, value, onChange) ->
                        HashSlotCard(
                            slot = idx + 1,
                            label = label,
                            required = idx == 0,
                            value = value,
                            result = checkResults[idx + 1],
                            enabled = !isChecking && !isGenerating,
                            onValueChange = { raw ->
                                val hash = stripVkUrlStatic(raw.filter { c -> c != ' ' && c != '\n' })
                                if (hash != currentHashes[idx]) checkResults = checkResults - (idx + 1)
                                onChange(hash)
                            },
                            onCopy = {
                                val cleaned = stripVkUrlStatic(value)
                                if (cleaned.isNotBlank()) copyText(context, "VK Хеш ${idx + 1}", cleaned)
                            }
                        )
                    }
                    if (tunnelBusy) {
                        Text(
                            "Проверка недоступна при активном туннеле.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }

                // ─── Footer (fixed) ───
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isChecking) {
                        HopletSecondaryButton(
                            onClick = { cancelHashCheck() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Стоп", color = MaterialTheme.colorScheme.error, maxLines = 1)
                        }
                    } else {
                        HopletSecondaryButton(
                            onClick = { startHashCheck() },
                            modifier = Modifier.weight(1f),
                            enabled = checkableHashes.isNotEmpty() && !tunnelBusy && !isGenerating,
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(Icons.Default.Verified, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (tunnelBusy) "Занято" else "Проверить",
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                    HopletPrimaryButton(
                        onClick = {
                            cancelHashCheck(updateUi = false)
                            onSave(h1, h2, h3, h4)
                        },
                        modifier = Modifier.weight(1f),
                        enabled = h1.isNotBlank() && h1.length >= 16 && !isChecking && !isGenerating && !saving,
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Text(if (saving) "Сохраняем…" else "Сохранить", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun HashSlotCard(
    slot: Int,
    label: String,
    required: Boolean,
    value: String,
    result: HashCheckResult?,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    onCopy: () -> Unit,
) {
    val cleaned = stripVkUrlStatic(value)
    val isShort = cleaned.isNotBlank() && cleaned.length < 16
    val statusText = when {
        isShort -> "короткий"
        result == null -> null
        else -> when (result.status) {
            "checking", "solving_captcha", "pending" -> "…"
            else -> HashCheckHelper.statusLabel(result.status)
        }
    }
    val statusColor = when {
        isShort -> MaterialTheme.colorScheme.error
        result?.status == "ok" -> MaterialTheme.colorScheme.primary
        result?.status in setOf("checking", "pending", "solving_captcha", "captcha", "limited") ->
            MaterialTheme.colorScheme.tertiary
        result != null -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        isError = isShort || result?.status in setOf("dead", "error", "network"),
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (required) "Слот $label *" else "Слот $label")
                if (statusText != null) {
                    Text(" · ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(statusText, color = statusColor, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        placeholder = { Text("ссылка или хеш") },
        supportingText = when {
            isShort -> {{ Text("мин. 16 символов", color = MaterialTheme.colorScheme.error) }}
            result != null && result.status !in setOf("pending", "checking", "solving_captcha") -> {
                { Text(result.message, maxLines = if (result.status == "auth_required") 2 else 1) }
            }
            else -> null
        },
        trailingIcon = {
            if (cleaned.isNotBlank()) {
                IconButton(onClick = onCopy, enabled = enabled, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = "Копировать",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
        shape = HopletModalDefaults.fieldShape,
        colors = hopletOutlinedTextFieldColors()
    )
}

private fun copyText(context: android.content.Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(context, "Скопировано", Toast.LENGTH_SHORT).show()
}

@Composable
private fun TransportModeDropdown(
    value: TransportMode,
    onValueChange: (TransportMode) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.widthIn(min = 160.dp)
        ) {
            Text(transportModeTitle(value))
            Spacer(modifier = Modifier.width(6.dp))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        HopletDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 240.dp)
        ) {
            TransportMode.values().forEach { mode ->
                HopletDropdownMenuItem(
                    text = {
                        Column {
                            Text(transportModeTitle(mode))
                            Text(
                                transportModeDescription(mode),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    leadingIcon = if (mode == value) {
                        { Icon(Icons.Filled.CheckCircle, contentDescription = null) }
                    } else null,
                    onClick = {
                        expanded = false
                        onValueChange(mode)
                    }
                )
            }
        }
    }
}

@Composable
private fun TransportModeButton(
    value: TransportMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    "Режим подключения",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    transportModeTitle(value),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Icon(Icons.AutoMirrored.Outlined.ArrowForwardIos, contentDescription = "Выбрать режим", modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun TransportModeDialog(
    initialMode: TransportMode,
    onModeSelected: (TransportMode) -> Unit,
    onDismiss: () -> Unit
) {
    HopletDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true)
    ) {
        HopletModalSurface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HopletSectionTitle("Режим подключения", modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Закрыть") }
            }
            listOf(
                TransportMode.NORMAL,
                TransportMode.DIRECT,
                TransportMode.TURN_TCP,
                TransportMode.RAW_TUN
            ).forEach { mode ->
                val selected = mode == initialMode
                Surface(
                    onClick = { onModeSelected(mode) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (selected) Icons.Default.CheckCircle else Icons.Default.Info,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(transportModeTitle(mode), fontWeight = FontWeight.SemiBold)
                            Text(transportModeDescription(mode), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

// ═══ Модальное окно секретов ═══
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecretsDialog(
    settingsStore: SettingsStore,
    initialPassword: String,
    initialServerDtlsPort: String,
    initialServerWgPort: String,
    initialServerDirectPort: String,
    initialServerRawPort: String,
    initialLocalPort: String,
    onSaved: (String, String, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var passwordInput by rememberSaveable { mutableStateOf(initialPassword) }
    var serverDtlsPort by rememberSaveable { mutableStateOf(initialServerDtlsPort.ifBlank { "56000" }) }
    var serverWgPort by rememberSaveable { mutableStateOf(initialServerWgPort.ifBlank { "56001" }) }
    var serverDirectPort by rememberSaveable { mutableStateOf(initialServerDirectPort.ifBlank { "56002" }) }
    var serverRawPort by rememberSaveable { mutableStateOf(initialServerRawPort.ifBlank { "56003" }) }
    var localPort by rememberSaveable { mutableStateOf(initialLocalPort.ifBlank { "9000" }) }

    fun normalizePort(value: String, fallback: String): String {
        return value.toIntOrNull()?.takeIf { it in 1..65535 }?.toString() ?: fallback
    }

    HopletDialog(onDismissRequest = onDismiss) {
        HopletModalSurface(
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        HopletSectionTitle("Секреты")
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Закрыть")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = { passwordInput = it },
                    label = { Text("Заданный пароль туннеля") },
                    placeholder = { Text("Придумайте надежный пароль") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = HopletModalDefaults.fieldShape,
                    colors = hopletOutlinedTextFieldColors()
                )

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))
                Text("Порты", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                Text(
                    "Стандартные: DTLS 56000, WireGuard 56001, Raw 56003, локальный 9000",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = serverDtlsPort,
                    onValueChange = { serverDtlsPort = it.filter(Char::isDigit).take(5) },
                    label = { Text("Порт сервера DTLS") },
                    placeholder = { Text("56000") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = HopletModalDefaults.fieldShape,
                    colors = hopletOutlinedTextFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = serverWgPort,
                    onValueChange = { serverWgPort = it.filter(Char::isDigit).take(5) },
                    label = { Text("Порт сервера WireGuard") },
                    placeholder = { Text("56001") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = HopletModalDefaults.fieldShape,
                    colors = hopletOutlinedTextFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = serverDirectPort,
                    onValueChange = { serverDirectPort = it.filter(Char::isDigit).take(5) },
                    label = { Text("Порт Direct") },
                    placeholder = { Text("56002") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = HopletModalDefaults.fieldShape,
                    colors = hopletOutlinedTextFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = serverRawPort,
                    onValueChange = { serverRawPort = it.filter(Char::isDigit).take(5) },
                    label = { Text("Порт Raw TUN") },
                    placeholder = { Text("56003") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = HopletModalDefaults.fieldShape,
                    colors = hopletOutlinedTextFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = localPort,
                    onValueChange = { localPort = it.filter(Char::isDigit).take(5) },
                    label = { Text("Локальный порт VPN") },
                    placeholder = { Text("9000") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = HopletModalDefaults.fieldShape,
                    colors = hopletOutlinedTextFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                Spacer(modifier = Modifier.height(20.dp))

                HopletPrimaryButton(
                    onClick = {
                        val finalDtls = normalizePort(serverDtlsPort, "56000")
                        val finalWg = normalizePort(serverWgPort, "56001")
                        val finalDirect = normalizePort(serverDirectPort, "56002")
                        val finalRaw = normalizePort(serverRawPort, "56003")
                        val finalLocal = normalizePort(localPort, "9000")
                        scope.launch {
                            settingsStore.saveConnectionPassword(passwordInput)
                            settingsStore.savePorts(finalDtls.toInt(), finalWg.toInt(), finalDirect.toInt(), finalRaw.toInt(), finalLocal.toInt())
                            val customPorts = finalDtls != "56000" || finalWg != "56001" || finalRaw != "56003" || finalLocal != "9000"
                            if (customPorts) {
                                settingsStore.saveManualPortsEnabled(true)
                            }
                            onSaved(finalDtls, finalWg, finalDirect, finalRaw, finalLocal)
                            onDismiss()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = passwordInput.isNotEmpty()
                ) {
                    Text("Сохранить", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// extension
private fun androidx.compose.ui.graphics.Color.luminance(): Float {
    val r = red
    val g = green
    val b = blue
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
}

@Composable
private fun SpeedGraphCard(speedHistory: List<Float>, currentSpeed: Float) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.22f
    val cardBg = if (isDark) colors.surface.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.5f)
    val cardBorder = colors.outlineVariant.copy(alpha = if (isDark) 0.35f else 0.2f)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Скорость:",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Text(
                        text = formatSpeed(currentSpeed),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.primaryContainer.copy(alpha = 0.4f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                      ) {
                          Box(
                              modifier = Modifier
                                  .size(6.dp)
                                  .clip(androidx.compose.foundation.shape.CircleShape)
                                  .background(colors.primary)
                          )
                          Text(
                              text = "LIVE",
                              style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                              fontWeight = FontWeight.Bold,
                              color = colors.primary
                          )
                      }
                  }
              }

              Box(
                  modifier = Modifier
                      .fillMaxWidth()
                      .height(44.dp)
              ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val width = size.width
                    val height = size.height
                    
                    if (speedHistory.size > 1) {
                        val maxVal = speedHistory.maxOrNull()?.coerceAtLeast(10f) ?: 10f
                        val stepX = width / (speedHistory.size - 1)
                        
                        val path = Path()
                        path.moveTo(0f, height - (speedHistory[0] / maxVal) * height)
                        
                        for (i in 1 until speedHistory.size) {
                            val x = i * stepX
                            val y = height - (speedHistory[i] / maxVal) * height
                            val prevX = (i - 1) * stepX
                            val prevY = height - (speedHistory[i - 1] / maxVal) * height
                            
                            val cx1 = prevX + stepX / 2f
                            val cy1 = prevY
                            val cx2 = prevX + stepX / 2f
                            val cy2 = y
                            
                            path.cubicTo(cx1, cy1, cx2, cy2, x, y)
                        }
                        
                        val fillPath = Path().apply {
                            addPath(path)
                            lineTo(width, height)
                            lineTo(0f, height)
                            close()
                        }
                        
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    colors.primary.copy(alpha = 0.24f),
                                    Color.Transparent
                                )
                            )
                        )
                        
                        drawPath(
                            path = path,
                            color = colors.primary,
                            style = Stroke(
                                width = 2.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        )
                        
                        val lastY = height - (speedHistory.last() / maxVal) * height
                        drawCircle(
                            color = colors.primary,
                            radius = 4.5.dp.toPx(),
                            center = Offset(width, lastY)
                        )
                        drawCircle(
                            color = colors.primary.copy(alpha = 0.35f),
                            radius = 9.dp.toPx(),
                            center = Offset(width, lastY)
                        )
                    }
                }
            }
        }
    }
}

private fun formatSpeed(kbps: Float): String {
    return when {
        kbps >= 1024f -> String.format("%.2f МБ/с", kbps / 1024f)
        else -> String.format("%.1f КБ/с", kbps)
    }
}

private fun parseTrafficMb(stats: String): Double? {
    val match = Regex("Трафик:\\s*([\\d.,]+)").find(stats)
    return match?.groupValues?.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoDnsSettingsSection(
    goDnsPreset: String,
    goDnsCustomInput: String,
    goDnsDohCustomInput: String,
    probeHost: String,
    tunnelBusy: Boolean,
    onPresetChange: (String) -> Unit,
    onCustomChange: (String) -> Unit,
    onDohCustomChange: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var isCheckingDns by remember { mutableStateOf(false) }
    var checkResultText by remember(probeHost) { mutableStateOf<String?>(null) }
    var checkResultOk by remember(probeHost) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val udpPresets = remember {
        listOf(
            "yandex" to "Яндекс DNS",
            "cloudflare" to "Cloudflare",
            "google" to "Google DNS",
            "custom" to "Свой DNS",
        )
    }
    val dohPresets = remember {
        listOf(
            "doh-yandex" to "Яндекс DoH",
            "doh-cloudflare" to "Cloudflare DoH",
            "doh-google" to "Google DoH",
            "doh-custom" to "Свой DoH",
        )
    }

    fun presetSubtitle(preset: String): String {
        return when (preset) {
            "custom" -> SettingsStore.goDnsDisplay("custom", goDnsCustomInput).servers
                .joinToString(" · ")
                .ifBlank { "укажите IP ниже" }
            "doh-custom" -> SettingsStore.goDnsDisplay("doh-custom", goDnsDohCustomInput).servers
                .joinToString(" · ")
                .ifBlank { "укажите URL ниже" }
            else -> SettingsStore.goDnsDisplay(preset).servers.joinToString(" · ")
        }
    }

    val display = SettingsStore.goDnsDisplay(
        goDnsPreset,
        if (goDnsPreset == "doh-custom") goDnsDohCustomInput else goDnsCustomInput,
    )
    val isDohSelected = SettingsStore.isDohGoDnsPreset(goDnsPreset)
    val canCheck = !isCheckingDns && when (goDnsPreset) {
        "custom" -> goDnsCustomInput.isNotBlank()
        "doh-custom" -> goDnsDohCustomInput.isNotBlank()
        else -> true
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "DNS туннеля",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            "Используется для разрешения доменов VK и VK Teams при подключении.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { if (!tunnelBusy) expanded = !expanded }
        ) {
            OutlinedTextField(
                value = display.title,
                onValueChange = {},
                readOnly = true,
                enabled = !tunnelBusy,
                modifier = Modifier
                    .menuAnchor()
                    .fillMaxWidth(),
                label = { Text("Провайдер DNS") },
                supportingText = {
                    Text(
                        "${presetSubtitle(goDnsPreset)} · ${if (isDohSelected) "DoH" else "UDP :53"}"
                    )
                },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                shape = HopletModalDefaults.fieldShape,
                colors = hopletOutlinedTextFieldColors()
            )
            HopletDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.widthIn(min = 280.dp)
            ) {
                Text(
                    "UDP · порт 53",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                udpPresets.forEach { (preset, title) ->
                    GoDnsDropdownItem(
                        title = title,
                        subtitle = presetSubtitle(preset),
                        selected = goDnsPreset == preset,
                        onClick = {
                            expanded = false
                            checkResultText = null
                            onPresetChange(preset)
                        }
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )

                Text(
                    "DoH · HTTPS",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                dohPresets.forEach { (preset, title) ->
                    GoDnsDropdownItem(
                        title = title,
                        subtitle = presetSubtitle(preset),
                        selected = goDnsPreset == preset,
                        onClick = {
                            expanded = false
                            checkResultText = null
                            onPresetChange(preset)
                        }
                    )
                }
            }
        }

        if (goDnsPreset == "custom" || goDnsPreset == "doh-custom") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (goDnsPreset == "custom") {
                    OutlinedTextField(
                        value = goDnsCustomInput,
                        onValueChange = { value ->
                            checkResultText = null
                            onCustomChange(value.filter { c -> c.isDigit() || c in ".,; \t" })
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !tunnelBusy,
                        label = { Text("IP-адреса DNS") },
                        placeholder = { Text("1.1.1.1, 8.8.8.8") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
                if (goDnsPreset == "doh-custom") {
                    OutlinedTextField(
                        value = goDnsDohCustomInput,
                        onValueChange = { value ->
                            checkResultText = null
                            onDohCustomChange(value)
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !tunnelBusy,
                        label = { Text("URL DoH") },
                        placeholder = { Text("https://…/dns-query") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    )
                }
            }
        }

        OutlinedButton(
            onClick = {
                if (!canCheck) return@OutlinedButton
                scope.launch {
                    isCheckingDns = true
                    checkResultText = null
                    try {
                        val result = com.wdtt.client.GoDnsProbe.checkPreset(
                            preset = goDnsPreset,
                            customRaw = goDnsCustomInput,
                            dohCustomRaw = goDnsDohCustomInput,
                            host = probeHost,
                        )
                        checkResultOk = result.reachable
                        checkResultText = if (result.reachable) {
                            "Доступен: ${result.statusText}"
                        } else {
                            "Недоступен: ${result.statusText}"
                        }
                    } catch (e: Exception) {
                        checkResultOk = false
                        checkResultText = "Ошибка проверки: ${e.message ?: e::class.java.simpleName}"
                    } finally {
                        isCheckingDns = false
                    }
                }
            },
            enabled = canCheck,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            if (isCheckingDns) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.width(8.dp))
                Text("Проверка…")
            } else {
                Icon(
                    imageVector = Icons.Default.Public,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Проверить DNS")
            }
        }

        checkResultText?.let { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (checkResultOk) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                }
            )
        }

        if (tunnelBusy) {
            Text(
                "Перезапустите туннель, чтобы применить DNS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
    }
}

@Composable
private fun GoDnsDropdownItem(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        title,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
    )
}
