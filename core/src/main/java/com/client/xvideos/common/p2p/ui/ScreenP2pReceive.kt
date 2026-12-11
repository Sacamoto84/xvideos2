package com.client.xvideos.common.p2p.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.client.xvideos.common.ui.adaptive.adaptiveContentWidth
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.client.xvideos.common.p2p.P2pPermissions
import com.client.xvideos.common.p2p.P2pReceiveManager
import com.client.xvideos.common.p2p.ReceiveState
import com.client.xvideos.common.theme.Theme

/** Экран «Приём P2P»: рекламируется и принимает один item. */
class ScreenP2pReceive : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        
        val activeController by P2pReceiveManager.controller.collectAsStateWithLifecycle()

        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { result ->
            if (result.values.all { it }) P2pReceiveManager.start(context)
        }

        LaunchedEffect(Unit) {
            if (P2pPermissions.allGranted(context)) P2pReceiveManager.start(context)
            else permissionLauncher.launch(P2pPermissions.required())
        }

        // Один безусловный сбор вместо ветвления с `!!`. Прежняя запись
        //
        //     val state by if (activeController != null) {
        //         activeController!!.state.collectAsState()
        //     } else { remember { mutableStateOf(ReceiveState.Idle) } }
        //
        // работала — Compose корректно пересобирает группу при смене ветки, — но
        // держалась на неочевидном инварианте: между проверкой и `!!` не должно
        // случиться рекомпозиции. Подменять источник проще, чем ветку.
        val idleState = remember { MutableStateFlow<ReceiveState>(ReceiveState.Idle) }
        val state by (activeController?.state ?: idleState).collectAsStateWithLifecycle()
        val onEnableBluetooth = rememberEnableP2pBluetooth {
            if ((activeController?.state?.value as? ReceiveState.Error)?.bluetoothDisabled == true) {
                P2pReceiveManager.start(context)
            }
        }

        val onPop: () -> Unit = remember(navigator) {
            { navigator.pop() }
        }
        val onAccept: () -> Unit = remember {
            { P2pReceiveManager.controller.value?.accept() }
        }
        val onReject: () -> Unit = remember(onPop) {
            {
                P2pReceiveManager.controller.value?.reject()
                onPop()
            }
        }

        ScreenP2pReceiveContent(
            state = state,
            onPop = onPop,
            onAccept = onAccept,
            onReject = onReject,
            onEnableBluetooth = onEnableBluetooth,
        )
    }
}

@Composable
private fun ScreenP2pReceiveContent(
    state: ReceiveState,
    onPop: () -> Unit,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onEnableBluetooth: () -> Unit,
) {
    Scaffold(modifier = Modifier.background(Theme.background)) { padding ->

        Column(
            modifier = Modifier.fillMaxSize().padding(padding).adaptiveContentWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (val s = state) {
                is ReceiveState.Idle,
                is ReceiveState.Advertising -> {
                    CircularProgressIndicator()
                    Text("Ожидание отправителя…", modifier = Modifier.padding(top = 16.dp))
                }
                is ReceiveState.Connecting -> {
                    Text("Подключение к: ${s.endpointName}", style = MaterialTheme.typography.titleMedium)
                    Text("Код подтверждения:", modifier = Modifier.padding(top = 16.dp))
                    Text(s.authDigits, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(top = 8.dp))
                    Row(modifier = Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button(onClick = onAccept) { Text("Принять") }
                        OutlinedButton(onClick = onReject) { Text("Отклонить") }
                    }
                }
                is ReceiveState.Receiving -> {
                    CircularProgressIndicator()
                    val pct = if (s.total > 0) (s.transferred * 100 / s.total) else 0
                    Text("Приём… $pct%", modifier = Modifier.padding(top = 16.dp))
                }
                is ReceiveState.Done -> {
                    Text("Принято ✓", style = MaterialTheme.typography.titleLarge)
                    Button(onClick = onPop, modifier = Modifier.padding(top = 16.dp)) { Text("Готово") }
                }
                is ReceiveState.Error -> {
                    if (s.bluetoothDisabled) {
                        Text(s.message, textAlign = TextAlign.Center)
                        Button(onClick = onEnableBluetooth, modifier = Modifier.padding(top = 16.dp)) {
                            Text("Включить Bluetooth")
                        }
                        OutlinedButton(onClick = onPop, modifier = Modifier.padding(top = 8.dp)) { Text("Закрыть") }
                    } else {
                        Text("Ошибка: ${s.message}", color = MaterialTheme.colorScheme.error)
                        Button(onClick = onPop, modifier = Modifier.padding(top = 16.dp)) { Text("Закрыть") }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewScreenP2pReceiveConnecting() {
    ScreenP2pReceiveContent(
        state = ReceiveState.Connecting("Pixel 6", "1234"),
        onPop = {},
        onAccept = {},
        onReject = {},
        onEnableBluetooth = {},
    )
}

@Preview(showBackground = true)
@Composable
private fun PreviewScreenP2pReceiveReceiving() {
    ScreenP2pReceiveContent(
        state = ReceiveState.Receiving(transferred = 45, total = 100),
        onPop = {},
        onAccept = {},
        onReject = {},
        onEnableBluetooth = {},
    )
}
