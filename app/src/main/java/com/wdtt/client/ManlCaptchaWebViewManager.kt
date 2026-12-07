package com.wdtt.client

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.core.app.NotificationCompat
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

object ManlCaptchaWebViewManager {
    // У Go-клиента есть 60 секунд на ручную проверку и доставку ответа.
    private const val CAPTCHA_TIMEOUT_MS = 55_000L
    private const val NOTIFICATION_ID = 9001
    private const val CHANNEL_ID = "captcha_channel"
    internal const val EXTRA_REQUEST_ID = "captchaRequestId"

    internal class Challenge(val id: String, val redirectUri: String, val process: Process) {
        val screen = ManualCaptchaSession()
        var openedAutomatically = false
    }

    private val captchaMutex = Mutex()
    private val pending = AtomicReference<Challenge?>(null)
    private var activeActivity: ManlCaptchaActivity? = null
    val isCaptchaPending: Boolean get() = currentChallenge() != null

    fun checkAndShowPendingCaptcha(context: Context) {
        val challenge = currentChallenge() ?: return
        if (challenge.openedAutomatically || activeActivity != null) return
        challenge.openedAutomatically = true
        try {
            context.startActivity(openIntent(context, challenge.id))
        } catch (_: IllegalStateException) {
            challenge.openedAutomatically = false
            showCaptchaNotification(context, challenge.id)
        }
    }

    fun cancelCaptcha(process: Process) {
        currentChallenge()?.takeIf { it.process === process }?.screen?.end(ManualCaptchaEnd.INTERRUPTED)
    }

    private fun currentChallenge() = pending.get()?.takeIf { it.screen.isPending }

    private fun openIntent(context: Context, id: String) = Intent(context, ManlCaptchaActivity::class.java).apply {
        data = Uri.fromParts("hoplet-captcha", id, null)
        putExtra(EXTRA_REQUEST_ID, id)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
    }

    private fun showCaptchaNotification(context: Context, id: String) {
        if (!NotificationHelper.areNotificationsEnabled(context)) return

        NotificationHelper.ensureAuxChannel(
            context,
            CHANNEL_ID,
            "Уведомления защиты (Капча)",
            "Запросы капчи VK при подключении",
        )
        
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val openPendingIntent = PendingIntent.getActivity(
            context, 0, openIntent(context, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val cancelIntent = Intent(context, CaptchaCancelReceiver::class.java).apply {
            data = Uri.fromParts("hoplet-captcha", id, null)
            putExtra(EXTRA_REQUEST_ID, id)
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            context, 1, cancelIntent, PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Требуется подтверждение капчи")
            .setContentText("ВК запросил проверку безопасности. Нажмите для решения.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openPendingIntent)
            .setAutoCancel(true)
            .addAction(0, "Отменить и выключить", cancelPendingIntent)
            .build()

        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun clearCaptchaNotification(context: Context) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID)
    }

    internal suspend fun solveCaptcha(context: Context, redirectUri: String, process: Process): ManualCaptchaResult {
        if (!captchaMutex.tryLock()) return ManualCaptchaResult.Failure(ManualCaptchaEnd.BUSY)
        val challenge = Challenge(UUID.randomUUID().toString(), redirectUri, process)
        return try {
            val result = withTimeoutOrNull(CAPTCHA_TIMEOUT_MS) {
                withContext(Dispatchers.Main.immediate) {
                    pending.set(challenge)
                    when {
                        !process.isAlive -> challenge.screen.end(ManualCaptchaEnd.INTERRUPTED)
                        MainActivity.isForeground -> checkAndShowPendingCaptcha(context)
                        else -> showCaptchaNotification(context, challenge.id)
                    }
                }
                challenge.screen.awaitResult()
            }
            result ?: run {
                challenge.screen.end(ManualCaptchaEnd.TIMED_OUT)
                challenge.screen.awaitResult()
            }
        } finally {
            try {
                challenge.screen.end(ManualCaptchaEnd.INTERRUPTED)
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    if (pending.compareAndSet(challenge, null)) {
                        clearCaptchaNotification(context)
                        activeActivity?.finish()
                        activeActivity = null
                    }
                }
            } finally {
                captchaMutex.unlock()
            }
        }
    }

    internal fun attachActivity(activity: ManlCaptchaActivity, id: String): Challenge? {
        val challenge = currentChallenge()?.takeIf { it.id == id } ?: return null
        if (activeActivity != null || !challenge.screen.open()) return null
        challenge.openedAutomatically = true
        activeActivity = activity
        clearCaptchaNotification(activity)
        return challenge
    }

    internal fun detachActivity(activity: ManlCaptchaActivity, id: String) {
        if (activeActivity !== activity) return
        activeActivity = null
        val challenge = currentChallenge()?.takeIf { it.id == id } ?: return
        when {
            activity.isChangingConfigurations -> challenge.screen.windowRecreated()
            activity.isFinishing -> challenge.screen.end(ManualCaptchaEnd.USER_CANCELLED)
            else -> challenge.screen.end(ManualCaptchaEnd.INTERRUPTED)
        }
    }

    internal fun cancelFromUi(id: String) {
        currentChallenge()?.takeIf { it.id == id }?.screen?.end(ManualCaptchaEnd.USER_CANCELLED)
    }
}

class ManlCaptchaActivity : ComponentActivity() {
    private var challengeId = ""
    private val interceptorJSCode = """
        (function() {
            if (window.__wdtt_interceptor_installed) return;
            window.__wdtt_interceptor_installed = true;

            const origFetch = window.fetch;
            window.fetch = async function() {
                const args = arguments;
                const url = args[0] || '';
                if (typeof url === 'string' && url.includes('captchaNotRobot.check')) {
                    const response = await origFetch.apply(this, args);
                    const clone = response.clone();
                    try {
                        const data = await clone.json();
                        if (data.response && data.response.success_token) {
                            window.WdttCaptcha.onSuccess(data.response.success_token);
                        } else if (data.error) {
                            window.WdttCaptcha.onError(JSON.stringify(data.error));
                        }
                    } catch(e) {}
                    return response;
                }
                return origFetch.apply(this, args);
            };
            
            const origXHROpen = XMLHttpRequest.prototype.open;
            const origXHRSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.open = function(method, url) {
                this._wdtt_url = url;
                return origXHROpen.apply(this, arguments);
            };
            XMLHttpRequest.prototype.send = function() {
                const xhr = this;
                if (xhr._wdtt_url && xhr._wdtt_url.includes('captchaNotRobot.check')) {
                    xhr.addEventListener('load', function() {
                        try {
                            const data = JSON.parse(xhr.responseText);
                            if (data.response && data.response.success_token) {
                                window.WdttCaptcha.onSuccess(data.response.success_token);
                            } else if (data.error) {
                                window.WdttCaptcha.onError(JSON.stringify(data.error));
                            }
                        } catch(e) {}
                    });
                }
                return origXHRSend.apply(this, arguments);
            };
        })();
    """.trimIndent()

    private val hideElementsJSCode = """
        (function() {
            // Перехватываем клик по нативному крестику ВК, чтобы закрывать Android Activity и останавливать туннель
            document.addEventListener('click', function(e) {
                if (e.target.closest('.vkc__ModalCardBase-module__dismiss')) {
                    window.WdttCaptcha.onCancelAndStop();
                }
            });

            const style = document.createElement('style');
            style.innerHTML = `
                /* Скрываем серый фон, лого, id, ссылку и кнопку АУДИО (крестик ВК оставляем!) */
                .vkc__VisuallyHiddenModalOverlay-module__host,
                .vkc__ModalOverlay-module__host,
                .vkc__KaleidoscopeScreen-module__logoBlock,
                .vkc__KaleidoscopeScreen-module__captchaId,
                .vkc__SliderCaptcha-module__descriptionLink,
                .vkc__SliderCaptcha-module__changeTypeButton {
                    display: none !important;
                }
                
                /* Основной фон вокруг окна - прозрачный прозрачным, убираем тени */
                body, html, .vkc__ModalCard-module__host, .vkc__AppRoot-module__host, .vkui__root {
                    background: transparent !important;
                    box-shadow: none !important;
                }
                
                /* Сама карточка (окно) - фон чёрный */
                .vkc__ModalCardBase-module__container {
                    background: #000000 !important;
                    box-shadow: none !important;
                }

                /* Стилизуем крестик ВК: левее, меньше, красный */
                .vkc__ModalCardBase-module__dismiss {
                    color: #ef4444 !important;
                    transform: scale(0.8) translateX(-12px) !important;
                }
                .vkc__ModalCardBase-module__dismiss svg {
                    fill: #ef4444 !important;
                }

                /* Текст "Обновить" и описание капчи делаем белыми */
                .vkc__RefreshButton-module__text,
                .vkc__SliderCaptcha-module__description {
                    color: #ffffff !important;
                }

                /* Поле (трек), где нужно потянуть вправо - делаем белым */
                .vkc__SwipeButton-module__track {
                    background-color: #ffffff !important;
                }

                /* Текст "Потяните вправо" внутри трека - делаем синим */
                .vkc__SwipeButton-module__track span {
                    color: #0000FF !important;
                }
            `;
            document.head.appendChild(style);
        })();
    """.trimIndent()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        challengeId = intent.getStringExtra(ManlCaptchaWebViewManager.EXTRA_REQUEST_ID) ?: return finish()
        val challenge = ManlCaptchaWebViewManager.attachActivity(this, challengeId) ?: return finish()

        setContent {
            WDTTTheme {
                val state by challenge.screen.state.collectAsStateWithLifecycle()
                val cancel = { challenge.screen.end(ManualCaptchaEnd.USER_CANCELLED) }
                BackHandler(onBack = cancel)

                Column(Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Проверка безопасности VK", modifier = Modifier.weight(1f))
                        IconButton(onClick = cancel) {
                            Icon(Icons.Default.Close, contentDescription = "Отменить подключение")
                        }
                    }
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        when (state.stage) {
                            ManualCaptchaStage.LOADING, ManualCaptchaStage.WAITING_FOR_USER -> {
                                val attempt = state.attempt
                                key(attempt) {
                                    AndroidView(
                                        factory = { context -> createCaptchaView(context, challenge, attempt) },
                                        onRelease = ::releaseCaptchaView,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                if (state.stage == ManualCaptchaStage.LOADING) CircularProgressIndicator()
                            }

                            ManualCaptchaStage.LOAD_FAILED -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (state.loadError == ManualCaptchaLoadError.NETWORK) "Сеть недоступна. Проверьте подключение."
                                    else "Страница проверки VK недоступна.",
                                )
                                val attempt = state.attempt
                                TextButton(onClick = { challenge.screen.retry(attempt) }) {
                                    Text("Загрузить снова")
                                    }
                            }

                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    @Suppress("SetJavaScriptEnabled")
    private fun createCaptchaView(
        context: Context,
        challenge: ManlCaptchaWebViewManager.Challenge,
        attempt: Long,
    ) = WebView(context).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            blockNetworkLoads = false
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = VkCaptchaWebViewUa.randomDesktop()
        }

        addJavascriptInterface(object {
            @JavascriptInterface
            fun onSuccess(token: String) = challenge.screen.pageVerified(attempt, token)

            @JavascriptInterface
            @Suppress("UNUSED_PARAMETER")
            fun onError(err: String) = challenge.screen.pageRejected(attempt)

            @JavascriptInterface
            fun onCancelAndStop() = challenge.screen.pageCancelled(attempt)
        }, "WdttCaptcha")

        webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                if (challenge.screen.pageStarted(attempt)) view?.evaluateJavascript(interceptorJSCode, null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (view == null || view.url != url || !challenge.screen.pageReady(attempt)) return
                view.evaluateJavascript(interceptorJSCode, null)
                view.evaluateJavascript(hideElementsJSCode, null)
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true) {
                    val reason = when (error?.errorCode) {
                        ERROR_HOST_LOOKUP, ERROR_CONNECT, ERROR_IO, ERROR_TIMEOUT -> ManualCaptchaLoadError.NETWORK
                        else -> ManualCaptchaLoadError.PAGE
                    }
                    challenge.screen.pageFailed(attempt, reason)
                }
            }

            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, response: WebResourceResponse?) {
                val status = response?.statusCode ?: return
                if (request?.isForMainFrame == true && (status == 404 || status == 410 || status in 500..599)) {
                    challenge.screen.pageFailed(attempt, ManualCaptchaLoadError.PAGE)
                }
            }
        }
        webChromeClient = WebChromeClient()
        loadUrl(challenge.redirectUri)
    }

    private fun releaseCaptchaView(view: WebView) {
        view.removeJavascriptInterface("WdttCaptcha")
        view.webViewClient = WebViewClient()
        view.webChromeClient = null
        view.stopLoading()
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }

    override fun onDestroy() {
        ManlCaptchaWebViewManager.detachActivity(this, challengeId)
        super.onDestroy()
    }
}

class CaptchaCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra(ManlCaptchaWebViewManager.EXTRA_REQUEST_ID)?.let(ManlCaptchaWebViewManager::cancelFromUi)
    }
}
