package com.client.xvideos.common.videoplayer.util

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Effect
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.ui.compose.ContentFrame
import com.client.xvideos.common.videoplayer.filters.VideoFilterMode
import com.client.xvideos.common.videoplayer.filters.rememberVideoFilterEffect
import com.client.xvideos.common.videoplayer.model.PlayerPlaybackCallbacks
import com.client.xvideos.common.videoplayer.model.PlayerPlaybackConfig
import com.client.xvideos.common.videoplayer.model.PlayerSpeed
import com.client.xvideos.common.videoplayer.model.playerBufferWindow
import com.client.xvideos.common.videoplayer.model.ScreenResize
import com.client.xvideos.common.applock.LocalAppLockActive
import com.client.xvideos.common.util.KeepScreenOn
import com.client.xvideos.common.videoplayer.rememberExoPlayerWithLifecycle
import com.client.xvideos.common.videoplayer.stats.ObserveExoPlayerFrameStats
import com.client.xvideos.common.settings.Settings
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotion
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotionConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(UnstableApi::class)
@Composable
fun CMPPlayer2(
    modifier: Modifier = Modifier,
    config: PlayerPlaybackConfig,
    callbacks: PlayerPlaybackCallbacks = PlayerPlaybackCallbacks(),
    videoFilterMode: VideoFilterMode = VideoFilterMode.Disabled,
) {
    val context = LocalContext.current
    val isAppLockActive = LocalAppLockActive.current.value
    // Буфер берётся при создании плеера (remember(context)), поэтому превью
    // из отрезков приходит сюда уже со списком отрезков (LocalVideoPreview
    // создаёт хост после чтения длительности).
    val bufferWindow = playerBufferWindow(hasClips = config.clips.isNotEmpty())
    val minBufferMs = bufferWindow.minMs
    val maxBufferMs = bufferWindow.maxMs
    val supportsFilters = videoFilterMode != VideoFilterMode.Disabled && config.drmConfig == null
    val filter = if (supportsFilters) rememberVideoFilterEffect() else null
    val activeFilter = filter.takeIf { videoFilterMode == VideoFilterMode.Active }
    val motionHolder = remember { arrayOfNulls<SmoothMotion>(1) }
    val baseEffects = remember(activeFilter, config.autoRotate) {
        val rotation = rotationToApply(config.autoRotate, effectsApplied = false)?.let { degrees ->
            ScaleAndRotateTransformation.Builder().setRotationDegrees(degrees).build()
        }
        listOfNotNull(rotation, activeFilter)
    }

    val exoPlayer = rememberExoPlayerWithLifecycle(
        config.url,
        context,
        config.isPause,
        config.isLiveStream,
        config.loop,
        config.headers,
        config.drmConfig,
        callbacks.error,
        minBufferMs = minBufferMs,
        maxBufferMs = maxBufferMs,
        bufferForPlaybackMs = 50,
        bufferForPlaybackAfterRebufferM = 100,
        playFromTime = config.playFromTime,
        clips = config.clips,
        onPlayerCreated = { player ->
            player.volume = if (isAppLockActive) 0f else config.volume
            if (supportsFilters && SmoothMotion.isSupported(context)) {
                val motion = SmoothMotion.install(player, context, SmoothMotionConfig(enabled = false, redrawPausedFrameOnSurfaceChange = false))
                motionHolder[0] = motion
                if (motion.isSupported) player.setVideoEffects(listOf(motion.effect) + baseEffects)
            } else if (supportsFilters) {
                player.setVideoEffects(baseEffects)
            }
        },
        onPlayerRelease = { motionHolder[0]?.release(); motionHolder[0] = null },
    )
    val motion = motionHolder[0]
    val fullscreenEffects = remember(baseEffects, motion) {
        listOfNotNull(motion?.takeIf { it.isSupported }?.effect) + baseEffects
    }
    val interpolationEnabled by Settings.video_frame_interpolation.field.collectAsState()
    val savedInterpolationFps by Settings.video_frame_interpolation_max_fps.field.collectAsState()
    val interpolationFps = supportedInterpolationFps().effectiveInterpolationFps(savedInterpolationFps)
    LaunchedEffect(motion, interpolationEnabled, interpolationFps, videoFilterMode, config.isPause) {
        if (interpolationFps != null) motion?.maxFps = interpolationFps
        motion?.enabled = interpolationEnabled && interpolationFps != null &&
            videoFilterMode == VideoFilterMode.Active && !config.isPause
    }

    ObserveExoPlayerFrameStats(
        player = exoPlayer,
        videoKey = config.url,
        active = config.url.isNotBlank(),
    )

    val currentCallbacks by rememberUpdatedState(callbacks)
    var isBuffering by remember { mutableStateOf(false) }

    LaunchedEffect(isBuffering) {
        currentCallbacks.bufferCallback(isBuffering)
    }

    LaunchedEffect(exoPlayer, config.isPause, isAppLockActive, config.seekRequest) {
        var lastPosition = Float.NaN
        while (isActive) {
            val position = (exoPlayer.currentPosition / 1000f).coerceAtLeast(0f)
            if (position != lastPosition) {
                lastPosition = position
                currentCallbacks.currentTime(position)
            }
            if (config.isPause || isAppLockActive) {
                // На паузе или при блокировке не крутим 20 Гц опрос
                break
            }
            delay(50)
        }
    }

    // Плеерам с фильтрами конвейер настроен до prepare, чтобы переключать их на ходу.
    // Остальные плееры запрашивают эффекты только при повороте кадра.
    var rotationEffectsApplied by remember(exoPlayer) { mutableStateOf(false) }
    var lastAppliedEffects by remember(exoPlayer) { mutableStateOf(if (supportsFilters) fullscreenEffects else null) }
    LaunchedEffect(exoPlayer, config.autoRotate, supportsFilters, fullscreenEffects) {
        val (applied, rotated) = applyCmpVideoEffects(
            exoPlayer, supportsFilters, fullscreenEffects, lastAppliedEffects, config.autoRotate, rotationEffectsApplied,
        )
        lastAppliedEffects = applied
        rotationEffectsApplied = rotated
    }

    // При блокировке приложения немедленно снимаем воспроизведение и глушим звук.
    LaunchedEffect(exoPlayer, config.isPause, isAppLockActive) {
        val shouldPlay = !config.isPause && !isAppLockActive
        if (shouldPlay && exoPlayer.playbackState == Player.STATE_ENDED) {
            exoPlayer.seekTo(0L)
        }
        exoPlayer.playWhenReady = shouldPlay
    }
    LaunchedEffect(exoPlayer, config.volume, isAppLockActive) {
        exoPlayer.volume = if (isAppLockActive) 0f else config.volume
    }
    LaunchedEffect(exoPlayer, config.speed) { exoPlayer.setPlaybackSpeed(config.speed.toFloat()) }
    // Перемотка из MediaPlayerHost.seekTo — единственный канал перемотки. Ключ —
    // запрос с номером: прежний seekToTime сбрасывал опрос позиции, и перемотка
    // при отпускании ползунка могла не дойти до плеера. После seekTo плеер уже
    // отдаёт новую позицию, и подтверждение снимает запрет на опрос.
    LaunchedEffect(exoPlayer, config.seekRequest) {
        config.seekRequest?.let { request ->
            exoPlayer.seekTo((request.seconds * 1000).toLong())
            currentCallbacks.seekApplied(request.id)
        }
    }

    // Экран не гасим только пока реально идёт воспроизведение и приложение не заблокировано.
    KeepScreenOn(active = !config.isPause && !isAppLockActive)

    // modifier — корню: раньше он уходил рамке видео, а чёрная подложка всегда
    // занимала всё доступное место, каким бы ни был заданный размер.
    Box(modifier = modifier.background(Color.Black)) {

        ContentFrame(
            player = exoPlayer,
            modifier = Modifier.fillMaxSize(),
            contentScale = when (config.size) {
                ScreenResize.FIT -> ContentScale.Fit
                ScreenResize.FILL -> ContentScale.Crop
            },
            keepContentOnReset = true,
        )

        // Dynamic state to prevent capturing stale isSliding value across recompositions
        val currentIsSliding by rememberUpdatedState(config.isSliding)

        // Manage player listener and lifecycle
        DisposableEffect(key1 = exoPlayer) {
            val listener = createPlayerListener(
                isSliding = { currentIsSliding },
                totalTime = { currentCallbacks.totalTime(it) },
                currentTime = {},
                loadingState = { isBuffering = it },
                didEndVideo = { currentCallbacks.didEndVideo() },
                onError = { currentCallbacks.error(it) },
                poster = { currentCallbacks.poster(it) },
            )

            exoPlayer.addListener(listener)

            onDispose {
                // Сначала снимаем слушатель, чтобы stop()/clearMediaItems() не слали поздних событий.
                exoPlayer.removeListener(listener)
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun applyCmpVideoEffects(
    exoPlayer: androidx.media3.exoplayer.ExoPlayer,
    supportsFilters: Boolean,
    fullscreenEffects: List<Effect>,
    lastAppliedEffects: List<Effect>?,
    autoRotate: Boolean,
    rotationEffectsApplied: Boolean,
): Pair<List<Effect>?, Boolean> {
    if (supportsFilters) {
        if (lastAppliedEffects != fullscreenEffects) {
            exoPlayer.setVideoEffects(fullscreenEffects)
        }
        return fullscreenEffects to rotationEffectsApplied
    }
    val degrees = rotationToApply(autoRotate, rotationEffectsApplied)
        ?: return lastAppliedEffects to rotationEffectsApplied
    val rotateEffect = ScaleAndRotateTransformation.Builder().setRotationDegrees(degrees).build()
    exoPlayer.setVideoEffects(listOf(rotateEffect))
    return lastAppliedEffects to true
}

private fun PlayerSpeed.toFloat(): Float = this.speed

/**
 * На сколько градусов повернуть кадр; `null` — эффекты не трогать.
 *
 * Пока автоповорот ни разу не включали, эффектов у плеера нет вовсе. После
 * выключения поворот сбрасывается в ноль: убрать уже включённый конвейер
 * обработки кадров на ходу нельзя, но кадр возвращается в исходное положение.
 *
 * @param effectsApplied эффекты этому плееру уже ставили.
 */
fun rotationToApply(autoRotate: Boolean, effectsApplied: Boolean): Float? = when {
    autoRotate -> -90f
    effectsApplied -> 0f
    else -> null
}
