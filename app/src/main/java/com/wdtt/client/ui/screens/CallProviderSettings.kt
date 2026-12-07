package com.wdtt.client.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

import com.wdtt.client.SettingsStore
import com.wdtt.client.VkAuthWebViewManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

internal enum class SettingsPage {
    GENERAL,
    VK,
}

internal enum class ServerListsPage {
    PICKER,
    VK,
}

@Composable
internal fun VkWorkerAccountsSettings(store: SettingsStore, enabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val selected by store.vkWorkerAccounts.collectAsStateWithLifecycle(initialValue = false)
    val supported = remember { VkAuthWebViewManager.supportsWorkerAccounts() }
    var ready by remember { mutableStateOf(VkAuthWebViewManager.readyWorkerSlots()) }
    var loggingIn by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val editable = enabled && !loggingIn
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Несколько аккаунтов VK", modifier = Modifier.weight(1f))
        Switch(
            checked = selected,
            enabled = editable && (supported || selected),
            onCheckedChange = { value -> scope.launch { store.saveVkWorkerAccounts(value) } },
        )
    }
    if (!selected) return
    if (!supported) {
        Text("Для отдельных аккаунтов обновите Android System WebView.")
        return
    }
    Text("До ${SettingsStore.VK_ACCOUNT_MAX_WORKERS} потоков на аккаунт. Войдите в разные аккаунты VK.")
    for (slot in 1..SettingsStore.MAX_VK_WORKER_ACCOUNTS) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Аккаунт $slot", modifier = Modifier.weight(1f))
            if (slot in ready) {
                TextButton(enabled = editable, onClick = {
                    scope.launch {
                        VkAuthWebViewManager.removeWorkerSession(slot)
                        ready = VkAuthWebViewManager.readyWorkerSlots()
                        status = null
                    }
                }) { Text("Выйти") }
            } else {
                TextButton(enabled = editable, onClick = {
                    scope.launch {
                        status = null
                        loggingIn = true
                        try {
                            val result = VkAuthWebViewManager.loginOnly(context, workerSlot = slot)
                            ready = VkAuthWebViewManager.readyWorkerSlots()
                            if (result.isFailure || slot !in ready) status = "Не удалось сохранить вход для аккаунта $slot"
                        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                            status = "Время входа для аккаунта $slot истекло"
                        } finally {
                            loggingIn = false
                        }
                    }
                }) { Text("Войти") }
            }
        }
    }
    status?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
internal fun InvitationSourcePicker(local: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Источник приглашений", style = MaterialTheme.typography.titleSmall)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf(false to "С сервера", true to "Локальные").forEachIndexed { index, (isLocal, title) ->
                SegmentedButton(
                    selected = local == isLocal,
                    enabled = enabled,
                    onClick = { onChange(isLocal) },
                    shape = SegmentedButtonDefaults.itemShape(index, count = 2),
                ) { Text(title) }
            }
        }
    }
}
