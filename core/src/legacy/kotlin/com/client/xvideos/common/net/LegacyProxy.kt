package com.client.xvideos.common.net

import android.content.SharedPreferences
import androidx.core.content.edit
import com.client.xvideos.common.net.doh.AppDns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Interceptor
import okhttp3.Response
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy

@ConsistentCopyVisibility
data class ProxySettings private constructor(
    val host: String,
    val port: Int,
    val enabled: Boolean,
) {
    val address: String = if (':' in host) "[$host]:$port" else "$host:$port"
    internal val proxy: Proxy? = if (enabled) {
        Proxy(Proxy.Type.HTTP, InetSocketAddress(InetAddress.getByName(host), port))
    } else null

    fun withEnabled(value: Boolean) = copy(enabled = value && host.isNotEmpty())

    companion object {
        const val DEFAULT_PORT = 8080
        val EMPTY = ProxySettings("", DEFAULT_PORT, false)

        fun parse(ip: String, port: String): ProxySettings? {
            val host = ip.trim()
            val number = port.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            if (port.any { it !in '0'..'9' }) return null
            // Не передаём имена хостов резолверу при вводе адреса на UI-потоке.
            if (':' in host) {
                if (!host.matches(Regex("[0-9a-fA-F:.]+"))) return null
            } else {
                val parts = host.split('.')
                if (parts.size != 4 || parts.any { it.toIntOrNull() !in 0..255 || it.toInt().toString() != it }) {
                    return null
                }
            }
            val ipAddress = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return null
            if (ipAddress.isAnyLocalAddress || ipAddress.isMulticastAddress) return null
            return ProxySettings(host, number, true)
        }
    }
}

object LegacyProxy {
    private const val HOST = "legacy_proxy_host"
    private const val PORT = "legacy_proxy_port"
    private const val ENABLED = "legacy_proxy_enabled"
    private lateinit var preferences: SharedPreferences
    private val current = MutableStateFlow(ProxySettings.EMPTY)
    val settings = current.asStateFlow()

    internal fun init(prefs: SharedPreferences) {
        preferences = prefs
        val saved = ProxySettings.parse(
            prefs.getString(HOST, "").orEmpty(),
            prefs.getInt(PORT, ProxySettings.DEFAULT_PORT).toString(),
        ) ?: return
        current.value = saved.withEnabled(prefs.getBoolean(ENABLED, false))
        if (current.value.enabled) WebProxy.apply(current.value)
    }

    fun save(value: ProxySettings) {
        preferences.edit {
            putString(HOST, value.host)
            putInt(PORT, value.port)
            putBoolean(ENABLED, value.enabled)
        }
        current.value = value
        AppDns.clearCache()
        WebProxy.apply(value)
    }
}

fun initAppProxy(prefs: SharedPreferences) = LegacyProxy.init(prefs)

// Прокси входит в адрес соединения OkHttp. При переключении новый запрос
// не переиспользует прямое соединение из пула и не меняет уже идущую загрузку.
internal class AppProxyInterceptor(private val currentProxy: () -> Proxy?) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val route = currentProxy()?.let { chain.withProxy(it) } ?: chain
        return route.proceed(chain.request())
    }
}
