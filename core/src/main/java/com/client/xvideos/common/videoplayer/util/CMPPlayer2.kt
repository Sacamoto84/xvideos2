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
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.client.xvideos.common.videoplayer.filters.VideoFilterMode
import com.client.xvideos.common.videoplayer.filters.rememberVideoFilterEffect
import com.client.xvideos.common.videoplayer.model.PlayerPlaybackCallbacks
import com.client.xvideos.common.videoplayer.model.PlayerPlaybackConfig
import com.client.xvideos.common.videoplayer.model.playerBufferWindow
import com.client.xvideos.common.videoplayer.model.ScreenResize
import com.client.xvideos.common.applock.LocalAppLockActive
import com.client.xvideos.common.videoplayer.rememberExoPlayerWithLifecycle
import com.client.xvideos.common.videoplayer.stats.ObserveExoPlayerFrameStats
import com.client.xvideos.common.settings.Settings
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotion
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotionConfig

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
    val filter = if (supportsFilters) rememberVideoFilterEffect(videoFilterMode == VideoFilterMode.Active) else null
    val motionHolder = remember { arrayOfNulls<SmoothMotion>(1) }
    val baseEffects = remember(filter, config.autoRotate) {
        val rotation = rotationToApply(config.autoRotate, effectsApplied = false)?.let { degrees ->
            ScaleAndRotateTransformation.Builder().setRotationDegrees(degrees).build()
        }
        listOfNotNull(rotation, filter)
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
            if (supportsFilters) {
                val motion = if (SmoothMotion.isSupported(context)) {
                    SmoothMotion.install(
                        player, context,
                        SmoothMotionConfig(enabled = false, redrawPausedFrameOnSurfaceChange = false),
                    )
                } else {
                    null
                }
                motionHolder[0] = motion
                player.setVideoEffects(listOfNotNull(motion?.takeIf { it.isSupported }?.effect) + baseEffects)
            }
        },
        onPlayerRelease = { motionHolder[0]?.release(); motionHolder[0] = null },
    )
    val motion = motionHolder[0]
    val videoEffects = remember(baseEffects, motion) {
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

    val currentCallbacks = rememberUpdatedState(callbacks)
    var isBuffering by remember { mutableStateOf(false) }

    LaunchedEffect(isBuffering) {
        currentCallbacks.value.bufferCallback(isBuffering)
    }

    // Смена полноэкранного режима переключает фильтр внутри шейдера, сохраняя цепочку кадров.
    // Остальные плееры запрашивают эффекты только при повороте кадра.
    var rotationEffectsApplied by remember(exoPlayer) { mutableStateOf(false) }
    var lastAppliedEffects by remember(exoPlayer) { mutableStateOf(if (supportsFilters) videoEffects else null) }
    LaunchedEffect(exoPlayer, config.autoRotate, supportsFilters, videoEffects) {
        val (applied, rotated) = applyCmpVideoEffects(
            exoPlayer, supportsFilters, videoEffects, lastAppliedEffects, config.autoRotate, rotationEffectsApplied,
        )
        lastAppliedEffects = applied
        rotationEffectsApplied = rotated
    }

    CmpPlaybackEffects(exoPlayer, config, currentCallbacks, isAppLockActive)

    // modifier — корню: раньше он уходил рамке видео, а чёрная подложка всегда
    // занимала всё доступное место, каким бы ни был заданный размер.
    Box(modifier = modifier.background(Color.Black)) {

        ContentFrame(
            player = exoPlayer,
            modifier = Modifier.fillMaxSize(),
            // При изменении размеров TextureView сохраняет последний кадр GL-плеера на паузе.
            surfaceType = if (supportsFilters) SURFACE_TYPE_TEXTURE_VIEW else SURFACE_TYPE_SURFACE_VIEW,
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
                totalTime = { currentCallbacks.value.totalTime(it) },
                loadingState = { isBuffering = it },
                didEndVideo = { currentCallbacks.value.didEndVideo() },
                poster = { currentCallbacks.value.poster(it) },
            )

            exoPlayer.addListener(listener)

            onDispose { exoPlayer.removeListener(listener) }
        }
    }
}

@OptIn(UnstableApi::class)
private fun applyCmpVideoEffects(
    exoPlayer: androidx.media3.exoplayer.ExoPlayer,
    supportsFilters: Boolean,
    videoEffects: List<Effect>,
    lastAppliedEffects: List<Effect>?,
    autoRotate: Boolean,
    rotationEffectsApplied: Boolean,
): Pair<List<Effect>?, Boolean> {
    if (supportsFilters) {
        if (lastAppliedEffects != videoEffects) {
            exoPlayer.setVideoEffects(videoEffects)
        }
        return videoEffects to rotationEffectsApplied
    }
    val degrees = rotationToApply(autoRotate, rotationEffectsApplied)
        ?: return lastAppliedEffects to rotationEffectsApplied
    val rotateEffect = ScaleAndRotateTransformation.Builder().setRotationDegrees(degrees).build()
    exoPlayer.setVideoEffects(listOf(rotateEffect))
    return lastAppliedEffects to true
}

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
