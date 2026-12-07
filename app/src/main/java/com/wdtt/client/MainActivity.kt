package com.wdtt.client

import android.Manifest
import android.app.AlertDialog
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.HapticFeedbackConstants
import android.widget.Toast

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.ui.dialogs.AppUpdateDialog
import com.wdtt.client.ui.dialogs.WelcomeDialog
import com.wdtt.client.ui.dialogs.WelcomeDialogContext
import com.wdtt.client.ui.screens.ProfilesTab
import com.wdtt.client.ui.components.HopletAlertDialog
import com.wdtt.client.ui.components.HopletDialogBodyText
import com.wdtt.client.ui.components.HopletGlassSurface
import com.wdtt.client.ui.components.HopletPrimaryButton
import com.wdtt.client.ui.components.HopletRevealEasing
import com.wdtt.client.ui.components.HopletSectionTitle
import com.wdtt.client.ui.components.HopletTextActionButton
import com.wdtt.client.ui.components.FloatingToolbar
import com.wdtt.client.ui.screens.LogsTab
import com.wdtt.client.ui.screens.SettingsTab
import com.wdtt.client.ui.screens.DeployTab
import com.wdtt.client.ui.screens.ExceptionsTab
import com.wdtt.client.ui.screens.InfoTab
import com.wdtt.client.ui.dialogs.NotificationCenterDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class MainActivity : ComponentActivity() {

    private var updateInstallJob: Job? = null

    override fun onResume() {
        super.onResume()
        if (!packageManager.canRequestPackageInstalls()) return
        lifecycleScope.launch {
            val snapshot = SettingsStore(this@MainActivity).updateDownloadState.first()
            if (snapshot.canInstall && snapshot.statusMessage == UPDATE_INSTALL_PERMISSION_MESSAGE) {
                installDownloadedUpdate()
            }
        }
    }

    internal fun installDownloadedUpdate() {
        if (updateInstallJob?.isActive == true) return
        updateInstallJob = lifecycleScope.launch {
            val store = SettingsStore(this@MainActivity)
            val snapshot = store.updateDownloadState.first()
            val release = snapshot.toReleaseInfo()
            if (!snapshot.canInstall || release == null || !isProductionOtaRelease(release)) {
                return@launch
            }
            val apk = appUpdateApkFile(this@MainActivity, snapshot.versionTag)
            val verification = withContext(Dispatchers.IO) {
                UpdateApkVerifier(applicationContext).verify(apk, snapshot)
            }
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                store.updateDownloadState.first() != snapshot
            ) return@launch

            val result = when (verification) {
                is UpdateApkVerifier.VerificationResult.Failure -> InstallApkResult.Failed(verification.message)
                is UpdateApkVerifier.VerificationResult.Success -> installApk(this@MainActivity, apk)
            }
            val updated = when (result) {
                InstallApkResult.Started -> snapshot.copy(
                    statusMessage = "Открыт системный установщик APK",
                    lastError = "",
                )
                InstallApkResult.PermissionRequired -> snapshot.copy(
                    statusMessage = UPDATE_INSTALL_PERMISSION_MESSAGE,
                    lastError = "",
                )
                is InstallApkResult.Failed -> snapshot.copy(
                    phase = AppUpdatePhase.ERROR,
                    statusMessage = result.message,
                    lastError = result.message,
                )
            }
            if (store.replaceUpdateDownloadState(snapshot, updated.copy(updatedAt = System.currentTimeMillis())) &&
                result is InstallApkResult.Failed
            ) {
                NotificationManagerCompat.from(this@MainActivity).cancel(APP_UPDATE_NOTIFICATION_ID)
                Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private val batteryLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Диалог оптимизации батареи закрыт — VPN-разрешение запрашиваем только при подключении.
    }

    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        checkAndRequestBattery()
    }


    /**
     * VPN consent живёт на Activity, а не во вкладке Settings:
     * иначе при auto-switch на «Логи» launcher снимается и после «Разрешить» старт зависает.
     */
    @Volatile
    private var pendingAfterVpnGranted: (() -> Unit)? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val cont = pendingAfterVpnGranted
        pendingAfterVpnGranted = null
        if (cont == null) return@registerForActivityResult
        if (android.net.VpnService.prepare(this) == null) {
            cont()
        } else {
            TunnelManager.cancelConnectingIfNeeded()
            Toast.makeText(this, "VPN-разрешение не выдано", Toast.LENGTH_SHORT).show()
        }
    }

    fun prepareVpnThen(onGranted: () -> Unit) {
        val vpnIntent = android.net.VpnService.prepare(this)
        if (vpnIntent != null) {
            pendingAfterVpnGranted = onGranted
            vpnPermissionLauncher.launch(vpnIntent)
        } else {
            onGranted()
        }
    }

    companion object {
        const val EXTRA_PUSH_NOTIFICATION_ID = "push_notification_id"
        const val EXTRA_PUSH_DEEP_LINK = "push_deep_link"
        const val EXTRA_PUSH_TYPE = "push_type"
        const val EXTRA_PUSH_REVISION = "push_revision"
        const val EXTRA_PUSH_TITLE = "push_title"
        const val EXTRA_PUSH_BODY = "push_body"
        private const val UPDATE_INSTALL_PERMISSION_MESSAGE = "Разрешите установку APK и повторите действие"
        internal val pendingDownloadedUpdate = mutableStateOf(false)
        var activeActivities = 0
        var isForeground: Boolean
            get() = activeActivities > 0
            set(value) {}

        // Статическая ссылка на текущую Activity
        var currentActivity: MainActivity? = null

        // URI файла .qwdtt, ожидающего импорта
        val pendingFileUri = mutableStateOf<android.net.Uri?>(null)

        // Открыть экран создания профиля из ярлыка лаунчера
        val pendingAddProfile = mutableStateOf(false)

        val pendingPushNotificationId = mutableStateOf<Long?>(null)
        val pendingPushDeepLink = mutableStateOf<String?>(null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == ACTION_OPEN_DOWNLOADED_UPDATE) {
            intent.action = null
            pendingDownloadedUpdate.value = true
            return
        }
        val handledShortcut = AppShortcuts.dispatchShortcutAction(
            action = intent?.action,
            onAddProfile = { pendingAddProfile.value = true },
            onStartTunnel = { startTunnelFromShortcut() },
            onStopTunnel = { stopTunnelFromShortcut() },
        )
        intent?.getLongExtra(EXTRA_PUSH_NOTIFICATION_ID, 0L)?.takeIf { it > 0L }?.let {
            pendingPushNotificationId.value = it
            pendingPushDeepLink.value = intent.getStringExtra(EXTRA_PUSH_DEEP_LINK)
            return
        }
        intent?.data?.takeIf { it.scheme == "hoplet" }?.let { uri ->
            pendingPushDeepLink.value = uri.host
            if (uri.host == "notifications") pendingPushNotificationId.value = uri.pathSegments.firstOrNull()?.toLongOrNull() ?: -1L
            return
        }
        if (!handledShortcut && intent?.action == Intent.ACTION_VIEW && intent.data?.scheme != "hoplet") {
            val uri = intent.data
            if (uri != null) {
                pendingFileUri.value = uri
            }
        }
    }

    private fun startTunnelFromShortcut() {
        if (!AppShortcuts.shouldStartTunnel(TunnelManager.running.value, TunnelManager.isConnecting.value)) return
        prepareVpnThen { TunnelControl.startFromSavedSettings(applicationContext) }
    }

    private fun stopTunnelFromShortcut() {
        TunnelControl.stop(applicationContext)
    }

    override fun onStart() {
        super.onStart()
        activeActivities++
        currentActivity = this
        PushRegistrationClient.registerCurrentToken(applicationContext)
        ServerNotificationManager.start(applicationContext)
        ManlCaptchaWebViewManager.checkAndShowPendingCaptcha(this)
        VkAuthWebViewManager.checkAndShowPendingAuth(this)
    }

    override fun onStop() {
        super.onStop()
        activeActivities = (activeActivities - 1).coerceAtLeast(0)
        if (currentActivity == this) {
            currentActivity = null
        }
        if (activeActivities == 0) {
            ServerNotificationManager.stop()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        checkAndRequestNotifications()

        handleIncomingIntent(intent)

        setContent {
            val settingsStore = remember { SettingsStore(this) }
            WDTTTheme {
                MainScreen(
                    settingsStore = settingsStore
                )
            }
        }
    }

    private fun checkAndRequestNotifications() {
        NotificationHelper.ensureTunnelChannel(this)
        NotificationHelper.ensurePushChannels(this)
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                val prefs = getSharedPreferences("push_registration", Context.MODE_PRIVATE)
                if (!prefs.getBoolean("permission_explained", false)) {
                    AlertDialog.Builder(this)
                        .setTitle("Уведомления Hoplet")
                        .setMessage("Разрешите уведомления, чтобы получать важные сообщения о подписке и безопасности, даже когда приложение закрыто.")
                        .setNegativeButton("Позже") { _, _ -> prefs.edit().putBoolean("permission_explained", true).apply() }
                        .setPositiveButton("Разрешить") { _, _ ->
                            prefs.edit().putBoolean("permission_explained", true).apply()
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        .show()
                }
            } else {
                checkAndRequestBattery()
            }
        } else {
            checkAndRequestBattery()
        }
    }

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun openNotificationSettings() {
        NotificationHelper.openAppNotificationSettings(this)
    }

    private fun checkAndRequestBattery() {
        val prompts = getSharedPreferences("permission_prompts", MODE_PRIVATE)
        if (prompts.getBoolean("battery_asked", false)) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            try {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                batteryLauncher.launch(intent)
                prompts.edit().putBoolean("battery_asked", true).apply()
            } catch (_: Exception) {
                // Не удалось показать диалог — пропускаем.
            }
        }
    }
}

// ═══ Навигация ═══

private data class NavItem(
    val id: Int,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val navItems = listOf(
    NavItem(0, "Туннель", Icons.Filled.VpnKey, Icons.Outlined.VpnKey),
    NavItem(1, "Деплой", Icons.Filled.Cloud, Icons.Outlined.Cloud),
    NavItem(2, "Подписка", Icons.Filled.FolderOpen, Icons.Outlined.Folder),
    NavItem(3, "Обход", Icons.Filled.FilterList, Icons.Outlined.FilterList),
    NavItem(4, "Логи", Icons.Filled.Terminal, Icons.Outlined.Terminal),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    settingsStore: SettingsStore,
) {
    val unreadErrors by TunnelManager.unreadErrorCount.collectAsStateWithLifecycle()
    val tunnelRunning by TunnelManager.running.collectAsStateWithLifecycle()
    val showBlockerWarning by TunnelManager.showBlockerWarning.collectAsStateWithLifecycle()
    val openAppSettingsRequest by TunnelManager.openAppSettingsRequest.collectAsStateWithLifecycle()
    val hasSeenWelcomeDialog by settingsStore.hasSeenWelcomeDialog.collectAsStateWithLifecycle(initialValue = true)
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
	val notificationStore = remember(context) { ServerNotificationStore.get(context) }
	val notificationState by notificationStore.state.collectAsStateWithLifecycle()
	var showNotificationCenter by rememberSaveable { mutableStateOf(false) }
	var initiallyUnreadNotificationIds by remember { mutableStateOf(emptySet<Long>()) }
	val pendingPushNotificationId = MainActivity.pendingPushNotificationId.value
	val pendingPushDeepLink = MainActivity.pendingPushDeepLink.value
	var selectedTab by rememberSaveable { mutableIntStateOf(0) }
	LaunchedEffect(pendingPushNotificationId, pendingPushDeepLink) {
		when (pendingPushDeepLink?.substringAfter("hoplet://")?.substringBefore('/')) {
			"subscription" -> selectedTab = 2
			"notifications", "support", "updates" -> if (pendingPushNotificationId == null) MainActivity.pendingPushNotificationId.value = -1L
		}
		if (pendingPushNotificationId != null) {
			initiallyUnreadNotificationIds = notificationState.notifications.filter { it.id !in notificationState.readIds }.map { it.id }.toSet()
			showNotificationCenter = true
			notificationStore.markAllRead()
			MainActivity.pendingPushNotificationId.value = null
			MainActivity.pendingPushDeepLink.value = null
		}
	}
    var dragTargetIndex by remember { mutableIntStateOf(-1) }
    var dragProgress by remember { mutableFloatStateOf(0f) }
    val updateCheckIntervalHours by settingsStore.updateCheckIntervalHours.collectAsStateWithLifecycle(
        initialValue = DEFAULT_UPDATE_CHECK_INTERVAL_HOURS
    )
    val checkedRelease by settingsStore.checkedAppRelease.collectAsStateWithLifecycle(initialValue = null)

    val interfaceRole by settingsStore.interfaceRole.collectAsStateWithLifecycle(initialValue = "admin")
    val isAdminInterface = interfaceRole == "admin"
    val autoSwitchToLogs by settingsStore.autoSwitchToLogs.collectAsStateWithLifecycle(initialValue = true)
    var pendingSwitchToLogs by remember { mutableStateOf(false) }
    val activeNavItems = remember(isAdminInterface) {
        navItems.filter { isAdminInterface || it.id != 1 }
    }
    var updateUiState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var showSupportNotice by remember { mutableStateOf(false) }
    val currentVersion = remember { "v${BuildConfig.VERSION_NAME.removePrefix("v")}" }
    val safeBottomInset = with(density) { WindowInsets.safeDrawing.getBottom(density).toDp() }
    val navOverlayReserve = safeBottomInset + 96.dp

    LaunchedEffect(selectedTab) {
        if (selectedTab == 4) TunnelManager.clearUnreadErrors()
    }

    LaunchedEffect(pendingSwitchToLogs, autoSwitchToLogs) {
        if (pendingSwitchToLogs && autoSwitchToLogs) {
            pendingSwitchToLogs = false
            selectedTab = 4
        }
    }

    LaunchedEffect(activeNavItems, selectedTab) {
        if (activeNavItems.none { it.id == selectedTab }) {
            selectedTab = activeNavItems.firstOrNull()?.id ?: 0
        }
    }

    LaunchedEffect(openAppSettingsRequest) {
        if (openAppSettingsRequest > 0L) {
            selectedTab = 0
        }
    }

    val pendingFileUri = MainActivity.pendingFileUri.value
    LaunchedEffect(pendingFileUri) {
        if (pendingFileUri != null) {
            selectedTab = 2
        }
    }

    val pendingAddProfile = MainActivity.pendingAddProfile.value
    var requestCreateProfile by remember { mutableStateOf(false) }
    LaunchedEffect(pendingAddProfile) {
        if (pendingAddProfile) {
            selectedTab = 2
            requestCreateProfile = true
            MainActivity.pendingAddProfile.value = false
        }
    }

    LaunchedEffect(Unit) {
        val supportShownFor = settingsStore.supportNoticeShownVersionCode.first()
        val currentCode = BuildConfig.VERSION_CODE
        if (currentCode >= SettingsStore.SUPPORT_NOTICE_VERSION_CODE &&
            supportShownFor < SettingsStore.SUPPORT_NOTICE_VERSION_CODE
        ) {
            showSupportNotice = true
        }
    }


    // Тихое автообновление подписок при открытии (не во время туннеля).
    LaunchedEffect(Unit) {
        val intervalHours = settingsStore.subscriptionAutoRefreshHours.first()
        if (intervalHours == SettingsStore.SUB_AUTO_REFRESH_NEVER) return@LaunchedEffect
        if (TunnelManager.enabled.value) return@LaunchedEffect

        val profilesStore = ProfilesStore(context)
        val result = runCatching {
            profilesStore.autoRefreshSubscriptionsIfDue(intervalHours)
        }.getOrElse {
            Log.w("WDTT", "Subscription auto-refresh failed: ${it.message}")
            null
        } ?: return@LaunchedEffect

        if (result.refreshedOk == 0 && result.failed == 0) return@LaunchedEffect

        Log.i(
            "WDTT",
            "Subscription auto-refresh: ok=${result.refreshedOk} fail=${result.failed} skipped=${result.skippedFresh}"
        )
        when {
            result.failed > 0 && result.refreshedOk == 0 -> {
                Toast.makeText(
                    context,
                    "Не удалось обновить подписки",
                    Toast.LENGTH_SHORT
                ).show()
            }
            result.failed > 0 -> {
                Toast.makeText(
                    context,
                    "Подписки: обновлено ${result.refreshedOk}, ошибок ${result.failed}",
                    Toast.LENGTH_SHORT
                ).show()
            }
            result.refreshedOk > 0 -> {
                Toast.makeText(
                    context,
                    "Подписки обновлены (${result.refreshedOk})",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun dismissSupportNotice() {
        showSupportNotice = false
        scope.launch {
            settingsStore.saveSupportNoticeShownVersionCode(BuildConfig.VERSION_CODE)
        }
    }

    LaunchedEffect(MainActivity.pendingDownloadedUpdate.value) {
        if (!MainActivity.pendingDownloadedUpdate.value) return@LaunchedEffect
        val snapshot = settingsStore.updateDownloadState.first()
        val release = snapshot.toReleaseInfo()?.takeIf(::isProductionOtaRelease)
        if (snapshot.canInstall && release != null) {
            selectedTab = 0
            updateUiState = UpdateUiState.UpdateAvailable(release)
        }
        MainActivity.pendingDownloadedUpdate.value = false
    }

    LaunchedEffect(updateCheckIntervalHours) {
        if (updateCheckIntervalHours == UPDATE_CHECK_NEVER) return@LaunchedEffect
        val interval = updateIntervalHoursToMillis(updateCheckIntervalHours)
            ?: requireNotNull(updateIntervalHoursToMillis(DEFAULT_UPDATE_CHECK_INTERVAL_HOURS))

        while (isActive) {
            val waitMs = settingsStore.nextAutomaticUpdateCheckAt(interval) - System.currentTimeMillis()
            if (waitMs > 0) delay(waitMs)
            val outcome = checkAppUpdate(settingsStore, automaticIntervalMs = interval) ?: continue
            val release = outcome.release ?: continue
            if (updateUiState != UpdateUiState.Idle ||
                !isNewerRelease(currentVersion, BuildConfig.VERSION_CODE.toLong(), release)
            ) continue

            val postponeVersion = settingsStore.updatePostponeVersion.first()
            val postponeUntil = settingsStore.updatePostponeUntil.first()
            val wasPostponed = postponeVersion == release.versionTag &&
                settingsStore.updateDialogLastActionVersion.first() == release.versionTag &&
                settingsStore.updateDialogLastAction.first() == UPDATE_DIALOG_ACTION_POSTPONED
            val alreadyShown = settingsStore.updateDialogLastShownVersion.first() == release.versionTag
            val download = settingsStore.updateDownloadState.first()
            if ((postponeVersion == release.versionTag && outcome.checkedAt < postponeUntil) ||
                (alreadyShown && !wasPostponed) ||
                (download.matchesVersion(release.versionTag) && (download.isActive || download.canInstall))
            ) continue

            settingsStore.saveUpdateDialogShown(release.versionTag, outcome.checkedAt)
            if (wasPostponed) {
                settingsStore.saveUpdateDialogAction(release.versionTag, "", outcome.checkedAt)
            }
            if (updateUiState == UpdateUiState.Idle) {
                updateUiState = UpdateUiState.UpdateAvailable(release)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
            containerColor = Color.Transparent,
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .pointerInput(selectedTab, activeNavItems) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = {
                                totalDrag = 0f
                                dragTargetIndex = -1
                                dragProgress = 0f
                            },
                            onDragCancel = {
                                dragTargetIndex = -1
                                dragProgress = 0f
                            },
                            onDragEnd = {
                                if (dragTargetIndex in activeNavItems.indices && dragProgress >= 0.5f) {
                                    selectedTab = activeNavItems[dragTargetIndex].id
                                    if (selectedTab == 4) TunnelManager.clearUnreadErrors()
                                }
                                dragTargetIndex = -1
                                dragProgress = 0f
                            }
                        ) { change, dragAmount ->
                            change.consume()
                            totalDrag += dragAmount
                            if (abs(totalDrag) < 12f) {
                                dragTargetIndex = -1
                                dragProgress = 0f
                                return@detectHorizontalDragGestures
                            }

                            val currentActiveIndex = activeNavItems.indexOfFirst { it.id == selectedTab }
                            val candidate = if (totalDrag < 0f) currentActiveIndex + 1 else currentActiveIndex - 1
                            if (candidate !in activeNavItems.indices) {
                                dragTargetIndex = -1
                                dragProgress = 0f
                                return@detectHorizontalDragGestures
                            }

                            dragTargetIndex = candidate
                            dragProgress = (abs(totalDrag) / 180f).coerceIn(0f, 1f)
                        }
                    }
            ) {
                val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        val from = activeNavItems.indexOfFirst { it.id == initialState }
                        val to = activeNavItems.indexOfFirst { it.id == targetState }
                        val direction = if ((to > from) == isLtr) 1 else -1
                        (fadeIn(tween(220)) +
                            slideInHorizontally(tween(310, easing = HopletRevealEasing)) { direction * it / 14 }) togetherWith
                            (fadeOut(tween(140)) + slideOutHorizontally(tween(210)) { -direction * it / 20 })
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = navOverlayReserve),
                    label = "tab_content"
                ) { tab ->
                    when (tab) {
                        0 -> SettingsTab(
                            onConnectRequested = { pendingSwitchToLogs = true },
                            updateVersionLabel = availableUpdateLabel(
                                localVersionName = currentVersion,
                                localVersionCode = BuildConfig.VERSION_CODE.toLong(),
                                remote = checkedRelease,
                            ),
							onNotificationsClick = {
								initiallyUnreadNotificationIds = notificationState.notifications
									.filter { it.id !in notificationState.readIds }
									.mapTo(linkedSetOf()) { it.id }
								showNotificationCenter = true
								notificationStore.markAllRead()
							},
							unreadNotificationCount = notificationState.unreadCount,
                            onUpdatesClick = {
                                if (updateUiState != UpdateUiState.Checking) {
                                    updateUiState = UpdateUiState.Checking
                                    scope.launch {
                                        val outcome = requireNotNull(checkAppUpdate(settingsStore))
                                        if (updateUiState != UpdateUiState.Checking) return@launch
                                        val active = settingsStore.updateDownloadState.first()
                                        val fallback = active.toReleaseInfo()?.takeIf(::isProductionOtaRelease)
                                            ?: settingsStore.checkedAppRelease.first()
                                        val release = outcome.release ?: fallback?.takeIf {
                                            active.isActive || active.canInstall ||
                                                isNewerRelease(currentVersion, BuildConfig.VERSION_CODE.toLong(), it)
                                        }
                                        updateUiState = if (release != null) {
                                            UpdateUiState.UpdateAvailable(
                                                release = release,
                                                isInfoOnly = !isNewerRelease(
                                                    currentVersion, BuildConfig.VERSION_CODE.toLong(), release,
                                                ),
                                            )
                                        } else {
                                            UpdateUiState.Error(outcome.errorMessage)
                                        }
                                    }
                                }
                            }
                        )
                        1 -> DeployTab()
                        2 -> ProfilesTab(
                            onProfileApplied = { selectedTab = 0 },
                            importFileUri = MainActivity.pendingFileUri.value,
                            onImportHandled = { MainActivity.pendingFileUri.value = null },
                            requestCreateProfile = requestCreateProfile,
                            onCreateProfileHandled = { requestCreateProfile = false }
                        )
                        3 -> ExceptionsTab()
                        4 -> LogsTab()
                    }
                }

                ProxyNavigationBar(
                    navItems = activeNavItems,
                    selectedTab = selectedTab,
                    dragTargetIndex = dragTargetIndex,
                    dragProgress = dragProgress,
                    unreadErrors = unreadErrors,
                    tunnelRunning = tunnelRunning,
                    onTabSelected = { visualIndex ->
                        val tabId = activeNavItems.getOrNull(visualIndex)?.id ?: return@ProxyNavigationBar
                        if (selectedTab != tabId) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            selectedTab = tabId
                            if (tabId == 4) TunnelManager.clearUnreadErrors()
                        }
                        dragTargetIndex = -1
                        dragProgress = 0f
                    },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

	}
	if (showNotificationCenter) {
		NotificationCenterDialog(
			state = notificationState,
			initiallyUnreadIds = initiallyUnreadNotificationIds,
			onDismiss = { showNotificationCenter = false },
		)
	}

	if (!hasSeenWelcomeDialog) {
        WelcomeDialog(
            context = WelcomeDialogContext.FIRST_RUN,
            onDismiss = {
                scope.launch {
                    settingsStore.saveHasSeenWelcomeDialog(true)
                }
            },
            onFinish = {
                scope.launch {
                    settingsStore.saveHasSeenWelcomeDialog(true)
                }
                selectedTab = 2
            },
        )
    }
    val dialogState = updateUiState as? UpdateUiState.UpdateAvailable
    dialogState?.let { available ->
        val release = available.release
        AppUpdateDialog(
            release = release,
            isLatestReleaseInfo = available.isInfoOnly,
            onDismiss = { updateUiState = UpdateUiState.Idle },
            onPostpone = {
                updateUiState = UpdateUiState.Idle
                Toast.makeText(context, "Обновление отложено на 24 часа.", Toast.LENGTH_SHORT).show()
                scope.launch {
                    val now = System.currentTimeMillis()
                    settingsStore.saveUpdatePostpone(
                        version = release.versionTag,
                        until = now + 24L * 60L * 60L * 1000L
                    )
                    settingsStore.saveUpdateDialogAction(
                        version = release.versionTag,
                        action = UPDATE_DIALOG_ACTION_POSTPONED,
                        actedAt = now
                    )
                }
            },
            onDownloadStarted = {
                scope.launch {
                    settingsStore.saveUpdateDialogAction(
                        version = release.versionTag,
                        action = UPDATE_DIALOG_ACTION_UPDATE,
                        actedAt = System.currentTimeMillis()
                    )
                }
            },
            onOpenReleasePage = {
                updateUiState = UpdateUiState.Idle
                scope.launch {
                    settingsStore.saveUpdateDialogAction(
                        version = release.versionTag,
                        action = UPDATE_DIALOG_ACTION_UPDATE,
                        actedAt = System.currentTimeMillis()
                    )
                    openReleaseUrl(context, release.releaseUrl)
                }
            }
        )
    }

    (updateUiState as? UpdateUiState.Error)?.let { errorState ->
        HopletAlertDialog(
            onDismissRequest = { updateUiState = UpdateUiState.Idle },
            title = { HopletSectionTitle("Не удалось проверить обновления") },
            text = { HopletDialogBodyText(errorState.message) },
            confirmButton = {
                HopletPrimaryButton(onClick = { updateUiState = UpdateUiState.Idle }) { Text("Закрыть") }
            }
        )
    }



    if (showBlockerWarning) {
        var dontShowAgain by rememberSaveable { mutableStateOf(false) }
        HopletAlertDialog(
            onDismissRequest = { TunnelManager.showBlockerWarning.value = false },
            title = { HopletSectionTitle("Внимание") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    HopletDialogBodyText(
                        text = "Не используйте приложение, если белые списки не включены, так как это негативно влияет на способ обхода."
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { dontShowAgain = !dontShowAgain }
                    ) {
                        Checkbox(
                            checked = dontShowAgain,
                            onCheckedChange = { dontShowAgain = it }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Больше не показывать", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                HopletPrimaryButton(
                    onClick = { 
                        TunnelManager.showBlockerWarning.value = false
                        scope.launch {
                            settingsStore.saveHideBlockerWarning(dontShowAgain)
                            val transportMode = settingsStore.transportMode.first()
                            context.startService(Intent(context, TunnelService::class.java).apply {
                                action = "START_FORCED"
                                putExtra("transport_mode", transportMode.toPersistedValue())
                            })
                        }
                    },
                    destructive = true
                ) {
                    Text("Всё равно подключиться")
                }
            },
            dismissButton = {
                HopletTextActionButton(onClick = { TunnelManager.showBlockerWarning.value = false }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
private fun ProxyNavigationBar(
    navItems: List<NavItem>,
    selectedTab: Int,
    dragTargetIndex: Int,
    dragProgress: Float,
    unreadErrors: Int,
    tunnelRunning: Boolean,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val selectedColor = colors.primary
    val unselectedColor = colors.onSurfaceVariant.copy(alpha = 0.86f)
    val shellColor = colors.surfaceContainer.copy(alpha = 0.76f)
    val indicatorColor = colors.secondaryContainer.copy(alpha = 0.70f)
    val indicatorBorder = BorderStroke(
        1.dp,
        Brush.linearGradient(
            0f to colors.tertiary.copy(alpha = 0.55f),
            0.54f to colors.secondary.copy(alpha = 0.13f),
            1f to colors.primary.copy(alpha = 0.28f),
        ),
    )
    val selectedVisualIndex = navItems.indexOfFirst { it.id == selectedTab }.coerceAtLeast(0)
    val indicatorIndex = remember { Animatable(selectedVisualIndex.toFloat()) }
    val dragVisualIndex = indicatorIndex.value

    LaunchedEffect(selectedVisualIndex, dragTargetIndex, dragProgress, navItems) {
        if (dragTargetIndex in navItems.indices) {
            val target = selectedVisualIndex.toFloat() + (dragTargetIndex - selectedVisualIndex) * dragProgress
            indicatorIndex.snapTo(target)
        } else {
            indicatorIndex.animateTo(
                targetValue = selectedVisualIndex.toFloat(),
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        val trackPadding = 8.dp
        val itemWidth = (maxWidth - trackPadding * 2) / navItems.size
        val indicatorOffset = trackPadding + itemWidth * dragVisualIndex

        HopletGlassSurface(
            shape = RoundedCornerShape(28.dp),
            tint = shellColor,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
            ) {
                HopletGlassSurface(
                    shape = RoundedCornerShape(22.dp),
                    tint = indicatorColor,
                    border = indicatorBorder,
                    modifier = Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(x = indicatorOffset.roundToPx(), y = 0) }
                        .padding(vertical = 6.dp)
                        .width(itemWidth)
                        .fillMaxHeight()
                ) {}

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = trackPadding, vertical = 6.dp)
                        .selectableGroup()
                ) {
                    navItems.forEachIndexed { index, item ->
                        val emphasis = (1f - abs(index - dragVisualIndex)).coerceIn(0f, 1f)
                        val iconColor = lerp(unselectedColor, selectedColor, emphasis)

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(22.dp))
                                .selectable(
                                    selected = index == selectedVisualIndex,
                                    role = Role.Tab,
                                    onClick = { onTabSelected(index) },
                                ),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = if (emphasis > 0.55f) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp).scale(0.94f + emphasis * 0.12f),
                                    tint = iconColor
                                )
                                if (item.id == 4 && unreadErrors > 0) {
                                    Badge(
                                        containerColor = if (tunnelRunning) colors.primary else WDTTColors.warning,
                                        contentColor = colors.onPrimary,
                                        modifier = Modifier.offset(x = 12.dp, y = (-8).dp)
                                    ) {
                                        Text("$unreadErrors")
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    letterSpacing = 0.1.sp
                                ),
                                fontWeight = if (emphasis > 0.55f) FontWeight.SemiBold else FontWeight.Normal,
                                color = iconColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun openReleaseUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show()
    }
}
