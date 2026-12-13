package com.client.xvideos.common.net

import android.content.SharedPreferences
import android.webkit.WebView

fun initAppProxy(prefs: SharedPreferences) = Unit
fun WebView.loadAppUrl(url: String) = loadUrl(url)
fun needsProxiedHtmlFallback(): Boolean = false
