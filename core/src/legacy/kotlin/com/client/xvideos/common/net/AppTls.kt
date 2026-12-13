package com.client.xvideos.common.net

import android.annotation.SuppressLint
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebView
import android.webkit.WebViewClient
import okhttp3.OkHttpClient
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

// Только отдельный пакет .legacy. Сервер не аутентифицируется, пароли и
// cookie можно перехватить. Не менять глобальные настройки TLS процесса.
@SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
private object LegacyTrustManager : X509TrustManager {
    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String): Unit =
        throw CertificateException("Client authentication is not supported")
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

private val legacySocketFactory by lazy {
    SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(LegacyTrustManager), null)
    }.socketFactory
}

@SuppressLint("BadHostnameVerifier", "AllowAllHostnameVerifier")
fun OkHttpClient.Builder.applyAppTls(): OkHttpClient.Builder =
    sslSocketFactory(legacySocketFactory, LegacyTrustManager)
        .hostnameVerifier { _, _ -> true }
        .addInterceptor(AppProxyInterceptor { LegacyProxy.settings.value.proxy })

open class AppWebViewClient : WebViewClient() {
    @SuppressLint("WebViewClientOnReceivedSslError")
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.proceed()
    }
}
