package com.client.xvideos.common.net

import okhttp3.OkHttpClient

// Системная проверка TLS и доверенные корни из network_security_config.
fun OkHttpClient.Builder.applyAppTls(): OkHttpClient.Builder = this

typealias AppWebViewClient = android.webkit.WebViewClient
