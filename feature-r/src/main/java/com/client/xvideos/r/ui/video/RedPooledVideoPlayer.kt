@file:kotlin.OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.client.xvideos.r.ui.video

import com.client.xvideos.common.videoplayer.util.effectiveInterpolationFps
import com.client.xvideos.common.videoplayer.util.supportedInterpolationFps

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.modifiers.resizeWithContentScale
import androidx.media3.ui.compose.lifecycle.rememberPooledPlayer
import androidx.media3.ui.compose.state.rememberPresentationState
import com.client.xvideos.common.applock.LocalAppLockActive
import com.client.xvideos.common.util.KeepScreenOn
import com.client.xvideos.common.videoplayer.feed.FeedPlayerState
import com.client.xvideos.common.videoplayer.model.PlayerSpeed
import com.client.xvideos.common.videoplayer.stats.ObserveExoPlayerFrameStats
import com.client.xvideos.r.common.video.PlayerControls
import com.client.xvideos.common.settings.Settings
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import com.client.xvideos.common.videoplayer.ui.VideoZoomHud
import com.client.xvideos.common.videoplayer.ui.isZoomActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import net.engawapg.lib.zoomable.rememberZoomState
import net.engawapg.lib.zoomable.zoomable
import timber.log.Timber
import kotlin.coroutines.resume
import kotlin.math.absoluteValue

/**
 * Прежний плеер клампил перемотку длительностью (`coerceAtMost(duration)`).
 * Без верхней границы при repeatMode = REPEAT_MODE_ONE перелёт за конец
 * мгновенно перезапускает ролик вместо остановки на последнем кадре.
 * До подготовки длительность неизвестна (C.TIME_UNSET) — тогда не клампим.
 */
internal fun clampSeekPositionMs(positionMs: Long, durationMs: Long): Long {
    val floored = positionMs.coerceAtLeast(0L)
    return if (durationMs == C.TIME_UNSET) floored else floored.coerceAtMost(durationMs)
}

internal fun calculateDragDeltaMs(seekDragAmount: Float): Long {
    if (seekDragAmount == 0f || !seekDragAmount.isFinite()) return 0L
    val stepMs = if (seekDragAmount.absoluteValue > 400f) 1000L else (1000f / 30f).toLong()
    return if (seekDragAmount > 0f) stepMs else -stepMs
}

internal fun isValidABRange(enableAB: Boolean, timeA: Float, timeB: Float): Boolean {
    return enableAB && timeA.isFinite() && timeB.isFinite() && timeA >= 0f && timeB > timeA
}

/**
 * Ждёт, пока плееру снова поставят `playWhenReady`, без опроса.
 *
 * Снятый `playWhenReady` — не всегда пауза пользователя: его снимают уход в фон
 * (`LifecycleStartEffect`) и замок, а при возврате ставят обратно, не трогая
 * ключей цикла времени. Цикл, который на этом выходил, больше не запускался:
 * время стояло, петля A-B не работала (проход 203, C1).
 *
 * Слушатель снимается в `finally`, то есть на потоке корутины, а не в
 * `invokeOnCancellation`: плеер принимает вызовы только со своего потока.
 */
internal suspend fun Player.awaitPlayWhenReady() {
    if (playWhenReady) return
    var listener: Player.Listener? = null
    try {
        suspendCancellableCoroutine { continuation ->
            listener = object : Player.Listener {
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (playWhenReady && continuation.isActive) continuation.resume(Unit)
                }
            }.also(::addListener)
        }
    } finally {
        listener?.let(::removeListener)
    }
}

/**
 * Тик времени плеера ленты.
 *
 * `fun interface`, а не `(Float, Int) -> Unit`: у Kotlin-функциональных типов
 * параметры генерик, `Function2<Float, Integer, Unit>` боксит оба примитива на
 * каждом вызове — а вызовов здесь 20 в секунду. У `fun interface` сигнатура
 * компилируется в `onTime(float, int)`, без бокса и без промежуточного `Pair`.
 */
fun interface FeedTimeListener {
    fun onTime(positionSeconds: Float, durationSeconds: Int)
}

/**
 * Страница ленты, работающая на общем пуле плееров [FeedPlayerState].
 *
 * Отличие от прежнего плеера ленты: `ExoPlayer` не создаётся на каждую страницу,
 * а берётся из пула (`rememberPooledPlayer`) и возвращается туда же при уходе
 * страницы из композиции. Медиа-источник приходит от preload-менеджера, то есть
 * соседние ролики уже частично загружены к моменту свайпа.
 */
@OptIn(UnstableApi::class)
@Suppress("LongParameterList", "CyclomaticComplexMethod", "LongMethod")
@Composable
fun RedPooledVideoPlayer(
    feedState: FeedPlayerState,
    index: Int,
    url: String,
    play: Boolean,
    isMute: Boolean,
    isCurrentPage: Boolean,
    autoRotate: Boolean,
    timeA: Float,
    timeB: Float,
    enableAB: Boolean,
    onTimeChanged: FeedTimeListener,
    onPlayerControlsReady: (PlayerControls) -> Unit,
    onPlayerControlsRelease: (PlayerControls) -> Unit,
    onClick: () -> Unit,
    onBufferingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onZoomChanged: (Boolean) -> Unit = {},
    resetZoomTrigger: Int = 0,
    speed: PlayerSpeed = PlayerSpeed.DEFAULT,
    allowInterpolation: Boolean = true,
    enableVideoFilters: Boolean = false,
    cleanMode: Boolean = false,
) {
    val mediaItem = remember(feedState, index, url) { feedState.mediaItemFor(index, url) }

    val player: ExoPlayer? = rememberPooledPlayer(
        mediaItem = mediaItem,
        playerPool = feedState.playerPool,
        // playerTeardown намеренно не передаём: см. KDoc у FeedPlayerState.playerPool.
        // Всё, что страница ставит на плеер, она выставляет заново при получении —
        // эффектами с ключом `player` ниже, а не снимает при возврате в пул.
        playerSetup = { exo ->
            // В R вращаем TextureView, не видеограф Media3. setVideoEffects здесь
            // переподключал SurfaceView на каждом переключении и мог зависнуть.
            feedState.applyVideoEffects(exo, autoRotate = false, enableVideoFilters = enableVideoFilters)
            exo.setMediaSource(feedState.mediaSourceFor(mediaItem, index))
            exo.prepare()
        },
    )
    val smoothMotion = player?.let(feedState::smoothMotionFor)
    ObserveExoPlayerFrameStats(
        player = player,
        videoKey = mediaItem,
        active = isCurrentPage,
    )
    val interpolationEnabled by Settings.video_frame_interpolation.field.collectAsStateWithLifecycle()
    val savedInterpolationFps by Settings.video_frame_interpolation_max_fps.field.collectAsStateWithLifecycle()
    val interpolationFps = supportedInterpolationFps().effectiveInterpolationFps(savedInterpolationFps)
    val interpolate = allowInterpolation && interpolationEnabled && interpolationFps != null

    LaunchedEffect(smoothMotion, interpolationFps) {
        if (interpolationFps != null) smoothMotion?.maxFps = interpolationFps
    }
    val abPlayback = remember(player, mediaItem) {
        player?.let { exo ->
            RedAbPlayback(exo, mediaItem) { feedState.mediaSourceFor(mediaItem, index) }
        }
    }

    val currentOnBufferingChanged by rememberUpdatedState(onBufferingChanged)
    val currentPlay by rememberUpdatedState(play)
    val currentIsCurrentPage by rememberUpdatedState(isCurrentPage)
    var isBuffering by remember(player, mediaItem) { mutableStateOf(true) }
    var playbackError by remember(player, mediaItem) { mutableStateOf<PlaybackException?>(null) }
    var autoRetried by remember(player, mediaItem) { mutableStateOf(false) }

    LaunchedEffect(isBuffering, playbackError, isCurrentPage) {
        if (isCurrentPage) currentOnBufferingChanged(isBuffering && playbackError == null)
    }

    val appLockActive = LocalAppLockActive.current
    val isAppLockActive = appLockActive.value

    // Именно LifecycleStartEffect, а не LaunchedEffect: прежний путь ленты вешал
    // `LifecycleEventObserver` (см. `ExoPlayerLifecycle.rememberExoPlayerWithLifecycle`)
    // и снимал playWhenReady на ON_PAUSE/ON_STOP. Без этого свёрнутое приложение
    // продолжает играть звук ленты, а setForegroundMode(true) ещё и удерживает декодеры.
    //
    // mediaItem в ключах: ролик под страницей может смениться, пока она на экране
    // (заблокированный уходит из ленты). Пул при этом возвращает тот же экземпляр
    // плеера, а `PlayerPool.yield()` перед тем снимает с него playWhenReady. С
    // ключом только по `player` эффект не перезапускался, и новый ролик не стартовал.
    //
    // Замок — на момент ON_START (`appLockActive.value`), а не из прошлой композиции:
    // MainActivity закрывает сеанс в onStart, и значение композиции ещё старое —
    // лента под экраном замка могла заиграть со звуком (проход 201, S1).
    LifecycleStartEffect(player, mediaItem, play, isCurrentPage, isAppLockActive, interpolate) {
        val shouldPlay = play && isCurrentPage && !appLockActive.value
        smoothMotion?.enabled = shouldPlay && interpolate
        player?.playWhenReady = shouldPlay
        onStopOrDispose {
            player?.playWhenReady = false
            smoothMotion?.enabled = false
        }
    }

    // Экран не гаснет, пока играет текущая страница ленты и приложение не заблокировано.
    // Раньше это делал безусловный флаг на всё приложение; у плеера ленты своего не было.
    KeepScreenOn(active = play && isCurrentPage && !isAppLockActive)

    LaunchedEffect(player, isMute, isAppLockActive) {
        player?.volume = if (isMute || isAppLockActive) 0f else 1f
    }

    LaunchedEffect(player, speed) {
        player?.setPlaybackSpeed(speed.speed)
    }

    // Начальная цепочка эффектов ставится в playerSetup до prepare; при смене autoRotate
    // или enableVideoFilters FeedPlayerState применяет её повторно только при реальном отличии.
    LaunchedEffect(player, autoRotate, enableVideoFilters) {
        val exo = player ?: return@LaunchedEffect
        feedState.applyVideoEffects(exo, autoRotate = false, enableVideoFilters = enableVideoFilters)
    }

    fun startOrRetryPlayback(exo: ExoPlayer) {
        playbackError = null
        isBuffering = true
        exo.setMediaSource(feedState.mediaSourceFor(mediaItem, index))
        exo.prepare()
        exo.playWhenReady = currentPlay && currentIsCurrentPage && !appLockActive.value
    }

    DisposableEffect(player, mediaItem) {
        val exo = player
        if (exo == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_READY) {
                        playbackError = null
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    Timber.w(
                        error,
                        "RedPooledVideoPlayer: playback error index=%d code=%s",
                        index,
                        error.errorCodeName,
                    )
                    if (!autoRetried) {
                        autoRetried = true
                        startOrRetryPlayback(exo)
                    } else {
                        isBuffering = false
                        playbackError = error
                    }
                }
            }
            exo.addListener(listener)
            val existingError = exo.playerError
            if (existingError != null && !autoRetried) {
                autoRetried = true
                startOrRetryPlayback(exo)
            } else {
                playbackError = existingError
                isBuffering = existingError == null && exo.playbackState == Player.STATE_BUFFERING
            }
            onDispose { exo.removeListener(listener) }
        }
    }

    LaunchedEffect(abPlayback, isCurrentPage, enableAB, timeA, timeB) {
        if (isCurrentPage) abPlayback?.setRange(enableAB, timeA, timeB)
    }

    // Время/длительность и резервный повтор A-B для сетевых роликов. Шаг 50 мс
    // оставляем для полосы времени. Локальный отрезок повторяет сам плеер.
    // mediaItem в ключах: ролик под страницей может смениться на том же экземпляре
    // плеера (см. эффект playWhenReady выше), и цикл начинается заново — первым
    // проходом отдаёт время уже нового ролика.
    LaunchedEffect(abPlayback, isCurrentPage, enableAB, timeA, timeB, play) {
        val exo = player ?: return@LaunchedEffect
        val playback = abPlayback ?: return@LaunchedEffect
        // Нетекущие страницы не играют (playWhenReady = play && isCurrentPage), время на них
        // не движется — крутить на них опрос смысла нет. Без этого выхода при трёх живых
        // страницах работали бы три корутины по 20 Гц.
        if (!isCurrentPage) return@LaunchedEffect
        // Аналог прежнего `distinctUntilChanged()`: на паузе значение не меняется,
        // и апстрим не дёргается 20 раз в секунду впустую. Примитивные локальные
        // переменные вместо Pair — на 20 Гц это единственная аллокация в цикле.
        // NaN не равен ничему, включая себя, поэтому первый проход всегда репортит.
        var lastPosition = Float.NaN
        var lastDuration = -1
        while (isActive) {
            val positionMs = playback.positionMs.coerceAtLeast(0L)
            val position = positionMs / 1000f
            val duration = (playback.durationMs.coerceAtLeast(0L) / 1000).toInt()
            if (position != lastPosition || duration != lastDuration) {
                lastPosition = position
                lastDuration = duration
                onTimeChanged.onTime(position, duration)
            }
            playback.repeatIfNeeded(positionMs)
            // Выходим только по `play` — паузе с экрана: её снятие меняет ключ, и цикл
            // запустится заново. Снятый `playWhenReady` (уход в фон, замок) цикл
            // пережидает без опроса: при возврате его ставят обратно, ключи не
            // меняются, и вышедший цикл сам бы уже не начался (проход 203, C1).
            if (!play) break
            if (exo.playWhenReady) delay(50) else exo.awaitPlayWhenReady()
        }
    }

    // DisposableEffect, а не LaunchedEffect: страница обязана отозвать свои controls
    // при уходе из композиции. PlayerPool.yield() к этому моменту уже сделал плееру
    // stop() и clearMediaItems(), и оставленная снаружи ссылка дёргала бы пустой плеер.
    DisposableEffect(player, abPlayback, isCurrentPage) {
        val exo = player
        val playback = abPlayback
        if (exo == null || playback == null || !isCurrentPage) {
            onDispose { }
        } else {
            val controls = object : PlayerControls {
                override fun forward(seconds: Float) {
                    playback.seekTo(playback.positionMs + (seconds * 1000).toLong())
                }

                override fun rewind(seconds: Float) {
                    playback.seekTo(playback.positionMs - (seconds * 1000).toLong())
                }

                override fun seekTo(positionSeconds: Float) {
                    playback.seekTo((positionSeconds * 1000).toLong())
                }

                override fun stop() {
                    exo.playWhenReady = false
                    playback.seekTo(0L)
                }

                override fun pause() {
                    exo.playWhenReady = false
                }

                override fun play() {
                    if (isCurrentPage) {
                        exo.playWhenReady = true
                    }
                }
            }
            onPlayerControlsReady(controls)
            onDispose { onPlayerControlsRelease(controls) }
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val zoomState = rememberZoomState(maxScale = 3f)

    // При уходе страницы из фокуса сбрасываем зум, чтобы соседние видео не оставались увеличенными
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) {
            zoomState.reset()
        }
    }

    val currentOnZoomChanged by rememberUpdatedState(onZoomChanged)
    val isZoomed by remember(zoomState) {
        derivedStateOf { isZoomActive(zoomState.scale) }
    }
    LaunchedEffect(isZoomed, isCurrentPage) {
        if (isCurrentPage) currentOnZoomChanged(isZoomed)
    }

    LaunchedEffect(resetZoomTrigger) {
        if (resetZoomTrigger > 0) {
            zoomState.changeScale(1.0f, Offset.Zero)
        }
    }

    // Перемотка горизонтальным драгом по нижней трети экрана — как в прежнем пути ленты
    // (`VideoPlayerWithMenuContent`, seekDragEnabled): размашистый жест (> 400 px) двигает
    // на секунду, короткий — на кадр (1/30 c), направление задаёт знак смещения.
    // Детектор горизонтальный, поэтому вертикальный свайп страницы уходит пейджеру.
    var seekDragAmount by remember { mutableFloatStateOf(0f) }
    val seekDragModifier = Modifier.pointerInput(abPlayback, isCurrentPage) {
        val playback = abPlayback ?: return@pointerInput
        if (!isCurrentPage) return@pointerInput
        detectHorizontalDragGestures(
            onDragStart = { seekDragAmount = 0f },
            onDragEnd = {
                val deltaMs = calculateDragDeltaMs(seekDragAmount)
                if (deltaMs != 0L) {
                    playback.seekTo(playback.positionMs + deltaMs)
                }
            },
            onDragCancel = { seekDragAmount = 0f },
            onHorizontalDrag = { _, dragAmount -> seekDragAmount += dragAmount }
        )
    }

    // Двойной тап — увеличение 2,5× в точке касания, по увеличенному кадру — сброс.
    // Общий для кадра (`zoomable`) и зоны перемотки.
    val onDoubleTapZoom: (Offset) -> Unit = remember(coroutineScope, zoomState) {
        { tapOffset ->
            coroutineScope.launch {
                if (zoomState.scale > 1.05f) {
                    zoomState.changeScale(1.0f, Offset.Zero)
                } else {
                    zoomState.changeScale(2.5f, tapOffset)
                }
            }
        }
    }

    // Зона перемотки лежит поверх видео, и тапы по ней до `zoomable` не доходили
    // (проход 212, C2). Предков с тапом у страницы нет, так что зона ловит тапы
    // сама и так же, как кадр: одиночный ждёт окна двойного, двойной увеличивает
    // картинку (проход 213, C1). Точку касания переводим из координат зоны в
    // координаты кадра — сдвигом на верх зоны. Перетаскивание от этого не
    // страдает: после порога его забирает детектор перемотки, и тап отменяется.
    val currentOnClick by rememberUpdatedState(onClick)
    var seekZoneTop by remember { mutableFloatStateOf(0f) }
    val seekZoneTapModifier = Modifier
        .onPlaced { seekZoneTop = it.positionInParent().y }
        .pointerInput(onDoubleTapZoom) {
            detectTapGestures(
                onDoubleTap = { offset -> onDoubleTapZoom(offset + Offset(0f, seekZoneTop)) },
                onTap = { currentOnClick() },
            )
        }

    val presentation = rememberPresentationState(player, keepContentOnReset = true)
    val emptyRatioFlow = remember { MutableStateFlow<Float?>(null) }
    val aspectRatio by (smoothMotion?.videoAspectRatio ?: emptyRatioFlow)
        .collectAsStateWithLifecycle()
    // Media3 может отдавать размер 0×0 после подключения конвейера эффектов.
    val videoSize = presentation.videoSizeDp ?: aspectRatio?.let { ratio -> Size(100f * ratio, 100f) }
    val videoSurfaceModifier = Modifier
        .fillMaxSize()
        .zoomable(
            zoomState = zoomState,
            enableOneFingerZoom = false,
            onTap = { currentOnClick() },
            onDoubleTap = onDoubleTapZoom,
        )
        .then(
            if (autoRotate) Modifier.rotateVideoToFit(videoSize)
            else Modifier.resizeWithContentScale(ContentScale.Fit, videoSize),
        )

    // clipToBounds — как в прежнем `Box(modifier.clipToBounds())`: увеличенный зумом кадр
    // не должен выезжать поверх оверлея и нижней панели.
    Box(modifier = modifier.fillMaxSize().clipToBounds().background(Color.Black)) {
        PlayerSurface(
            player = player,
            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
            modifier = videoSurfaceModifier,
        )
        if (presentation.coverSurface) Box(Modifier.fillMaxSize().background(Color.Black))

        // Всплывающий индикатор масштаба (HUD)
        if (!cleanMode) VideoZoomHud(
            scale = zoomState.scale,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(
                    WindowInsets.displayCutout.union(WindowInsets.statusBarsIgnoringVisibility)
                        .only(WindowInsetsSides.Top),
                )
                .padding(top = 16.dp),
            onReset = {
                coroutineScope.launch {
                    zoomState.changeScale(1.0f, Offset.Zero)
                }
            }
        )

        // Нижняя сенсорная зона перемотки — отключается при активном увеличении кадра
        if (!cleanMode && !isZoomed) {
            Box(
                modifier = Modifier
                    .fillMaxHeight(1 / 3f)
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .then(seekDragModifier)
                    .then(seekZoneTapModifier)
            )
        }

        if (playbackError != null && !cleanMode) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                TextButton(onClick = { player?.let(::startOrRetryPlayback) }) {
                    Text("Ошибка воспроизведения — повторить", color = Color.White)
                }
            }
        } else if (isBuffering) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(40.dp),
                    color = Color.LightGray,
                )
            }
        }
    }
}

/** Rotates the video surface inside the portrait viewport without changing Activity orientation. */
private fun Modifier.rotateVideoToFit(videoSize: Size?): Modifier = layout { measurable, constraints ->
    val viewportWidth = constraints.maxWidth
    val viewportHeight = constraints.maxHeight
    val naturalWidth = videoSize?.width?.takeIf { it > 0f } ?: viewportWidth.toFloat()
    val naturalHeight = videoSize?.height?.takeIf { it > 0f } ?: viewportHeight.toFloat()
    val rotatedAspect = naturalHeight / naturalWidth
    val viewportAspect = viewportWidth.toFloat() / viewportHeight.coerceAtLeast(1)
    val visualWidth: Int
    val visualHeight: Int
    if (viewportAspect > rotatedAspect) {
        visualHeight = viewportHeight
        visualWidth = (visualHeight * rotatedAspect).toInt()
    } else {
        visualWidth = viewportWidth
        visualHeight = (visualWidth / rotatedAspect).toInt()
    }

    // Measure the TextureView in the video's original orientation, then rotate its layer.
    val surfaceWidth = visualHeight.coerceAtLeast(1)
    val surfaceHeight = visualWidth.coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(surfaceWidth, surfaceHeight))
    layout(viewportWidth, viewportHeight) {
        val x = (viewportWidth - surfaceWidth) / 2
        val y = (viewportHeight - surfaceHeight) / 2
        placeable.placeWithLayer(x, y) { rotationZ = 90f }
    }
}


