package com.client.xvideos.x.feature.net

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.client.xvideos.common.net.AppWebViewClient
import com.client.xvideos.common.net.loadAppUrl
import com.client.xvideos.common.net.needsProxiedHtmlFallback
import com.client.xvideos.common.AppContextHolder
import com.client.xvideos.common.net.SiteMaintenanceReporter
import com.client.xvideos.common.net.isMaintenanceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.client.xvideos.common.util.pathForLog
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

private val cookieFlushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Сколько ждём `onPageFinished`, прежде чем считать загрузку провалившейся. */
private const val WEB_VIEW_LOAD_TIMEOUT_MS = 45_000L

/**
 * Окно headless-WebView, dp. Главная X держит в DOM только карточки у видимой
 * области (`virtual-listing`), а WebView вне иерархии View нулевого размера, и в
 * разметку попадало 8 карточек из 48. Лента главной при такой ширине — около
 * 3000 dp, высота взята с запасом.
 */
private const val WEB_VIEW_WIDTH_DP = 412
private const val WEB_VIEW_HEIGHT_DP = 8_000

/**
 * Загружает страницу в headless-WebView и возвращает её HTML после выполнения JS.
 *
 * Возвращает пустую строку, если страница не догрузилась за
 * [WEB_VIEW_LOAD_TIMEOUT_MS] — раньше такого ограничения не было, и если
 * `onPageFinished` не приходил (капча, бесконечный редирект, оборванная сеть),
 * корутина висела вечно, а WebView не уничтожался.
 *
 * Работа с WebView возможна только на main-потоке, поэтому здесь явный
 * `withContext(Dispatchers.Main)` вместо прежнего собственного
 * `CoroutineScope(Dispatchers.Main)`, который не был привязан к вызывающему и
 * продолжал жить после его отмены.
 */
suspend fun readHtmlFromURLWebView(url: String = "https://www.xvideos.com"): String {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return ""
    val parsedUrl = trimmed.toHttpUrlOrNull()
    if (parsedUrl == null || !parsedUrl.isHttps) {
        Timber.w("readHtmlFromURLWebView: invalid scheme, url length ${trimmed.length}")
        return ""
    }
    // У старого WebView нет настройки прокси. Получаем серверный HTML тем же
    // клиентом, что и остальные запросы X, без прямого соединения с сайтом.
    if (needsProxiedHtmlFallback()) return readHtmlFromURLDirect(trimmed)
    return withContext(Dispatchers.Main) {
        withTimeoutOrNull(WEB_VIEW_LOAD_TIMEOUT_MS) {
            loadHtmlInWebView(trimmed)
        } ?: run {
            Timber.w("!!!..readHtmlFromURL timeout ${trimmed.pathForLog()}")
            ""
        }
    }
}

private suspend fun loadHtmlInWebView(url: String): String =
    suspendCancellableCoroutine { continuation ->

        Timber.d("readHtmlFromURL %s", url.pathForLog())

        val context = AppContextHolder.applicationContext

        val webView = WebView(context)
        // Без размера у страницы нет видимой области, см. WEB_VIEW_HEIGHT_DP.
        val density = context.resources.displayMetrics.density
        webView.layout(0, 0, (WEB_VIEW_WIDTH_DP * density).toInt(), (WEB_VIEW_HEIGHT_DP * density).toInt())

        // WebView не добавляется в иерархию View, поэтому View.post() мог бы
        // никогда не выполниться. Уничтожаем через main-handler и ровно один раз.
        val mainHandler = Handler(Looper.getMainLooper())
        val destroyed = AtomicBoolean(false)
        fun destroyWebView() {
            if (destroyed.compareAndSet(false, true)) {
                mainHandler.post {
                    runCatching {
                        webView.stopLoading()
                        webView.webChromeClient = WebChromeClient()
                        webView.webViewClient = WebViewClient()
                        webView.destroy()
                    }.onFailure { Timber.w(it, "readHtmlFromURLWebView: destroy failed") }
                }
            }
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        // Сторонние cookie разбору страницы не нужны: страну и сессию сайт держит в своих.
        cookieManager.setAcceptThirdPartyCookies(webView, false)

        // JavaScript включён намеренно и отключить его нельзя: смысл этого
        // WebView — получить HTML *после* выполнения скриптов страницы, обычным
        // GET такую разметку не добыть. Моста в приложение при этом нет: ни
        // одного @JavascriptInterface здесь не регистрируется, так что скриптам
        // страницы некуда выйти за пределы самого WebView.
        @SuppressLint("SetJavaScriptEnabled")
        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            // Закрывает странице доступ к content://-провайдерам. По умолчанию
            // это разрешено, а у приложения есть FileProvider — пусть даже
            // неэкспортированный, запас лишним не будет.
            allowContentAccess = false
            // На targetSdk 21+ это и так значение по умолчанию; ставим явно,
            // чтобы смена умолчания в новой версии не прошла незамеченной.
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            // Нужна только разметка: адреса превью парсер берёт из атрибутов, а сами
            // картинки потом грузит Coil. С картинками WebView качал их все вторым
            // потоком, и onPageFinished ждал их.
            loadsImagesAutomatically = false
            blockNetworkImage = true
        }

        // Консоль страницы в журнал не идёт: по умолчанию WebView печатает её
        // в logcat вместе с адресом страницы.
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean = true
        }

        val targetHost = url.toHttpUrlOrNull()?.host
        webView.webViewClient = object : AppWebViewClient() {

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val nextUrl = request?.url ?: return true
                if (!nextUrl.scheme.equals("https", ignoreCase = true)) return true
                if (request.isForMainFrame) {
                    val host = nextUrl.host ?: return true
                    if (targetHost != null && !host.equals(targetHost, ignoreCase = true) &&
                        !host.endsWith(".${targetHost.removePrefix("www.")}", ignoreCase = true)
                    ) {
                        return true
                    }
                }
                return false
            }

            override fun onReceivedError(
                view: WebView?,
                request: android.webkit.WebResourceRequest?,
                error: android.webkit.WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    Timber.w("readHtmlFromURLWebView: main frame error for ${request.url.path}")
                    if (continuation.isActive) continuation.resume("")
                    destroyWebView()
                }
            }

            // Сайт на техобслуживании отвечает 503 своей страницей. Ошибку HTTP
            // WebView шлёт сюда, а не в onReceivedError, и без этого страница
            // техобслуживания уходила вызывающему как удачная: поиск X писал
            // «ничего не найдено» без «Повторить» (проход 210, C1).
            override fun onReceivedHttpError(
                view: WebView?,
                request: android.webkit.WebResourceRequest?,
                errorResponse: android.webkit.WebResourceResponse?
            ) {
                super.onReceivedHttpError(view, request, errorResponse)
                val statusCode = errorResponse?.statusCode ?: return
                if (isMainFrameMaintenance(request?.isForMainFrame == true, statusCode)) {
                    Timber.w("readHtmlFromURLWebView: main frame HTTP $statusCode for ${request?.url?.path}")
                    SiteMaintenanceReporter.report("X")
                    if (continuation.isActive) continuation.resume("")
                    destroyWebView()
                }
            }

            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                super.onPageFinished(view, finishedUrl)

                if (!continuation.isActive) {
                    destroyWebView()
                    return
                }

                cookieFlushScope.launch { runCatching { cookieManager.flush() } }

                webView.evaluateJavascript(
                    "(function() { return document.documentElement ? document.documentElement.outerHTML : ''; })();"
                ) { html ->

                    Timber.d("readHtmlFromURL end %s", url.pathForLog())

                    val result = decodeJsStringResult(html)
                    if (continuation.isActive) continuation.resume(result)
                    destroyWebView()
                }
            }
        }
        webView.loadAppUrl(url)
        continuation.invokeOnCancellation { destroyWebView() }
    }

/**
 * Сайт на техобслуживании: ответ 503 самой страницы. Картинка или скрипт с 503
 * загрузку страницы не обрывают.
 */
internal fun isMainFrameMaintenance(isForMainFrame: Boolean, statusCode: Int): Boolean =
    isForMainFrame && isMaintenanceStatus(statusCode)

/**
 * Результат `evaluateJavascript` — JSON-литерал строки. Разбираем его парсером
 * JSON: ручные замены пропускали `\\`, `\t`, `\r`, `\/` и прочие `\uXXXX`, и
 * ссылки и данные из скриптов страницы приходили испорченными.
 *
 * @return HTML страницы; пустая строка, если скрипт ничего не вернул или ответ не разобрался.
 */
internal fun decodeJsStringResult(raw: String?): String {
    if (raw.isNullOrEmpty() || raw == "null") return ""
    return runCatching { Json.decodeFromString(String.serializer(), raw) }
        .getOrElse { e ->
            Timber.w("readHtmlFromURLWebView: результат JS не разобран как строка JSON: ${e.javaClass.simpleName}")
            ""
        }
}
