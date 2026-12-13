package com.client.xvideos.screenSettings.section

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.client.xvideos.R
import com.client.xvideos.common.coil.lastImageError
import com.client.xvideos.common.net.LegacyProxy
import com.client.xvideos.common.net.ProxySettings
import com.client.xvideos.common.net.WebProxy
import com.client.xvideos.common.theme.LavenderDialog
import com.client.xvideos.common.ui.excludedFromAutofill
import com.client.xvideos.screenSettings.components.SettingsDivider
import com.client.xvideos.screenSettings.components.SettingsGroup
import com.client.xvideos.screenSettings.components.SettingsListItem
import com.client.xvideos.screenSettings.components.SettingsSectionTitle
import com.client.xvideos.screenSettings.components.SettingsSwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket

@Composable
internal fun ProxySettingsGroup() {
    val settings by LegacyProxy.settings.collectAsStateWithLifecycle()
    val webStatus by WebProxy.status.collectAsStateWithLifecycle()
    val imageError by lastImageError.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }

    SettingsSectionTitle("HTTP-прокси")
    SettingsGroup {
        SettingsSwitchRow(
            icon = R.drawable.ic_dns_24,
            text = "Использовать прокси",
            subtitle = if (settings.enabled) "Имена сайтов разрешает прокси" else "Every Proxy · HTTP без авторизации",
            value = settings.enabled,
            onValueChange = { enabled ->
                if (enabled && settings.host.isEmpty()) editing = true
                else LegacyProxy.save(settings.withEnabled(enabled))
            },
        )
        SettingsDivider()
        SettingsListItem(
            text = "IP-адрес и порт",
            subtitle = settings.address.takeIf { settings.host.isNotEmpty() } ?: "Укажите адрес телефона с VPN",
            onClick = { editing = true },
        )
        if (settings.enabled) {
            SettingsDivider()
            ProxyPortCheck(settings)
            if (webStatus == WebProxy.Status.UNAVAILABLE) {
                SettingsDivider()
                SettingsListItem(
                    text = "WebView не поддерживает прокси",
                    subtitle = "Для входа через браузер обновите Android System WebView. В разделе X некоторые страницы могут быть неполными.",
                )
            }
        }
        imageError?.let {
            SettingsDivider()
            SettingsListItem(text = "Последняя ошибка загрузки картинки за сеанс", subtitle = it)
        }
    }

    if (editing) {
        ProxyDialog(settings, onDismiss = { editing = false }) {
            LegacyProxy.save(it)
            editing = false
        }
    }
}

@Composable
private fun ProxyDialog(settings: ProxySettings, onDismiss: () -> Unit, onSave: (ProxySettings) -> Unit) {
    var host by rememberSaveable { mutableStateOf(settings.host) }
    var port by rememberSaveable { mutableStateOf(settings.port.toString()) }
    val parsed = remember(host, port) { ProxySettings.parse(host, port) }
    val invalidPort = port.toIntOrNull() !in 1..65535
    LavenderDialog(
        title = "HTTP-прокси",
        onDismiss = onDismiss,
        confirmText = if (settings.enabled) "Сохранить" else "Включить",
        confirmEnabled = parsed != null,
        onConfirm = { parsed?.let(onSave) },
        content = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Включите HTTP в Every Proxy на телефоне с VPN. Введите его IP-адрес в сети Wi-Fi без http://.")
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("IP-адрес сервера") },
                    placeholder = { Text("192.168.1.25") },
                    isError = host.isNotEmpty() && !invalidPort && parsed == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().excludedFromAutofill(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { value -> if (value.all { it in '0'..'9' }) port = value },
                    label = { Text("Порт") },
                    isError = invalidPort,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().excludedFromAutofill(),
                    singleLine = true,
                )
                if (invalidPort) Text("Допустимый порт от 1 до 65535")
                else if (host.isNotEmpty() && parsed == null) Text("Укажите IPv4 или IPv6 без порта")
            }
        },
    )
}

@Composable
private fun ProxyPortCheck(settings: ProxySettings) {
    val scope = rememberCoroutineScope()
    var checking by remember(settings) { mutableStateOf(false) }
    var result by remember(settings) { mutableStateOf("Проверить связь с телефоном по локальной сети") }
    SettingsListItem(
        text = if (checking) "Проверка…" else "Проверить порт",
        subtitle = result,
        onClick = if (checking) null else ({
            checking = true
            scope.launch {
                result = withContext(Dispatchers.IO) {
                    try {
                        Socket(Proxy.NO_PROXY).use { it.connect(InetSocketAddress(settings.host, settings.port), 3000) }
                        "Порт доступен · ${settings.address}"
                    } catch (_: IOException) {
                        "Нет связи. Проверьте адрес, порт и запуск Every Proxy."
                    }
                }
                checking = false
            }
        }),
    )
}
