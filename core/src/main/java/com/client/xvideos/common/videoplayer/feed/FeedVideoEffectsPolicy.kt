package com.client.xvideos.common.videoplayer.feed

import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.exoplayer.ExoPlayer
import com.client.xvideos.common.videoplayer.util.rotationToApply
import java.util.WeakHashMap

internal data class FeedVideoEffectsSpec(
    val rotationDegrees: Float?,
    val includeSmoothMotion: Boolean,
    val includeVideoFilters: Boolean,
)

/**
 * Вычисляет целевую конфигурацию видеоэффектов для плеера пула и возвращает `null`,
 * если текущая конфигурация уже совпадает с целевой (повторный `setVideoEffects` не нужен).
 */
internal object FeedVideoEffectsPolicy {
    fun nextSpec(
        previous: FeedVideoEffectsSpec?,
        autoRotate: Boolean,
        hasSmoothMotion: Boolean,
        enableVideoFilters: Boolean,
    ): FeedVideoEffectsSpec? {
        val hasEffectsBefore = previous != null && (
            previous.rotationDegrees != null ||
                previous.includeSmoothMotion ||
                previous.includeVideoFilters
            )
        val hasAnyEffects = hasSmoothMotion || enableVideoFilters || hasEffectsBefore
        val degrees = rotationToApply(autoRotate, hasAnyEffects)
        val target = FeedVideoEffectsSpec(
            rotationDegrees = degrees,
            includeSmoothMotion = hasSmoothMotion,
            includeVideoFilters = enableVideoFilters,
        )
        if (target == previous) return null
        if (previous == null && !hasAnyEffects && degrees == null) return null
        return target
    }
}

/**
 * Хранит уже применённые к каждому [ExoPlayer] эффекты и вызывает `setVideoEffects`
 * только при реальном изменении конфигурации, избегая перестройки GL-графа на свайпах.
 */
@OptIn(UnstableApi::class)
internal class FeedVideoEffectsTracker(
    private val filterEffectFactory: () -> Effect,
    private val rotationEffectFactory: (Float) -> Effect = { degrees ->
        ScaleAndRotateTransformation.Builder().setRotationDegrees(degrees).build()
    },
) {
    private val filterEffect: Effect by lazy(LazyThreadSafetyMode.NONE, filterEffectFactory)
    private val rotationEffects = mutableMapOf<Float, Effect>()
    private val appliedVideoEffects = WeakHashMap<ExoPlayer, FeedVideoEffectsSpec>()

    fun markSmoothMotionInstalled(player: ExoPlayer) {
        appliedVideoEffects[player] = FeedVideoEffectsSpec(
            rotationDegrees = null,
            includeSmoothMotion = true,
            includeVideoFilters = false,
        )
    }

    fun apply(
        player: ExoPlayer,
        smoothMotionEffect: Effect?,
        autoRotate: Boolean,
        enableVideoFilters: Boolean,
    ) {
        val next = FeedVideoEffectsPolicy.nextSpec(
            previous = appliedVideoEffects[player],
            autoRotate = autoRotate,
            hasSmoothMotion = smoothMotionEffect != null,
            enableVideoFilters = enableVideoFilters,
        ) ?: return

        val rotate = next.rotationDegrees?.let { degrees ->
            rotationEffects.getOrPut(degrees) { rotationEffectFactory(degrees) }
        }
        val effects = buildList {
            if (rotate != null) add(rotate)
            if (smoothMotionEffect != null) add(smoothMotionEffect)
            if (next.includeVideoFilters) add(filterEffect)
        }
        player.setVideoEffects(effects)
        appliedVideoEffects[player] = next
    }

    fun clear() {
        appliedVideoEffects.clear()
        rotationEffects.clear()
    }
}
