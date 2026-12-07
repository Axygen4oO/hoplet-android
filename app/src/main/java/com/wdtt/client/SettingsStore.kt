package com.wdtt.client

import android.content.Context
import android.content.pm.PackageManager
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SettingsStore(context: Context) {
    private val appContext = context.applicationContext
    companion object {
        /** Макс. потоков при входе через аккаунт VK (лимит TURN relay на звонок). */
        const val VK_ACCOUNT_MAX_WORKERS = 4
        const val MAX_VK_WORKER_ACCOUNTS = 4
        /** Потоков в одной группе Go-клиента (workersPerGroup). */
        const val WORKERS_PER_VK_GROUP = 9
        const val MAX_VK_HASHES = 4
        const val VK_HASH_SOURCE_SERVER = "SERVER"
        const val VK_HASH_SOURCE_LOCAL = "LOCAL"
        const val VK_AUTH_TEAMS = "teams"
        const val TEAMS_MAX_WORKERS = 54
        const val DEFAULT_CALL_SOURCE = VK_HASH_SOURCE_SERVER

        fun teamsWorkers(workers: Int): Int =
            workers.coerceIn(WORKERS_PER_VK_GROUP, TEAMS_MAX_WORKERS) / WORKERS_PER_VK_GROUP * WORKERS_PER_VK_GROUP

        fun teamsCacheFile(context: Context): java.io.File =
            java.io.File(context.filesDir, "teams_creds.json")

        /** Макс. потоков: 27 на каждый хеш (1→27, 2→54, 3→81, 4→108). */
        fun maxAnonymousWorkers(hashCount: Int): Int {
            val n = hashCount.coerceIn(1, MAX_VK_HASHES)
            return n * WORKERS_PER_VK_GROUP * 3
        }


        private val UPDATE_AVAILABLE_VERSION = stringPreferencesKey("update_available_version")
        private val UPDATE_DOWNLOAD_URL = stringPreferencesKey("update_download_url")
        private val UPDATE_RELEASE_URL = stringPreferencesKey("update_release_url")


        private val Context.dataStore by preferencesDataStore("settings")
        private val PEER = stringPreferencesKey("peer")
        private val VK_HASHES = stringPreferencesKey("vk_hashes")
        private val LOCAL_VK_HASHES = stringPreferencesKey("local_vk_hashes")
        private val SERVER_VK_HASHES_CACHE = stringPreferencesKey("server_vk_hashes_cache")
        private val SERVER_VK_HASHES_CACHE_UPDATED_AT = longPreferencesKey("server_vk_hashes_cache_updated_at")
        private val VK_HASH_SOURCE = stringPreferencesKey("vk_hash_source")
        private val VK_TEAMS_CREDS = booleanPreferencesKey("vk_teams_creds")
        private val VK_CALL_SOURCE = stringPreferencesKey("vk_call_source")


        private val VK_HASH_SOURCE_SPLIT_MIGRATED = booleanPreferencesKey("vk_hash_source_split_migrated")
        private val GLOBAL_VK_HASHES = stringPreferencesKey("global_vk_hashes")
        private val SECONDARY_VK_HASH = stringPreferencesKey("secondary_vk_hash")
        private val WORKERS_PER_HASH = intPreferencesKey("workers_per_hash")
        private val PROTOCOL = stringPreferencesKey("protocol")
        private val LISTEN_PORT = intPreferencesKey("listen_port")
        private val MANUAL_PORTS_ENABLED = booleanPreferencesKey("manual_ports_enabled")
        private val SERVER_DTLS_PORT = intPreferencesKey("server_dtls_port")
        private val SERVER_WG_PORT = intPreferencesKey("server_wg_port")
        private val SERVER_DIRECT_PORT = intPreferencesKey("server_direct_port")
        private val SERVER_RAW_PORT = intPreferencesKey("server_raw_port")
        private val SNI = stringPreferencesKey("sni")
        private val NO_DTLS = booleanPreferencesKey("no_dtls")
        private val NO_DNS = booleanPreferencesKey("no_dns")
        private val TRANSPORT_MODE = stringPreferencesKey("transport_mode")
        private val DIRECT_MODE_ENABLED = booleanPreferencesKey("direct_mode_enabled")
        private val TURN_TCP_ENABLED = booleanPreferencesKey("turn_tcp_enabled")

        private val USER_AGENT = stringPreferencesKey("user_agent")

        private val DEPLOY_IP = stringPreferencesKey("deploy_ip")
        private val DEPLOY_LOGIN = stringPreferencesKey("deploy_login")
        private val DEPLOY_PASSWORD = stringPreferencesKey("deploy_password")
        private val DEPLOY_PASSWORD_ENCRYPTED = stringPreferencesKey("deploy_password_encrypted")
        private val DEPLOY_SSH_USE_KEY = booleanPreferencesKey("deploy_ssh_use_key")
        private val DEPLOY_SSH_PRIVATE_KEY_ENCRYPTED = stringPreferencesKey("deploy_ssh_private_key_encrypted")

        private val DEPLOY_SSH_PRIVATE_KEY = stringPreferencesKey("deploy_ssh_private_key") // legacy plaintext

        private val DEPLOY_SSH_KEY_PASSPHRASE_ENCRYPTED = stringPreferencesKey("deploy_ssh_key_passphrase_encrypted")

        private val DEPLOY_SSH_KEY_PASSPHRASE = stringPreferencesKey("deploy_ssh_key_passphrase") // legacy

        private val DEPLOY_SSH_KEY_NAME = stringPreferencesKey("deploy_ssh_key_name")
        private val DEPLOY_SSH_PORT = stringPreferencesKey("deploy_ssh_port")
        private val DEPLOY_DNS1 = stringPreferencesKey("deploy_dns1")
        private val DEPLOY_DNS2 = stringPreferencesKey("deploy_dns2")
        private val EXCLUDED_APPS = stringPreferencesKey("excluded_apps")
        private val BYPASS_ROUTES = stringPreferencesKey("bypass_routes")
        private val BLACKLISTED_APPS = stringPreferencesKey("blacklisted_apps")
        private val WHITELISTED_APPS = stringPreferencesKey("whitelisted_apps")
        
        private val DETAILED_LOGS = booleanPreferencesKey("detailed_logs")
        
        // ═══ Пароли и Управление ═══
        private val CONNECTION_PASSWORD = stringPreferencesKey("connection_password")
        private val CONNECTION_PASSWORD_ENCRYPTED = stringPreferencesKey("connection_password_encrypted")
        private val DEPLOY_MAIN_PASSWORD = stringPreferencesKey("deploy_main_password")
        private val DEPLOY_MAIN_PASSWORD_ENCRYPTED = stringPreferencesKey("deploy_main_password_encrypted")
        private val DEPLOY_ADMIN_ID = stringPreferencesKey("deploy_admin_id")
        private val DEPLOY_ADMIN_ID_ENCRYPTED = stringPreferencesKey("deploy_admin_id_encrypted")
        private val DEPLOY_BOT_TOKEN = stringPreferencesKey("deploy_bot_token")
        private val DEPLOY_BOT_TOKEN_ENCRYPTED = stringPreferencesKey("deploy_bot_token_encrypted")

        // ═══ Proxy Mode ═══
        private val PROXY_MODE = stringPreferencesKey("proxy_mode") // "tun" or "socks5"
        private val PROXY_HOST = stringPreferencesKey("proxy_host")
        private val PROXY_PORT = intPreferencesKey("proxy_port")

        // ═══ Captcha Solve Mode ═══
        private val CAPTCHA_MODE = stringPreferencesKey("captcha_mode") // "auto", "wv", or "rjs"
        private val CAPTCHA_SOLVE_METHOD = stringPreferencesKey("captcha_solve_method") // "manual" or "auto"
        private val CAPTCHA_WBV_SOLVE_METHOD = stringPreferencesKey("captcha_wbv_solve_method") // "manual" or "auto"

        private val VK_AUTH_MODE = stringPreferencesKey("vk_auth_mode") // "account" or "anonymous"
        private val VK_WORKER_ACCOUNTS = booleanPreferencesKey("vk_worker_accounts")
        private val VK_ANON_PATH = stringPreferencesKey("vk_anon_path") // "vkcalls" or "legacy"



        private val GO_DNS_PRESET = stringPreferencesKey("go_dns_preset") // yandex/cloudflare/google/custom
        private val GO_DNS_CUSTOM = stringPreferencesKey("go_dns_custom")
        private val GO_DNS_DOH_CUSTOM = stringPreferencesKey("go_dns_doh_custom")
        private val OBFS_MODE = stringPreferencesKey("obfs_mode") // "audio" or "video"
        private val INTERFACE_ROLE = stringPreferencesKey("interface_role") // "user" or "admin"
        
        // ═══ VPN Exclusions Mode ═══
        private val IS_WHITELIST = booleanPreferencesKey("is_whitelist")
        private val BYPASS_AUTO_REFRESH = booleanPreferencesKey("bypass_auto_refresh")
        private val SPLIT_TUNNEL_WHITELIST_MIGRATED = booleanPreferencesKey("split_tunnel_whitelist_migrated")
        private val SPLIT_TUNNEL_MODE_LISTS_MIGRATED = booleanPreferencesKey("split_tunnel_mode_lists_migrated")

        // ═══ Theme Mode ═══
        private val THEME_MODE = stringPreferencesKey("theme_mode") // "system", "light", "dark"
        private val IS_DYNAMIC_COLOR = booleanPreferencesKey("is_dynamic_color")
        private val THEME_PALETTE = stringPreferencesKey("theme_palette")

        val CURRENT_PROFILE_ID = stringPreferencesKey("current_profile_id")
        val CURRENT_PROFILE_NAME = stringPreferencesKey("current_profile_name")

        private val UPDATE_LAST_CHECK_AT = longPreferencesKey("update_last_check_at")
        private val UPDATE_LAST_SUCCESS_AT = longPreferencesKey("update_last_success_at")
        private val UPDATE_CHECKED_RELEASE = stringPreferencesKey("update_checked_release")
        private val UPDATE_LATEST_VERSION = stringPreferencesKey("update_latest_version")
        private val UPDATE_LAST_ERROR = stringPreferencesKey("update_last_error")
        private val UPDATE_CHECK_INTERVAL_HOURS = intPreferencesKey("update_check_interval_hours")
        private val UPDATE_POSTPONE_UNTIL = longPreferencesKey("update_postpone_until")
        private val UPDATE_POSTPONE_VERSION = stringPreferencesKey("update_postpone_version")
        private val UPDATE_DIALOG_LAST_SHOWN_VERSION = stringPreferencesKey("update_dialog_last_shown_version")
        private val UPDATE_DIALOG_LAST_SHOWN_AT = longPreferencesKey("update_dialog_last_shown_at")
        private val UPDATE_DIALOG_LAST_ACTION_VERSION = stringPreferencesKey("update_dialog_last_action_version")
        private val UPDATE_DIALOG_LAST_ACTION = stringPreferencesKey("update_dialog_last_action")
        private val UPDATE_DIALOG_LAST_ACTION_AT = longPreferencesKey("update_dialog_last_action_at")
        private val UPDATE_DOWNLOAD_STATE = stringPreferencesKey("update_download_state")
        private val UPDATE_CACHED_RELEASE_NOTES_VERSION = stringPreferencesKey("update_cached_release_notes_version")
        private val UPDATE_CACHED_RELEASE_NOTES = stringPreferencesKey("update_cached_release_notes")
        private val LAST_SERVER_NOTIFICATION_ID = longPreferencesKey("last_server_notification_id")
        private val CHANGELOG_SHOWN_VERSION_CODE = intPreferencesKey("changelog_shown_version_code")
        private val SUPPORT_NOTICE_SHOWN_VERSION_CODE = intPreferencesKey("support_notice_shown_version_code")

        private val PUSH_ENABLED = booleanPreferencesKey("push_enabled")
		private val PUSH_SUBSCRIPTION_UPDATES = booleanPreferencesKey("push_subscription_updates")
        private val PUSH_SUBSCRIPTION_REMINDERS = booleanPreferencesKey("push_subscription_reminders")
        private val PUSH_UPDATES = booleanPreferencesKey("push_updates")
        private val PUSH_SECURITY = booleanPreferencesKey("push_security")
        private val PUSH_PROMOTIONS = booleanPreferencesKey("push_promotions")

        /** versionCode, при первом запуске которого показывается экран поддержки (донат + канал). */
        const val SUPPORT_NOTICE_VERSION_CODE = 28

        // ═══ Поведение ═══
        private val AUTO_SWITCH_TO_LOGS = booleanPreferencesKey("auto_switch_to_logs")
        private val STOP_ON_WIFI = booleanPreferencesKey("stop_on_wifi")
        private val SORT_PROFILES_BY_PING = booleanPreferencesKey("sort_profiles_by_ping")


        /** -1 = выкл, 0 = при каждом открытии, иначе интервал в часах (6/12/24). */
        private val SUB_AUTO_REFRESH_HOURS = intPreferencesKey("sub_auto_refresh_hours")

        // Последнее подтверждённое состояние подписки для offline UI.
        private fun subCacheMaxDevicesKey(id: String) = intPreferencesKey("sub_cache_max_devices_$id")
        private fun subCacheBoundDevicesKey(id: String) = intPreferencesKey("sub_cache_bound_devices_$id")
        private fun subCacheActiveDevicesKey(id: String) = intPreferencesKey("sub_cache_active_devices_$id")
        private fun subCacheCurrentBoundKey(id: String) = booleanPreferencesKey("sub_cache_current_bound_$id")
        private fun subCacheExpiresAtKey(id: String) = longPreferencesKey("sub_cache_expires_at_$id")
        private fun subCacheStatusKey(id: String) = stringPreferencesKey("sub_cache_status_$id")
        private fun subCachePlanKey(id: String) = stringPreferencesKey("sub_cache_plan_$id")
        private fun subCacheMainPasswordKey(id: String) = booleanPreferencesKey("sub_cache_main_password_$id")
        private fun subCacheSavedAtKey(id: String) = longPreferencesKey("sub_cache_saved_at_$id")

        const val SUB_AUTO_REFRESH_NEVER = -1
        const val SUB_AUTO_REFRESH_EVERY_OPEN = 0
        const val DEFAULT_SUB_AUTO_REFRESH_HOURS = 12

        private val HIDE_BLOCKER_WARNING = booleanPreferencesKey("hide_blocker_warning")
        
        private val SHOW_SPEED_GRAPH = booleanPreferencesKey("show_speed_graph")
        
        private val HAS_SEEN_WELCOME_DIALOG = booleanPreferencesKey("has_seen_welcome_dialog")
        private val LAST_SEEN_VERSION_CODE = intPreferencesKey("last_seen_version_code")

        /** versionCode, при первом запуске после которого включается VKCalls у всех. */
        const val VKCALLS_FORCE_MIGRATION_VERSION = 23

        private val migrationMutex = Mutex()
        private val migrationReady = CompletableDeferred<Unit>()
        @Volatile
        private var migrationStarted = false

        /** Нормализованный путь VK для Go-клиента. */
        fun normalizeVkAnonPath(path: String?): String {
            return if (path.equals("legacy", ignoreCase = true)) "legacy" else "vkcalls"
        }

        fun normalizeVkHashSource(source: String?): String {
            return when {
                source.equals(VK_HASH_SOURCE_SERVER, ignoreCase = true) -> VK_HASH_SOURCE_SERVER
                source.equals(VK_HASH_SOURCE_LOCAL, ignoreCase = true) -> VK_HASH_SOURCE_LOCAL
                else -> DEFAULT_CALL_SOURCE
            }
        }

        fun isServerCallSource(source: String): Boolean = source == VK_HASH_SOURCE_SERVER

        fun normalizeVkHashes(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return raw.split(Regex("[,\\s\\n]+"))
                .map { stripVkUrlStatic(it) }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(",")
        }

        fun normalizeObfsMode(mode: String?): String = when (mode?.trim()?.lowercase()) {
            "unified" -> "unified"
            "video" -> "video"
            else -> "audio"
        }

        fun obfsModeDisplay(mode: String): String = when (normalizeObfsMode(mode)) {
            "unified" -> "Голос + видео"
            "video" -> "Видеозвонок (H.264)"
            else -> "Аудиозвонок (Opus)"
        }

        /** DNS для Go-резолвера (login.vk.ru, api.vk.me). */
        fun normalizeGoDnsPreset(preset: String?): String {
            return when (preset?.trim()?.lowercase()) {
                "cloudflare", "google", "custom",
                "doh-yandex", "doh-cloudflare", "doh-google", "doh-custom" -> preset.trim().lowercase()
                else -> "yandex" // включая устаревший "auto"
            }
        }

        fun isDohGoDnsPreset(preset: String?): Boolean {
            return normalizeGoDnsPreset(preset).startsWith("doh")
        }

        fun normalizeGoDnsServers(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return raw.split(",", " ", "\n", ";")
                .map { it.trim() }
                .filter { it.matches(Regex("""\d{1,3}(?:\.\d{1,3}){3}""")) }
                .distinct()
                .joinToString(",")
        }

        fun normalizeGoDnsDohUrls(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return raw.split(",", "\n", ";")
                .mapNotNull { normalizeGoDnsDohUrlSingle(it) }
                .distinct()
                .joinToString(",")
        }

        private fun normalizeGoDnsDohUrlSingle(raw: String): String? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("https://", ignoreCase = true)) return null
            return try {
                val url = java.net.URL(trimmed)
                if (url.host.isNullOrBlank()) return null
                val path = url.path.trim('/')
                if (path.isEmpty()) trimmed.trimEnd('/') + "/dns-query" else trimmed
            } catch (_: Exception) {
                null
            }
        }

        data class GoDnsDisplay(
            val preset: String,
            val title: String,
            val servers: List<String>,
        )

        fun goDnsDisplay(preset: String, customRaw: String = ""): GoDnsDisplay {
            return when (normalizeGoDnsPreset(preset)) {
                "cloudflare" -> GoDnsDisplay("cloudflare", "Cloudflare", listOf("1.1.1.1", "1.0.0.1"))
                "google" -> GoDnsDisplay("google", "Google DNS", listOf("8.8.8.8", "8.8.4.4"))
                "doh-yandex" -> GoDnsDisplay("doh-yandex", "Яндекс DoH", listOf("common.dot.dns.yandex.net"))
                "doh-cloudflare" -> GoDnsDisplay("doh-cloudflare", "Cloudflare DoH", listOf("cloudflare-dns.com"))
                "doh-google" -> GoDnsDisplay("doh-google", "Google DoH", listOf("dns.google"))
                "doh-custom" -> {
                    val urls = normalizeGoDnsDohUrls(customRaw)
                        .split(",")
                        .filter { it.isNotEmpty() }
                    GoDnsDisplay("doh-custom", "Свой DoH", urls)
                }
                "custom" -> {
                    val servers = normalizeGoDnsServers(customRaw)
                        .split(",")
                        .filter { it.isNotEmpty() }
                    GoDnsDisplay("custom", "Свой DNS", servers)
                }
                else -> GoDnsDisplay("yandex", "Яндекс DNS", listOf("77.88.8.8", "77.88.8.1"))
            }
        }

        fun goDnsDisplayFromArg(arg: String): GoDnsDisplay {
            val trimmed = arg.trim()
            return when {
                trimmed.startsWith("custom:", ignoreCase = true) ->
                    goDnsDisplay("custom", trimmed.removePrefix("custom:").removePrefix("CUSTOM:"))
                trimmed.startsWith("doh:", ignoreCase = true) ->
                    goDnsDisplay("doh-custom", trimmed.removePrefix("doh:").removePrefix("DOH:"))
                else -> goDnsDisplay(trimmed)
            }
        }

        fun formatGoDnsLogLine(info: GoDnsDisplay): String {
            val servers = if (info.servers.isEmpty()) "не задан" else info.servers.joinToString(", ")
            val proto = if (isDohGoDnsPreset(info.preset)) "DoH" else "UDP/TCP :53"
            return "[КЛИЕНТ] DNS для VK: ${info.title} ($servers) — $proto"
        }

        suspend fun resolveGoDnsArg(context: Context): String {
            awaitMigrations(context)
            val store = SettingsStore(context)
            return store.resolveGoDnsArg()
        }

        suspend fun awaitMigrations(context: Context) {
            if (!migrationStarted) {
                SettingsStore(context.applicationContext)
            }
            migrationReady.await()
        }

        suspend fun resolveVkAnonPath(context: Context): String {
            awaitMigrations(context)
            return normalizeVkAnonPath(SettingsStore(context).vkAnonPath.first())
        }







        private fun scheduleMigrations(store: SettingsStore) {
            if (migrationStarted) return
            synchronized(this) {
                if (migrationStarted) return
                migrationStarted = true
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    migrationMutex.withLock {
                        try {
                            store.migrateSecretsToKeystore()
                            store.migrateLegacyWhitelistMode()
                            store.runVersionMigrations()
                        } finally {
                            if (!migrationReady.isCompleted) {
                                migrationReady.complete(Unit)
                            }
                        }
                    }
                }
            }
        }
    }

    private val dataStore = appContext.dataStore
    private val secureStore = SecureStringStore(appContext)

    init {
        scheduleMigrations(this)
    }

    val peer: Flow<String> = dataStore.data.map { it[PEER] ?: "" }
    val vkHashes: Flow<String> = dataStore.data.map { it[VK_HASHES] ?: "" }
    val localVkHashes: Flow<String> = dataStore.data.map { normalizeVkHashes(it[LOCAL_VK_HASHES] ?: "") }
    val serverVkHashesCache: Flow<String> = dataStore.data.map { normalizeVkHashes(it[SERVER_VK_HASHES_CACHE] ?: "") }
    val serverVkHashesCacheUpdatedAt: Flow<Long> = dataStore.data.map { it[SERVER_VK_HASHES_CACHE_UPDATED_AT] ?: 0L }
    val vkHashSource: Flow<String> = dataStore.data.map { prefs ->
        val source = prefs[VK_HASH_SOURCE]
        normalizeVkHashSource(if (source == null || source == VK_HASH_SOURCE_LOCAL || source == VK_HASH_SOURCE_SERVER) source else prefs[VK_CALL_SOURCE])
    }

    val vkTeamsCreds: Flow<Boolean> = dataStore.data.map { it[VK_TEAMS_CREDS] ?: true }

    suspend fun saveVkTeamsCreds(enabled: Boolean) {
        dataStore.edit { it[VK_TEAMS_CREDS] = enabled }
    }
    val globalVkHashes: Flow<String> = appContext.dataStore.data.map { it[GLOBAL_VK_HASHES] ?: "" }
    val secondaryVkHash: Flow<String> = appContext.dataStore.data.map { it[SECONDARY_VK_HASH] ?: "" }
    val workersPerHash: Flow<Int> = dataStore.data.map { it[WORKERS_PER_HASH] ?: 16 }
    val protocol: Flow<String> = dataStore.data.map { it[PROTOCOL] ?: "udp" }
    val listenPort: Flow<Int> = dataStore.data.map { it[LISTEN_PORT] ?: 9000 }
    val manualPortsEnabled: Flow<Boolean> = dataStore.data.map { it[MANUAL_PORTS_ENABLED] ?: false }
    val serverDtlsPort: Flow<Int> = dataStore.data.map { it[SERVER_DTLS_PORT] ?: 56000 }
    val serverWgPort: Flow<Int> = dataStore.data.map { it[SERVER_WG_PORT] ?: 56001 }
    val serverDirectPort: Flow<Int> = dataStore.data.map { it[SERVER_DIRECT_PORT] ?: 56002 }
    val serverRawPort: Flow<Int> = dataStore.data.map { it[SERVER_RAW_PORT] ?: 56003 }
    val sni: Flow<String> = dataStore.data.map { it[SNI] ?: "" }
    val noDns: Flow<Boolean> = dataStore.data.map { it[NO_DNS] ?: false }
    val transportMode: Flow<TransportMode> = dataStore.data.map { prefs ->
        prefs[TRANSPORT_MODE]?.let(::normalizeTransportMode) ?: run {
            val hasLegacy = prefs[DIRECT_MODE_ENABLED] != null || prefs[TURN_TCP_ENABLED] != null
            if (!hasLegacy) {
                TransportMode.NORMAL
            } else {
                transportModeFromLegacy(
                    prefs[DIRECT_MODE_ENABLED] == true,
                    prefs[TURN_TCP_ENABLED] == true
                )
            }
        }
    }
    val directModeEnabled: Flow<Boolean> = transportMode.map { it.resolveForRuntime().isDirect() }
    val turnTcpEnabled: Flow<Boolean> = transportMode.map { it.resolveForRuntime().isTurnTcp() }
    val userAgent: Flow<String> = dataStore.data.map { it[USER_AGENT] ?: "" }

    val deployIp: Flow<String> = dataStore.data.map { it[DEPLOY_IP] ?: "" }
    val deployLogin: Flow<String> = dataStore.data.map { it[DEPLOY_LOGIN] ?: "" }
    val deployPassword: Flow<String> = dataStore.data.map {
        readSecret(it, DEPLOY_PASSWORD_ENCRYPTED, DEPLOY_PASSWORD)
    }
    val deploySshUseKey: Flow<Boolean> = dataStore.data.map { it[DEPLOY_SSH_USE_KEY] ?: false }
    val deploySshPrivateKey: Flow<String> = dataStore.data.map {
        readSecret(it, DEPLOY_SSH_PRIVATE_KEY_ENCRYPTED, DEPLOY_SSH_PRIVATE_KEY)
    }
    val deploySshKeyPassphrase: Flow<String> = dataStore.data.map {
        readSecret(it, DEPLOY_SSH_KEY_PASSPHRASE_ENCRYPTED, DEPLOY_SSH_KEY_PASSPHRASE)
    }
    val deploySshKeyName: Flow<String> = dataStore.data.map { it[DEPLOY_SSH_KEY_NAME] ?: "" }
    val deploySshPort: Flow<String> = dataStore.data.map { it[DEPLOY_SSH_PORT] ?: "" }
    val deployDns1: Flow<String> = dataStore.data.map { it[DEPLOY_DNS1] ?: "1.1.1.1" }
    val deployDns2: Flow<String> = dataStore.data.map { it[DEPLOY_DNS2] ?: "1.0.0.1" }
    
    val excludedApps: Flow<String> = dataStore.data.map { prefs ->
        packagesForMode(prefs, prefs[IS_WHITELIST] == true)
    }
    val blacklistApps: Flow<String> = dataStore.data.map { prefs -> packagesForMode(prefs, false) }
    val whitelistApps: Flow<String> = dataStore.data.map { prefs -> packagesForMode(prefs, true) }
    
    val detailedLogs: Flow<Boolean> = dataStore.data.map { it[DETAILED_LOGS] ?: false }
    
    // ═══ Пароли и Управление ═══
    val connectionPassword: Flow<String> = dataStore.data.map {
        readSecret(it, CONNECTION_PASSWORD_ENCRYPTED, CONNECTION_PASSWORD)
    }
    val deployMainPassword: Flow<String> = dataStore.data.map {
        readSecret(it, DEPLOY_MAIN_PASSWORD_ENCRYPTED, DEPLOY_MAIN_PASSWORD)
    }
    val deployAdminId: Flow<String> = dataStore.data.map {
        readSecret(it, DEPLOY_ADMIN_ID_ENCRYPTED, DEPLOY_ADMIN_ID)
    }
    val deployBotToken: Flow<String> = dataStore.data.map {
        readSecret(it, DEPLOY_BOT_TOKEN_ENCRYPTED, DEPLOY_BOT_TOKEN)
    }

    // ═══ Proxy Mode ═══
    val proxyMode: Flow<String> = appContext.dataStore.data.map { it[PROXY_MODE] ?: "tun" }
    val proxyHost: Flow<String> = dataStore.data.map { it[PROXY_HOST] ?: "127.0.0.1" }
    val proxyPort: Flow<Int> = dataStore.data.map { it[PROXY_PORT] ?: 1080 }

    // ═══ Captcha Solve Mode ═══
    val captchaMode: Flow<String> = dataStore.data.map { it[CAPTCHA_MODE] ?: "auto" }
    val captchaSolveMethod: Flow<String> = dataStore.data.map { it[CAPTCHA_SOLVE_METHOD] ?: "auto" }
    val vkAuthMode: Flow<String> = dataStore.data.map { it[VK_AUTH_MODE] ?: "anonymous" }
    internal val vkWorkerAccounts: Flow<Boolean> = dataStore.data.map { it[VK_WORKER_ACCOUNTS] ?: false }

    internal suspend fun saveVkWorkerAccounts(enabled: Boolean) {
        dataStore.edit { it[VK_WORKER_ACCOUNTS] = enabled }
    }
    val vkAnonPath: Flow<String> = dataStore.data.map { it[VK_ANON_PATH] ?: "vkcalls" }
    val goDnsPreset: Flow<String> = dataStore.data.map { normalizeGoDnsPreset(it[GO_DNS_PRESET]) }
    val goDnsCustom: Flow<String> = dataStore.data.map { it[GO_DNS_CUSTOM] ?: "" }
    val goDnsDohCustom: Flow<String> = dataStore.data.map { it[GO_DNS_DOH_CUSTOM] ?: "" }
    val obfsMode: Flow<String> = dataStore.data.map { normalizeObfsMode(it[OBFS_MODE]) }
    /** "admin" показывает вкладку Деплой; "user" скрывает. По умолчанию admin. */
    val interfaceRole: Flow<String> = dataStore.data.map {
        if ((it[INTERFACE_ROLE] ?: "user").equals("user", ignoreCase = true)) "user" else "admin"
    }
    val captchaWbvSolveMethod: Flow<String> = dataStore.data.map { it[CAPTCHA_WBV_SOLVE_METHOD] ?: "auto" }

    // ═══ VPN Exclusions Mode ═══
    val isWhitelist: Flow<Boolean> = dataStore.data.map { it[IS_WHITELIST] ?: false }

    internal val splitTunnelSelection = dataStore.data.map { prefs ->
        val whitelist = prefs[IS_WHITELIST] == true
        whitelist to packagesForMode(prefs, whitelist)
    }
    val bypassRoutes: Flow<String> = dataStore.data.map { it[BYPASS_ROUTES] ?: "" }
    val bypassAutoRefresh: Flow<Boolean> = dataStore.data.map { it[BYPASS_AUTO_REFRESH] ?: true }

    // ═══ Theme Mode ═══
    val hasSeenWelcomeDialog: Flow<Boolean> = dataStore.data
        .map { preferences ->
            preferences[HAS_SEEN_WELCOME_DIALOG] ?: false
        }

    suspend fun saveHasSeenWelcomeDialog(hasSeen: Boolean) {
        dataStore.edit { preferences ->
            preferences[HAS_SEEN_WELCOME_DIALOG] = hasSeen
        }
    }

    val themeMode: Flow<String> = dataStore.data.map { it[THEME_MODE] ?: "system" }
    val isDynamicColor: Flow<Boolean> = dataStore.data.map { it[IS_DYNAMIC_COLOR] ?: false }
    val themePalette: Flow<String> = dataStore.data.map { it[THEME_PALETTE] ?: "indigo" }

    val currentProfileId: Flow<String> = dataStore.data.map { it[CURRENT_PROFILE_ID] ?: "" }
    val currentProfileName: Flow<String> = dataStore.data.map { it[CURRENT_PROFILE_NAME] ?: "" }

    val updateLastCheckAt: Flow<Long> = dataStore.data.map { it[UPDATE_LAST_CHECK_AT] ?: 0L }
    internal val checkedAppRelease: Flow<AppReleaseInfo?> = dataStore.data.map {
        decodeCheckedRelease(it[UPDATE_CHECKED_RELEASE])
    }
    val updateLatestVersion: Flow<String> = dataStore.data.map { it[UPDATE_LATEST_VERSION] ?: "" }
    val updateLastError: Flow<String> = dataStore.data.map { it[UPDATE_LAST_ERROR] ?: "" }
    val updateCheckIntervalHours: Flow<Int> = dataStore.data.map { it[UPDATE_CHECK_INTERVAL_HOURS] ?: 24 }
    val updatePostponeUntil: Flow<Long> = dataStore.data.map { it[UPDATE_POSTPONE_UNTIL] ?: 0L }
    val updatePostponeVersion: Flow<String> = dataStore.data.map { it[UPDATE_POSTPONE_VERSION] ?: "" }
    val updateDialogLastShownVersion: Flow<String> = dataStore.data.map { it[UPDATE_DIALOG_LAST_SHOWN_VERSION] ?: "" }
    val updateDialogLastShownAt: Flow<Long> = dataStore.data.map { it[UPDATE_DIALOG_LAST_SHOWN_AT] ?: 0L }
    val updateDialogLastActionVersion: Flow<String> = dataStore.data.map { it[UPDATE_DIALOG_LAST_ACTION_VERSION] ?: "" }
    val updateDialogLastAction: Flow<String> = dataStore.data.map { it[UPDATE_DIALOG_LAST_ACTION] ?: "" }
    val updateDialogLastActionAt: Flow<Long> = dataStore.data.map { it[UPDATE_DIALOG_LAST_ACTION_AT] ?: 0L }
    val updateDownloadState: Flow<AppUpdateDownloadSnapshot> = dataStore.data.map {
        decodeAppUpdateSnapshot(it[UPDATE_DOWNLOAD_STATE])
    }
    val lastServerNotificationId: Flow<Long> = dataStore.data.map { it[LAST_SERVER_NOTIFICATION_ID] ?: 0L }

    val pushEnabled: Flow<Boolean> = dataStore.data.map { it[PUSH_ENABLED] ?: true }
	val pushSubscriptionUpdates: Flow<Boolean> = dataStore.data.map { it[PUSH_SUBSCRIPTION_UPDATES] ?: true }
    val pushSubscriptionReminders: Flow<Boolean> = dataStore.data.map { it[PUSH_SUBSCRIPTION_REMINDERS] ?: true }
    val pushUpdates: Flow<Boolean> = dataStore.data.map { it[PUSH_UPDATES] ?: true }
    val pushSecurity: Flow<Boolean> = dataStore.data.map { it[PUSH_SECURITY] ?: true }
    val pushPromotions: Flow<Boolean> = dataStore.data.map { it[PUSH_PROMOTIONS] ?: false }

    val changelogShownVersionCode: Flow<Int> = dataStore.data.map { it[CHANGELOG_SHOWN_VERSION_CODE] ?: 0 }
    val supportNoticeShownVersionCode: Flow<Int> = dataStore.data.map { it[SUPPORT_NOTICE_SHOWN_VERSION_CODE] ?: 0 }

    // ═══ Поведение ═══
    val autoSwitchToLogs: Flow<Boolean> = dataStore.data.map { it[AUTO_SWITCH_TO_LOGS] ?: false }
    val stopOnWifi: Flow<Boolean> = dataStore.data.map { it[STOP_ON_WIFI] ?: false }
    val sortProfilesByPing: Flow<Boolean> = dataStore.data.map { it[SORT_PROFILES_BY_PING] ?: false }


    val subscriptionAutoRefreshHours: Flow<Int> = dataStore.data.map {
        it[SUB_AUTO_REFRESH_HOURS] ?: DEFAULT_SUB_AUTO_REFRESH_HOURS
    }

    val hideBlockerWarning: Flow<Boolean> = dataStore.data.map { it[HIDE_BLOCKER_WARNING] ?: false }
    val showSpeedGraph: Flow<Boolean> = dataStore.data.map { it[SHOW_SPEED_GRAPH] ?: true }

    suspend fun saveAutoSwitchToLogs(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[AUTO_SWITCH_TO_LOGS] = enabled }
    }

    suspend fun saveBypassAutoRefresh(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[BYPASS_AUTO_REFRESH] = enabled }
    }

    suspend fun saveBypassRoutes(raw: String) {
        dataStore.edit { prefs -> prefs[BYPASS_ROUTES] = raw.trim() }
    }

    suspend fun saveStopOnWifi(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[STOP_ON_WIFI] = enabled }


        suspend fun saveSubscriptionAutoRefreshHours(hours: Int) {
            val normalized = when (hours) {
                SUB_AUTO_REFRESH_NEVER, SUB_AUTO_REFRESH_EVERY_OPEN -> hours
                6, 12, 24 -> hours
                else -> DEFAULT_SUB_AUTO_REFRESH_HOURS
            }
            dataStore.edit { prefs -> prefs[SUB_AUTO_REFRESH_HOURS] = normalized }
        }
    }

    suspend fun saveSortProfilesByPing(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[SORT_PROFILES_BY_PING] = enabled }
    }

    suspend fun saveHideBlockerWarning(hide: Boolean) {
        dataStore.edit { prefs -> prefs[HIDE_BLOCKER_WARNING] = hide }
    }

    suspend fun saveShowSpeedGraph(show: Boolean) {
        dataStore.edit { prefs -> prefs[SHOW_SPEED_GRAPH] = show }
    }

    suspend fun saveThemeMode(mode: String) {
        dataStore.edit { prefs ->
            prefs[THEME_MODE] = mode
        }
    }

    suspend fun saveDynamicColor(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[IS_DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun saveThemePalette(palette: String) {
        dataStore.edit { prefs ->
            prefs[THEME_PALETTE] = palette
        }
    }

    suspend fun saveCurrentProfile(id: String, name: String) {
        dataStore.edit { prefs ->
            prefs[CURRENT_PROFILE_ID] = id
            prefs[CURRENT_PROFILE_NAME] = name
        }
    }

    suspend fun saveCachedSubscriptionStatus(profileId: String, status: CachedSubscriptionStatus) {
        if (profileId.isBlank()) return
        dataStore.edit { prefs ->
            prefs[subCacheMaxDevicesKey(profileId)] = status.maxDevices.coerceAtLeast(1)
            prefs[subCacheBoundDevicesKey(profileId)] = status.boundDevices.coerceAtLeast(0)
            prefs[subCacheActiveDevicesKey(profileId)] = status.activeDevices.coerceAtLeast(0)
            prefs[subCacheCurrentBoundKey(profileId)] = status.isCurrentBound
            prefs[subCacheExpiresAtKey(profileId)] = status.expiresAt.coerceAtLeast(0L)
            prefs[subCacheStatusKey(profileId)] = status.subscriptionStatus
            prefs[subCachePlanKey(profileId)] = status.plan
            prefs[subCacheMainPasswordKey(profileId)] = status.isMainPassword
            prefs[subCacheSavedAtKey(profileId)] = status.savedAt.coerceAtLeast(0L)
            prefs.remove(stringPreferencesKey("sub_cache_devices_$profileId"))
        }
    }

    suspend fun getCachedSubscriptionStatus(profileId: String): CachedSubscriptionStatus? {
        if (profileId.isBlank()) return null
        val prefs = dataStore.data.first()
        val savedAt = prefs[subCacheSavedAtKey(profileId)] ?: 0L
        if (savedAt <= 0L) return null
        val maxDevices = (prefs[subCacheMaxDevicesKey(profileId)] ?: 1).coerceAtLeast(1)
        return CachedSubscriptionStatus(
            maxDevices = maxDevices,
            boundDevices = (prefs[subCacheBoundDevicesKey(profileId)] ?: 0).coerceAtLeast(0),
            activeDevices = (prefs[subCacheActiveDevicesKey(profileId)] ?: 0).coerceAtLeast(0),
            isCurrentBound = prefs[subCacheCurrentBoundKey(profileId)] ?: false,
            expiresAt = (prefs[subCacheExpiresAtKey(profileId)] ?: 0L).coerceAtLeast(0L),
            subscriptionStatus = prefs[subCacheStatusKey(profileId)] ?: "active",
            plan = prefs[subCachePlanKey(profileId)] ?: "",
            isMainPassword = prefs[subCacheMainPasswordKey(profileId)] ?: false,
            savedAt = savedAt,
        )
    }

    internal suspend fun nextAutomaticUpdateCheckAt(intervalMs: Long): Long {
        val prefs = dataStore.data.first()
        return nextUpdateCheckAt(
            lastAttempt = prefs[UPDATE_LAST_CHECK_AT] ?: 0L,
            lastSuccess = prefs[UPDATE_LAST_SUCCESS_AT] ?: 0L,
            intervalMs = intervalMs,
        )
    }

    internal suspend fun saveUpdateCheck(outcome: UpdateCheckOutcome): UpdateCheckOutcome {
        val prefs = dataStore.edit { values ->
            values[UPDATE_LAST_CHECK_AT] = outcome.checkedAt
            values[UPDATE_LAST_ERROR] = outcome.errorMessage
            outcome.release?.let { release ->
                val previous = decodeCheckedRelease(values[UPDATE_CHECKED_RELEASE])
                val legacyNotes = values[UPDATE_CACHED_RELEASE_NOTES].orEmpty()
                    .takeIf { values[UPDATE_CACHED_RELEASE_NOTES_VERSION] == release.versionTag }
                val merged = mergeReleaseInfo(previous, release).let {
                    if (it.releaseNotes.isBlank() && legacyNotes != null) it.copy(releaseNotes = legacyNotes) else it
                }
                values[UPDATE_CHECKED_RELEASE] = encodeCheckedRelease(merged)
                values[UPDATE_LATEST_VERSION] = merged.versionTag
                values[UPDATE_LAST_SUCCESS_AT] = outcome.checkedAt
            }
        }
        if (outcome.release == null) return outcome
        return outcome.copy(release = decodeCheckedRelease(prefs[UPDATE_CHECKED_RELEASE]) ?: outcome.release)
    }

    suspend fun saveUpdateCheckIntervalHours(hours: Int) {
        dataStore.edit { prefs ->
            prefs[UPDATE_CHECK_INTERVAL_HOURS] = hours
        }
    }

    suspend fun saveChangelogShownVersionCode(versionCode: Int) {
        dataStore.edit { prefs ->
            prefs[CHANGELOG_SHOWN_VERSION_CODE] = versionCode
        }
    }

    suspend fun saveSupportNoticeShownVersionCode(versionCode: Int) {
        dataStore.edit { prefs ->
            prefs[SUPPORT_NOTICE_SHOWN_VERSION_CODE] = versionCode
        }
    }

    suspend fun saveUpdatePostpone(version: String, until: Long) {
        dataStore.edit { prefs ->
            prefs[UPDATE_POSTPONE_VERSION] = version
            prefs[UPDATE_POSTPONE_UNTIL] = until
        }
    }

    suspend fun saveUpdateDialogShown(version: String, shownAt: Long) {
        dataStore.edit { prefs ->
            prefs[UPDATE_DIALOG_LAST_SHOWN_VERSION] = version
            prefs[UPDATE_DIALOG_LAST_SHOWN_AT] = shownAt
        }
    }

    suspend fun saveUpdateDialogAction(version: String, action: String, actedAt: Long) {
        dataStore.edit { prefs ->
            prefs[UPDATE_DIALOG_LAST_ACTION_VERSION] = version
            prefs[UPDATE_DIALOG_LAST_ACTION] = action
            prefs[UPDATE_DIALOG_LAST_ACTION_AT] = actedAt
        }
    }

    internal suspend fun replaceUpdateDownloadState(
        expected: AppUpdateDownloadSnapshot,
        replacement: AppUpdateDownloadSnapshot,
    ): Boolean {
        var replaced = false
        dataStore.edit { prefs ->
            if (decodeAppUpdateSnapshot(prefs[UPDATE_DOWNLOAD_STATE]) == expected) {
                prefs[UPDATE_DOWNLOAD_STATE] = encodeAppUpdateSnapshot(replacement)
                replaced = true
            }
        }
        return replaced
    }

    suspend fun saveUpdateDownloadState(snapshot: AppUpdateDownloadSnapshot) {
        dataStore.edit { prefs ->
            val existing = decodeAppUpdateSnapshot(prefs[UPDATE_DOWNLOAD_STATE])
            prefs[UPDATE_DOWNLOAD_STATE] = encodeAppUpdateSnapshot(
                mergeUpdateDownloadSnapshot(existing, snapshot)
            )
        }
    }


    suspend fun clearUpdateDownloadState() {
        dataStore.edit { prefs ->
            prefs.remove(UPDATE_DOWNLOAD_STATE)
        }
    }

    suspend fun getLastServerNotificationId(): Long {
        return dataStore.data.first()[LAST_SERVER_NOTIFICATION_ID] ?: 0L
    }

    suspend fun saveLastServerNotificationId(id: Long) {
        dataStore.edit { prefs ->
            prefs[LAST_SERVER_NOTIFICATION_ID] = id
        }
    }

    suspend fun savePushPreferences(enabled: Boolean, subscriptionUpdates: Boolean, reminders: Boolean, updates: Boolean, security: Boolean, promotions: Boolean) {
        dataStore.edit { p ->
            p[PUSH_ENABLED] = enabled
			p[PUSH_SUBSCRIPTION_UPDATES] = subscriptionUpdates
            p[PUSH_SUBSCRIPTION_REMINDERS] = reminders
            p[PUSH_UPDATES] = updates
            p[PUSH_SECURITY] = security
            p[PUSH_PROMOTIONS] = promotions
        }
    }

    suspend fun save(
        peer: String,
        vkHashes: String,
        secondaryVkHash: String,
        workersPerHash: Int,
        protocol: String,
        listenPort: Int,
        sni: String = "",
        noDns: Boolean = false,
        transportMode: TransportMode? = null
    ) {
        dataStore.edit { prefs ->
            val cleanVkHashes = normalizeVkHashes(vkHashes)

            prefs[PEER] = peer
            prefs[VK_HASHES] = cleanVkHashes
            prefs[SECONDARY_VK_HASH] = secondaryVkHash
            prefs[WORKERS_PER_HASH] = workersPerHash
            prefs[PROTOCOL] = protocol
            prefs[LISTEN_PORT] = listenPort
            prefs[SNI] = sni
            prefs[NO_DNS] = noDns
            transportMode?.let { mode ->
                prefs[TRANSPORT_MODE] = mode.toPersistedValue()
                prefs[DIRECT_MODE_ENABLED] = mode == TransportMode.DIRECT
                prefs[TURN_TCP_ENABLED] = mode == TransportMode.TURN_TCP
            }
        }
    }

    suspend fun saveManualPortsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[MANUAL_PORTS_ENABLED] = enabled
        }
    }

    suspend fun savePorts(serverDtlsPort: Int, serverWgPort: Int, serverDirectPort: Int, serverRawPort: Int, listenPort: Int) {
        dataStore.edit { prefs ->
            prefs[SERVER_DTLS_PORT] = serverDtlsPort
            prefs[SERVER_WG_PORT] = serverWgPort
            prefs[SERVER_DIRECT_PORT] = serverDirectPort
            prefs[SERVER_RAW_PORT] = serverRawPort
            prefs[LISTEN_PORT] = listenPort
        }
    }

    suspend fun saveDirectModeEnabled(enabled: Boolean) {
        saveTransportMode(if (enabled) TransportMode.DIRECT else TransportMode.NORMAL)
    }

    suspend fun saveTurnTcpEnabled(enabled: Boolean) {
        saveTransportMode(if (enabled) TransportMode.TURN_TCP else TransportMode.NORMAL)
    }

    suspend fun saveTransportMode(mode: TransportMode) {
        val normalized = mode.resolveForRuntime().let { if (mode == TransportMode.AUTO) TransportMode.AUTO else it }
        dataStore.edit { prefs ->
            prefs[TRANSPORT_MODE] = normalized.toPersistedValue()
            val runtimeMode = normalized.resolveForRuntime()
            prefs[DIRECT_MODE_ENABLED] = runtimeMode == TransportMode.DIRECT
            prefs[TURN_TCP_ENABLED] = runtimeMode == TransportMode.TURN_TCP
        }
    }

    suspend fun saveUserAgent(ua: String) {
        dataStore.edit { prefs ->
            prefs[USER_AGENT] = ua
        }
    }

    suspend fun saveActiveVkHashes(hashes: String) {
        dataStore.edit { prefs ->
            prefs[VK_HASHES] = normalizeVkHashes(hashes)
        }
    }

    suspend fun saveLocalVkHashes(hashes: String) {
        dataStore.edit { prefs ->
            prefs[LOCAL_VK_HASHES] = normalizeVkHashes(hashes)
        }
    }

    suspend fun saveServerVkHashesCache(hashes: String) {
        dataStore.edit { prefs ->
            prefs[SERVER_VK_HASHES_CACHE] = normalizeVkHashes(hashes)
        }
    }

    suspend fun saveServerVkHashesCacheSnapshot(
        hashes: String,
        updatedAt: Long = System.currentTimeMillis(),
    ): Boolean {
        val normalized = normalizeVkHashes(hashes)
        if (normalized.isBlank()) return false
        dataStore.edit { prefs ->
            prefs[SERVER_VK_HASHES_CACHE] = normalized
            prefs[SERVER_VK_HASHES_CACHE_UPDATED_AT] = updatedAt
        }
        return true
    }

    internal suspend fun saveCallSource(source: String) {
        dataStore.edit { it[VK_HASH_SOURCE] = normalizeVkHashSource(source) }
    }

    suspend fun saveGlobalVkHashes(hashes: String) {
        appContext.dataStore.edit { it[GLOBAL_VK_HASHES] = hashes }
    }

    suspend fun saveDeploy(
        ip: String,
        login: String,
        pass: String,
        sshPort: String,
        dns1: String,
        dns2: String,
        useSshKey: Boolean? = null,
        keyPassphrase: String? = null,
    ) {
        dataStore.edit { prefs ->
            prefs[DEPLOY_IP] = ip
            prefs[DEPLOY_LOGIN] = login
            prefs.putSecret(DEPLOY_PASSWORD_ENCRYPTED, DEPLOY_PASSWORD, pass)
            prefs[DEPLOY_SSH_PORT] = sshPort
            prefs[DEPLOY_DNS1] = dns1
            prefs[DEPLOY_DNS2] = dns2
            useSshKey?.let { prefs[DEPLOY_SSH_USE_KEY] = it }
            keyPassphrase?.let {
                prefs.putSecret(DEPLOY_SSH_KEY_PASSPHRASE_ENCRYPTED, DEPLOY_SSH_KEY_PASSPHRASE, it)
            }
        }
    }

    suspend fun saveDeploySshPrivateKey(keyContent: String, keyName: String) {
        dataStore.edit { prefs ->
            prefs.putSecret(DEPLOY_SSH_PRIVATE_KEY_ENCRYPTED, DEPLOY_SSH_PRIVATE_KEY, keyContent)
            prefs[DEPLOY_SSH_KEY_NAME] = keyName
            prefs[DEPLOY_SSH_USE_KEY] = true
        }
    }

    suspend fun clearDeploySshPrivateKey() {
        dataStore.edit { prefs ->
            prefs.remove(DEPLOY_SSH_PRIVATE_KEY_ENCRYPTED)
            prefs.remove(DEPLOY_SSH_PRIVATE_KEY)
            prefs.remove(DEPLOY_SSH_KEY_NAME)
        }
    }

    suspend fun saveExcludedApps(packages: String) {
        dataStore.edit { prefs ->
            val isWhitelist = prefs[IS_WHITELIST] == true
            val normalizedPackages = normalizePackageList(packages)
            prefs.putPackagesForMode(normalizedPackages, isWhitelist)
            prefs[EXCLUDED_APPS] = normalizedPackages
            prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] = true
            prefs[SPLIT_TUNNEL_MODE_LISTS_MIGRATED] = true
        }
    }
    
    suspend fun saveDetailedLogs(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[DETAILED_LOGS] = enabled
        }
    }
    
    // ═══ Сохранение пароля подключения ═══
    suspend fun saveConnectionPassword(password: String) {
        dataStore.edit { prefs ->
            prefs.putSecret(CONNECTION_PASSWORD_ENCRYPTED, CONNECTION_PASSWORD, password)
        }
    }
    
    // ═══ Сохранение секретов деплоя ═══
    suspend fun saveDeploySecrets(mainPass: String, adminId: String, botToken: String, sshPort: String) {
        dataStore.edit { prefs ->
            prefs.putSecret(DEPLOY_MAIN_PASSWORD_ENCRYPTED, DEPLOY_MAIN_PASSWORD, mainPass)
            prefs.putSecret(DEPLOY_ADMIN_ID_ENCRYPTED, DEPLOY_ADMIN_ID, adminId)
            prefs.putSecret(DEPLOY_BOT_TOKEN_ENCRYPTED, DEPLOY_BOT_TOKEN, botToken)
            prefs[DEPLOY_SSH_PORT] = sshPort
        }
    }

    // ═══ Сохранение proxy mode ═══
    suspend fun saveProxyMode(mode: String, host: String, port: Int) {
        dataStore.edit { prefs ->
            prefs[PROXY_MODE] = mode
            prefs[PROXY_HOST] = host
            prefs[PROXY_PORT] = port
        }
    }

    // ═══ Сохранение режима обхода капчи ═══
    suspend fun saveCaptchaMode(mode: String) {
        dataStore.edit { prefs ->
            prefs[CAPTCHA_MODE] = mode
        }
    }

    suspend fun saveCaptchaSolveMethod(method: String) {
        dataStore.edit { prefs ->
            prefs[CAPTCHA_SOLVE_METHOD] = method
        }
    }

    suspend fun saveVkAuthMode(mode: String) {
        val normalized = if (mode.equals("anonymous", ignoreCase = true)) "anonymous" else "account"
        dataStore.edit { prefs ->
            prefs[VK_AUTH_MODE] = normalized
        }
    }

    suspend fun saveVkAnonPath(path: String) {
        val normalized = if (path.equals("legacy", ignoreCase = true)) "legacy" else "vkcalls"
        dataStore.edit { prefs ->
            prefs[VK_ANON_PATH] = normalized
        }
    }

    suspend fun saveGoDnsPreset(preset: String) {
        saveGoDns(preset, null)
    }

    suspend fun saveGoDns(preset: String, custom: String? = null, dohCustom: String? = null) {
        dataStore.edit { prefs ->
            val normalizedPreset = normalizeGoDnsPreset(preset)
            prefs[GO_DNS_PRESET] = normalizedPreset
            if (custom != null) {
                prefs[GO_DNS_CUSTOM] = normalizeGoDnsServers(custom)
            }
            if (dohCustom != null) {
                prefs[GO_DNS_DOH_CUSTOM] = normalizeGoDnsDohUrls(dohCustom)
            }
        }
    }

    suspend fun saveObfsMode(mode: String) {
        dataStore.edit { prefs ->
            prefs[OBFS_MODE] = normalizeObfsMode(mode)
        }
    }

    suspend fun saveInterfaceRole(role: String) {
        val normalized = if (role.equals("user", ignoreCase = true)) "user" else "admin"
        dataStore.edit { prefs ->
            prefs[INTERFACE_ROLE] = normalized
        }
    }

    suspend fun resolveGoDnsArg(): String {
        val preset = normalizeGoDnsPreset(goDnsPreset.first())
        return when (preset) {
            "custom" -> {
                val servers = normalizeGoDnsServers(goDnsCustom.first())
                if (servers.isNotEmpty()) "custom:$servers" else "yandex"
            }
            "doh-custom" -> {
                val urls = normalizeGoDnsDohUrls(goDnsDohCustom.first())
                if (urls.isNotEmpty()) "doh:$urls" else "doh-yandex"
            }
            else -> preset
        }
    }

    suspend fun saveWbvCaptchaSolveMethod(method: String) {
        dataStore.edit { prefs ->
            prefs[CAPTCHA_WBV_SOLVE_METHOD] = method
            if (prefs[CAPTCHA_MODE] == "wv") {
                prefs[CAPTCHA_SOLVE_METHOD] = method
            }
        }
    }

    // ═══ Сохранение режима списка (ЧС/БС) ═══
    suspend fun saveIsWhitelist(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[IS_WHITELIST] = enabled
            prefs[EXCLUDED_APPS] = packagesForMode(prefs, enabled)
            prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] = true
            prefs[SPLIT_TUNNEL_MODE_LISTS_MIGRATED] = true
        }
    }

    // Атомарное переключение режима с подгрузкой набора для выбранного списка.
    suspend fun saveExceptionsMode(isWhitelist: Boolean) {
        dataStore.edit { prefs ->
            prefs[IS_WHITELIST] = isWhitelist
            prefs[EXCLUDED_APPS] = packagesForMode(prefs, isWhitelist)
            prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] = true
            prefs[SPLIT_TUNNEL_MODE_LISTS_MIGRATED] = true
        }
    }

    suspend fun saveExcludedAppsForMode(packages: String, isWhitelist: Boolean) {
        dataStore.edit { prefs ->
            val normalizedPackages = normalizePackageList(packages)
            prefs.putPackagesForMode(normalizedPackages, isWhitelist)
            if ((prefs[IS_WHITELIST] == true) == isWhitelist) {
                prefs[EXCLUDED_APPS] = normalizedPackages
            }
            prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] = true
            prefs[SPLIT_TUNNEL_MODE_LISTS_MIGRATED] = true
        }
    }

    suspend fun migrateLegacyWhitelistMode() {
        val currentPrefs = dataStore.data.first()
        val whitelistMigrated = currentPrefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] == true
        val modeListsMigrated = currentPrefs[SPLIT_TUNNEL_MODE_LISTS_MIGRATED] == true
        if (whitelistMigrated && modeListsMigrated) return

        val hasLegacyWhitelist = !whitelistMigrated && currentPrefs[IS_WHITELIST] == true
        val installedApps = if (hasLegacyWhitelist) installedSplitTunnelPackages() else emptySet()
        dataStore.edit { prefs ->
            if (prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] != true && prefs[IS_WHITELIST] == true) {
                val legacyExcluded = prefs[EXCLUDED_APPS]
                    ?.split(",")
                    ?.filter { it.isNotEmpty() }
                    ?.toSet()
                    ?: emptySet()
                prefs[EXCLUDED_APPS] = (installedApps - legacyExcluded).sorted().joinToString(",")
            }

            if (prefs[SPLIT_TUNNEL_MODE_LISTS_MIGRATED] != true) {
                val isWhitelist = prefs[IS_WHITELIST] == true
                val legacyPackages = normalizePackageList(prefs[EXCLUDED_APPS] ?: "")
                if (isWhitelist) {
                    if (prefs[WHITELISTED_APPS] == null) {
                        prefs[WHITELISTED_APPS] = legacyPackages
                    }
                } else {
                    if (prefs[BLACKLISTED_APPS] == null) {
                        prefs[BLACKLISTED_APPS] = legacyPackages
                    }
                }
                prefs[SPLIT_TUNNEL_MODE_LISTS_MIGRATED] = true
            }

            prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] = true
            prefs[EXCLUDED_APPS] = packagesForMode(prefs, prefs[IS_WHITELIST] == true)
        }
    }

    private fun installedSplitTunnelPackages(): Set<String> {
        return runCatching {
            appContext.packageManager
                .getInstalledApplications(PackageManager.GET_META_DATA)
                .map { it.packageName }
                .filter {
                    it != appContext.packageName &&
                        !it.contains("vkontakte") &&
                        !it.contains("vk.calls")
                }
                .toSet()
        }.getOrDefault(emptySet())
    }

    private fun packagesForMode(
        prefs: Preferences,
        isWhitelist: Boolean
    ): String {
        return normalizePackageList(
            prefs[if (isWhitelist) WHITELISTED_APPS else BLACKLISTED_APPS]
        )
    }

    private fun MutablePreferences.putPackagesForMode(
        packages: String,
        isWhitelist: Boolean
    ) {
        this[if (isWhitelist) WHITELISTED_APPS else BLACKLISTED_APPS] = normalizePackageList(packages)
    }

    private fun normalizePackageList(packages: String?): String {
        return packages
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.sorted()
            ?.joinToString(",")
            .orEmpty()
    }

    private suspend fun migrateSecretsToKeystore() {
        dataStore.edit { prefs ->
            prefs.migrateSecret(DEPLOY_PASSWORD_ENCRYPTED, DEPLOY_PASSWORD)
            prefs.migrateSecret(CONNECTION_PASSWORD_ENCRYPTED, CONNECTION_PASSWORD)
            prefs.migrateSecret(DEPLOY_MAIN_PASSWORD_ENCRYPTED, DEPLOY_MAIN_PASSWORD)
            prefs.migrateSecret(DEPLOY_ADMIN_ID_ENCRYPTED, DEPLOY_ADMIN_ID)
            prefs.migrateSecret(DEPLOY_BOT_TOKEN_ENCRYPTED, DEPLOY_BOT_TOKEN)
        }
    }

    private suspend fun runVersionMigrations() {
        val currentCode = BuildConfig.VERSION_CODE
        dataStore.edit { prefs ->
            prefs.remove(booleanPreferencesKey("own_turn_enabled"))
            prefs.remove(stringPreferencesKey("own_turn_config_encrypted"))
            prefs.remove(stringPreferencesKey("ok_call_pool_encrypted"))
            prefs.remove(stringPreferencesKey("ok_call_source"))
            prefs.remove(stringPreferencesKey("ok_server_calls_cache"))
            if (prefs[VK_HASH_SOURCE_SPLIT_MIGRATED] != true) {
                val legacyHashes = normalizeVkHashes(prefs[VK_HASHES] ?: "")
                if (legacyHashes.isNotEmpty() && prefs[LOCAL_VK_HASHES].isNullOrBlank()) {
                    prefs[LOCAL_VK_HASHES] = legacyHashes
                }
                prefs[VK_HASH_SOURCE_SPLIT_MIGRATED] = true
            }
            if (prefs[TRANSPORT_MODE].isNullOrBlank()) {
                val hasLegacy = prefs[DIRECT_MODE_ENABLED] != null || prefs[TURN_TCP_ENABLED] != null
                prefs[TRANSPORT_MODE] = if (!hasLegacy) {
                    TransportMode.NORMAL.toPersistedValue()
                } else {
                    transportModeFromLegacy(
                        prefs[DIRECT_MODE_ENABLED] == true,
                        prefs[TURN_TCP_ENABLED] == true
                    ).toPersistedValue()
                }
            }
            when (normalizeTransportMode(prefs[TRANSPORT_MODE])) {
                TransportMode.DIRECT -> {
                    prefs[DIRECT_MODE_ENABLED] = true
                    prefs[TURN_TCP_ENABLED] = false
                }
                TransportMode.TURN_TCP -> {
                    prefs[DIRECT_MODE_ENABLED] = false
                    prefs[TURN_TCP_ENABLED] = true
                }
                TransportMode.RAW_TUN -> {
                    prefs[DIRECT_MODE_ENABLED] = false
                    prefs[TURN_TCP_ENABLED] = false
                }
                TransportMode.AUTO, TransportMode.NORMAL -> {
                    prefs[DIRECT_MODE_ENABLED] = false
                    prefs[TURN_TCP_ENABLED] = false
                }
            }
            val lastSeen = prefs[LAST_SEEN_VERSION_CODE] ?: 0
            if (currentCode <= lastSeen) {
                return@edit
            }
            if (lastSeen < VKCALLS_FORCE_MIGRATION_VERSION && currentCode >= VKCALLS_FORCE_MIGRATION_VERSION) {
                prefs[VK_ANON_PATH] = "vkcalls"
            }
            prefs[LAST_SEEN_VERSION_CODE] = currentCode
        }
    }

    private fun readSecret(
        prefs: Preferences,
        encryptedKey: Preferences.Key<String>,
        legacyKey: Preferences.Key<String>
    ): String {
        val encrypted = prefs[encryptedKey]
        val fromSecure = secureStore.decrypt(encrypted)
        if (!fromSecure.isNullOrEmpty()) return fromSecure

        if (!encrypted.isNullOrBlank() && !encrypted.startsWith("v1:")) {
            return encrypted
        }

        if (legacyKey != encryptedKey) {
            return prefs[legacyKey] ?: ""
        }

        return ""
    }

    private fun MutablePreferences.putSecret(
        encryptedKey: Preferences.Key<String>,
        legacyKey: Preferences.Key<String>,
        value: String
    ) {
        if (value.isBlank()) {
            remove(encryptedKey)
            if (legacyKey != encryptedKey) remove(legacyKey)
        } else {
            this[encryptedKey] = secureStore.encrypt(value)
            // Важно: для SSH-ключа encryptedKey == legacyKey — нельзя remove после записи.
if (legacyKey != encryptedKey) {
    remove(legacyKey)
}
        }
    }

    private fun MutablePreferences.migrateSecret(
        encryptedKey: Preferences.Key<String>,
        legacyKey: Preferences.Key<String>
    ) {
        val legacyValue = this[legacyKey]
        val encryptedValue = this[encryptedKey]
        if (!encryptedValue.isNullOrBlank()) {
            remove(legacyKey)
            return
        }
        if (!legacyValue.isNullOrBlank()) {
            runCatching {
                this[encryptedKey] = secureStore.encrypt(legacyValue)
                remove(legacyKey)
            }
        }
    }
}

/** Извлекает хеш из VK ссылки */
fun stripVkUrlStatic(input: String): String {
    var s = input.trim()
    val lower = s.lowercase()
    val prefixes = listOf(
        "https://vk.com/call/join/",
        "http://vk.com/call/join/",
        "https://m.vk.com/call/join/",
        "http://m.vk.com/call/join/",
        "https://vk.ru/call/join/",
        "http://vk.ru/call/join/",
        "https://m.vk.ru/call/join/",
        "http://m.vk.ru/call/join/",
        "m.vk.com/call/join/",
        "vk.com/call/join/",
        "m.vk.ru/call/join/",
        "vk.ru/call/join/"
    )
    for (prefix in prefixes) {
        if (lower.startsWith(prefix)) {
            s = s.substring(prefix.length)
            break
        }
    }
    val qIdx = s.indexOf('?')
    if (qIdx != -1) s = s.substring(0, qIdx)
    val hIdx = s.indexOf('#')
    if (hIdx != -1) s = s.substring(0, hIdx)
    return s.trimEnd('/')
}
