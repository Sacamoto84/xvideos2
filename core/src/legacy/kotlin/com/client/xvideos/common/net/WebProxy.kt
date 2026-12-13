package com.client.xvideos.common.net

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.client.xvideos.common.snackbar.SnackBar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.WeakHashMap
import java.util.concurrent.Executor

// WebView применяет настройки асинхронно. Все изменения и загрузки идут на main.
object WebProxy {
    enum class Status { READY, APPLYING, UNAVAILABLE }

    private val current = MutableStateFlow(Status.READY)
    val status = current.asStateFlow()
    private val pending = WeakHashMap<WebView, String>()
    private var revision = 0
    private val main = Executor { Handler(Looper.getMainLooper()).post(it) }

    internal fun apply(settings: ProxySettings) {
        val request = ++revision
        current.value = Status.APPLYING
        val done = Runnable {
            if (request == revision) {
                current.value = Status.READY
                val queued = pending.toMap()
                pending.clear()
                queued.forEach { (view, url) -> view.loadUrl(url) }
            }
        }
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                val controller = ProxyController.getInstance()
                if (settings.enabled) {
                    val config = ProxyConfig.Builder().addProxyRule("http://${settings.address}").build()
                    controller.setProxyOverride(config, main, done)
                } else {
                    controller.clearProxyOverride(main, done)
                }
            } else if (settings.enabled) {
                unavailable()
            } else {
                done.run()
            }
        } catch (_: RuntimeException) {
            unavailable()
        }
    }

    private fun unavailable() {
        current.value = Status.UNAVAILABLE
        pending.clear()
    }

    internal fun load(view: WebView, url: String) {
        when (current.value) {
            Status.READY -> view.loadUrl(url)
            Status.APPLYING -> pending[view] = url
            Status.UNAVAILABLE -> SnackBar.error("WebView не поддерживает прокси. Обновите Android System WebView.")
        }
    }
}

fun WebView.loadAppUrl(url: String) = WebProxy.load(this, url)
fun needsProxiedHtmlFallback(): Boolean = WebProxy.status.value == WebProxy.Status.UNAVAILABLE
