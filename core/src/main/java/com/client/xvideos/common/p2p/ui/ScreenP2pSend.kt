package com.client.xvideos.common.p2p.ui

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import timber.log.Timber
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.client.xvideos.common.AppPath
import com.client.xvideos.common.theme.LavenderDialog
import com.client.xvideos.common.p2p.ui.atom.P2pEndpointItem
import com.client.xvideos.common.p2p.P2pExportBundle
import com.client.xvideos.common.p2p.P2pPermissions
import com.client.xvideos.common.p2p.P2pReceiveManager
import com.client.xvideos.common.p2p.P2pSendPreparer
import com.client.xvideos.common.p2p.P2pSendPreparers
import com.client.xvideos.common.p2p.P2pSendSource
import com.client.xvideos.common.p2p.P2pShareController
import com.client.xvideos.common.p2p.ShareState
import com.client.xvideos.common.p2p.export.LCollectionExporter
import com.client.xvideos.common.p2p.export.RCollectionExporter
import com.client.xvideos.common.p2p.export.LExporter
import com.client.xvideos.common.p2p.mirrorRoot
import com.client.xvideos.common.p2p.nearby.NearbyClientImpl
import com.client.xvideos.common.ui.adaptive.adaptiveContentWidth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File

private fun Context.findActivity(): ComponentActivity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is ComponentActivity) return context
        context = context.baseContext
    }
    return null
}

/**
 * Ready — бандл уже в store. DownloadL — качаем item в outbox-зеркало
 * `outbox/L/Likes` и экспортируем оттуда; само скачивание умеет только
 * раздел, поэтому его делает [P2pSendPreparer].
 */
private suspend fun prepareBundle(
    source: P2pSendSource,
    preparer: P2pSendPreparer?,
): P2pExportBundle = when (source) {
    is P2pSendSource.Ready -> source.bundle
    is P2pSendSource.DownloadL -> withContext(Dispatchers.IO) {
        val l = preparer ?: error("Подготовка L не установлена")
        val outboxLikes = mirrorRoot(
            base = File(AppPath.p2p_outbox),
            mainRoot = File(AppPath.main),
            storeRoot = File(AppPath.l_likes),
        )
        val folder = l.downloadItem(source.itemJson, outboxLikes)
        LExporter.export(folder) ?: error("Не удалось подготовить файлы")
    }
    is P2pSendSource.ShareCollection -> withContext(Dispatchers.IO) {
        LCollectionExporter.export(
            collectionName = source.collectionName,
            collectionRoot = File(AppPath.l_collection),
            outboxDir = File(AppPath.p2p_outbox),
        ) ?: error("Не удалось подготовить коллекцию")
    }
    is P2pSendSource.ShareCollectionR -> withContext(Dispatchers.IO) {
        RCollectionExporter.export(
            collectionName = source.collectionName,
            collectionRoot = File(AppPath.r_collection),
            outboxDir = File(AppPath.p2p_outbox),
        ) ?: error("Не удалось подготовить коллекцию")
    }
}

/**
 * Экран «Отправка P2P»: подготовка файлов (outbox при необходимости),
 * поиск устройств и передача.
 */
data class ScreenP2pSend(val source: P2pSendSource) : Screen {

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val activity = remember(context) { context.findActivity() }
        
        var hasPermissions by remember { mutableStateOf(P2pPermissions.allGranted(context)) }
        var showPermissionDialog by remember { mutableStateOf(!hasPermissions) }

        val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
        val preparer = remember(context) { P2pSendPreparers.l?.create(context, scope) }
        val prepareProgress = remember(preparer) {
            preparer?.progress ?: MutableStateFlow(P2pSendPreparer.PROGRESS_HIDDEN)
        }
        val controller = remember {
            P2pShareController(
                nearby = NearbyClientImpl(context),
                scope = scope,
                myName = Build.MODEL ?: "Android",
                bundleProvider = { prepareBundle(source, preparer) },
            )
        }

        val onBack: () -> Unit = remember(navigator) { { navigator.pop() } }
        val onConnect: (String) -> Unit = remember(controller) { { controller.connectTo(it) } }

        // Запуск поиска при наличии прав
        LaunchedEffect(hasPermissions) {
            if (hasPermissions) {
                controller.start()
            }
        }

        // Следим за жизненным циклом для обновления прав
        val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        LaunchedEffect(lifecycleOwner) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                hasPermissions = P2pPermissions.allGranted(context)
                if (hasPermissions) showPermissionDialog = false
            }
        }

        DisposableEffect(Unit) {
            onDispose {
                controller.stop()
                // controller.stop() гасит только свой prepareJob и рекламу. Всё,
                // что запущено на этом же scope мимо контроллера — прежде всего
                // упаковка бандла в P2pSendPreparer, — переживало уход с экрана
                // и докручивалось до конца: остановить её было нечем до конца
                // процесса. Контракт записан в документации P2pSendPreparer
                // («scope — область жизни экрана отправки»), выполнять его
                // должен тот, кто scope создал.
                scope.cancel()
                // stopAll() гасит рекламу всего процесса — оживляем фоновый приём, если он был запущен.
                P2pReceiveManager.ensureAdvertising()
            }
        }

        val state by controller.state.collectAsStateWithLifecycle()
        val onEnableBluetooth = rememberEnableP2pBluetooth(controller::start)

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Отправка файлов") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .adaptiveContentWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (val s = state) {
                    is ShareState.Preparing -> {
                        val pct by prepareProgress.collectAsStateWithLifecycle()
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            if (pct in 0f..1f) {
                                LinearProgressIndicator(
                                    progress = { pct },
                                    modifier = Modifier.fillMaxWidth().height(8.dp)
                                )
                                Text("Подготовка файлов: ${(pct * 100).toInt()}%", modifier = Modifier.padding(top = 8.dp))
                            } else {
                                CircularProgressIndicator()
                                Text("Подготовка файлов…", modifier = Modifier.padding(top = 16.dp))
                            }
                        }
                    }
                    is ShareState.Idle,
                    is ShareState.Searching -> {
                        Text("Поиск устройств рядом…", style = MaterialTheme.typography.titleMedium)
                        
                        val list = (s as? ShareState.Searching)?.endpoints.orEmpty()
                        if (list.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                items(list, key = { it.id }) { ep ->
                                    P2pEndpointItem(
                                        endpoint = ep,
                                        onConnect = onConnect
                                    )
                                }
                            }
                        }
                    }
                    is ShareState.Connecting -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(16.dp))
                            Text("Подключение…", style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                    is ShareState.Sending -> {
                        val pct = if (s.total > 0) (s.transferred * 100 / s.total) else 0
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            LinearProgressIndicator(
                                progress = { pct / 100f },
                                modifier = Modifier.fillMaxWidth().height(8.dp)
                            )
                            Text("Отправка: $pct%", modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                    is ShareState.Done -> {
                        // Показываем «Готово» секунду и закрываем экран сами.
                        // Уход с экрана отменяет эффект — двойного pop не будет.
                        LaunchedEffect(Unit) {
                            // Передача подтверждена — outbox-staging больше не нужен.
                            withContext(Dispatchers.IO) { AppPath.clearP2pOutbox() }
                            kotlinx.coroutines.delay(1_000)
                            navigator.pop()
                        }
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("Готово ✓", style = MaterialTheme.typography.headlineMedium)
                            Button(onClick = onBack, modifier = Modifier.padding(top = 16.dp)) {
                                Text("Вернуться")
                            }
                        }
                    }
                    is ShareState.Error -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("Ошибка", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.headlineSmall)
                            Text(s.message, textAlign = TextAlign.Center)
                            if (s.bluetoothDisabled) {
                                Button(onClick = onEnableBluetooth, modifier = Modifier.padding(top = 16.dp)) {
                                    Text("Включить Bluetooth")
                                }
                            }
                            Button(onClick = onBack, modifier = Modifier.padding(top = 16.dp)) {
                                Text("Закрыть")
                            }
                        }
                    }
                }
            }
        }

        // Диалог запроса разрешений
        if (showPermissionDialog) {
            val onRequestPermissions = remember(activity) {
                {
                    val perms = P2pPermissions.required()
                    // Timber, а не Log: в релизе посажено дерево, пишущее ERROR
                    // в локальный журнал. Через android.util.Log эта ошибка мимо
                    // журнала и проходила — узнать о ней было неоткуда.
                    Timber.d("P2P: запрашиваем разрешения: ${perms.joinToString()}")
                    if (activity != null) {
                        activity.requestPermissions(perms, 123)
                    } else {
                        Timber.e("P2P: Activity is NULL, не можем запросить разрешения!")
                    }
                }
            }
            LavenderDialog(
                title = "Нужны разрешения",
                onDismiss = onBack,
                body = androidx.compose.ui.text.AnnotatedString("Для поиска устройств рядом приложению нужны разрешения на Bluetooth и Wi-Fi."),
                confirmText = "Предоставить",
                onConfirm = onRequestPermissions,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ScreenP2pSendPreview() {
    Box(modifier = Modifier.fillMaxSize()) {
        Text("P2P Send Preview")
    }
}
