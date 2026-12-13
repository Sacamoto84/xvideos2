@file:OptIn(coil3.annotation.ExperimentalCoilApi::class)

package com.client.xvideos.common.coil

import android.content.Context
import coil3.EventListener
import coil3.ImageLoader
import coil3.network.ConnectivityChecker
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import com.client.xvideos.common.net.LegacyProxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

internal fun imageConnectivityChecker(context: Context) =
    proxyAwareConnectivity(ConnectivityChecker(context)) { LegacyProxy.settings.value.enabled }

// До телефона с прокси может быть маршрут, даже если Android считает сеть
// отключённой. Иначе Coil вернёт 504 без запроса. Проверяем при каждой загрузке.
internal fun proxyAwareConnectivity(system: ConnectivityChecker, proxyEnabled: () -> Boolean) =
    ConnectivityChecker { proxyEnabled() || system.isOnline() }

// Храним только тип последней ошибки за сеанс, без URL, заголовков и текста исключения.
private val lastError = MutableStateFlow<String?>(null)
val lastImageError = lastError.asStateFlow()

internal fun ImageLoader.Builder.withImageDiagnostics() = eventListener(object : EventListener() {
    override fun onError(request: ImageRequest, result: ErrorResult) {
        if (!request.data.toString().startsWith("http", ignoreCase = true)) return
        lastError.value = when (val error = result.throwable) {
            is HttpException -> "HTTP ${error.response.code}"
            is SSLException -> "Не удалось установить соединение TLS"
            is UnknownHostException -> "Не удалось определить адрес сервера"
            is SocketTimeoutException -> "Сервер не ответил вовремя"
            is ConnectException -> "Не удалось подключиться к серверу"
            else -> "Не удалось загрузить или декодировать изображение"
        }
    }
})
