package com.wdtt.client

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class ManualCaptchaStage {
    WAITING_TO_OPEN,
    LOADING,
    WAITING_FOR_USER,
    LOAD_FAILED,
    SUCCEEDED,
    CANCELLED,
    FAILED,
    TIMED_OUT,
}

internal enum class ManualCaptchaLoadError {
    NETWORK,
    PAGE,
}

internal enum class ManualCaptchaEnd(val protocolError: String, val message: String) {
    USER_CANCELLED("cancelled", "Пользователь отменил проверку VK"),
    INTERRUPTED("cancelled", "Подключение было остановлено"),
    TIMED_OUT("timeout", "Истекло время проверки VK"),
    REJECTED("manual verification rejected", "VK вернул ошибку проверки"),
    BUSY("manual verification busy", "Другая проверка VK уже открыта"),
}

internal sealed interface ManualCaptchaResult {
    class Success(val token: String) : ManualCaptchaResult
    data class Failure(val reason: ManualCaptchaEnd) : ManualCaptchaResult
}

internal data class ManualCaptchaScreenState(
    val stage: ManualCaptchaStage = ManualCaptchaStage.WAITING_TO_OPEN,
    val attempt: Long = 0,
    val loadError: ManualCaptchaLoadError? = null,
)

internal class ManualCaptchaSession {
    private val outcome = CompletableDeferred<ManualCaptchaResult>()
    private val screen = MutableStateFlow(ManualCaptchaScreenState())
    val state = screen.asStateFlow()
    val isPending: Boolean get() = !outcome.isCompleted

    @Synchronized
    fun open(): Boolean {
        val current = screen.value
        if (current.stage != ManualCaptchaStage.WAITING_TO_OPEN) return false
        if (current.loadError == null) startLoading()
        else screen.value = current.copy(stage = ManualCaptchaStage.LOAD_FAILED)
        return true
    }

    @Synchronized
    fun retry(attempt: Long): Boolean {
        val current = screen.value
        if (current.attempt != attempt || current.stage != ManualCaptchaStage.LOAD_FAILED) return false
        startLoading()
        return true
    }

    private fun startLoading() {
        screen.value = ManualCaptchaScreenState(ManualCaptchaStage.LOADING, screen.value.attempt + 1)
    }

    @Synchronized
    fun pageStarted(attempt: Long): Boolean {
        if (!isPageActive(attempt)) return false
        screen.value = screen.value.copy(stage = ManualCaptchaStage.LOADING)
        return true
    }

    @Synchronized
    fun pageReady(attempt: Long): Boolean {
        if (!isPageActive(attempt)) return false
        screen.value = screen.value.copy(stage = ManualCaptchaStage.WAITING_FOR_USER)
        return true
    }

    @Synchronized
    fun pageFailed(attempt: Long, reason: ManualCaptchaLoadError) {
        if (isPageActive(attempt)) {
            screen.value = screen.value.copy(stage = ManualCaptchaStage.LOAD_FAILED, loadError = reason)
        }
    }

    @Synchronized
    fun pageVerified(attempt: Long, token: String) {
        if (isPageActive(attempt) && token.isNotBlank() && token.none { it == '\n' || it == '\r' }) {
            finish(ManualCaptchaResult.Success(token), ManualCaptchaStage.SUCCEEDED)
        }
    }

    @Synchronized
    fun pageRejected(attempt: Long) {
        if (isPageActive(attempt)) end(ManualCaptchaEnd.REJECTED)
    }

    @Synchronized
    fun pageCancelled(attempt: Long) {
        if (isPageActive(attempt)) end(ManualCaptchaEnd.USER_CANCELLED)
    }

    @Synchronized
    fun windowRecreated() {
        if (isPending) {
            screen.value = screen.value.copy(stage = ManualCaptchaStage.WAITING_TO_OPEN)
        }
    }

    @Synchronized
    fun end(reason: ManualCaptchaEnd) {
        val stage = when (reason) {
            ManualCaptchaEnd.USER_CANCELLED, ManualCaptchaEnd.INTERRUPTED -> ManualCaptchaStage.CANCELLED
            ManualCaptchaEnd.TIMED_OUT -> ManualCaptchaStage.TIMED_OUT
            else -> ManualCaptchaStage.FAILED
        }
        finish(ManualCaptchaResult.Failure(reason), stage)
    }

    suspend fun awaitResult(): ManualCaptchaResult = outcome.await()

    private fun isPageActive(attempt: Long): Boolean {
        val current = screen.value
        return isPending && current.attempt == attempt &&
            (current.stage == ManualCaptchaStage.LOADING || current.stage == ManualCaptchaStage.WAITING_FOR_USER)
    }

    private fun finish(result: ManualCaptchaResult, stage: ManualCaptchaStage) {
        if (!isPending) return
        screen.value = screen.value.copy(stage = stage)
        outcome.complete(result)
    }
}
