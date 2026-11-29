package com.client.xvideos.common.videoplayer.stats

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference

@Immutable
data class PlayerFrameStats(
    val droppedFrames: Int,
    val fps: Int,
)

/**
 * Активная статистика кадров текущего Media3-плеера для отображения в верхнем мониторе.
 * Использует токен активной сессии, чтобы закрытие старого плеера не затирало новый.
 */
object PlayerFrameStatsMonitor {
    private val activeToken = AtomicReference<Any?>(null)
    private val _stats = MutableStateFlow<PlayerFrameStats?>(null)
    val stats: StateFlow<PlayerFrameStats?> = _stats.asStateFlow()

    fun acquire(token: Any) {
        activeToken.set(token)
        _stats.value = PlayerFrameStats(droppedFrames = 0, fps = 0)
    }

    fun update(token: Any, droppedFrames: Int, fps: Int) {
        if (activeToken.get() === token) {
            _stats.value = PlayerFrameStats(
                droppedFrames = droppedFrames.coerceAtLeast(0),
                fps = fps.coerceAtLeast(0),
            )
        }
    }

    fun clear(token: Any) {
        if (activeToken.compareAndSet(token, null)) {
            _stats.value = null
        }
    }

    fun reset() {
        activeToken.set(null)
        _stats.value = null
    }
}

/**
 * Вычисляет число пропущенных кадров относительно базового значения счётчика декодера.
 * Если декодер был пересоздан и его счётчик обнулился, сбрасывает базовое значение.
 */
internal fun computeVideoFrameDropDelta(
    currentDropped: Int,
    baselineDropped: Int,
): Pair<Int, Int> {
    val safeCurrent = currentDropped.coerceAtLeast(0)
    val effectiveBaseline = if (safeCurrent < baselineDropped) 0 else baselineDropped.coerceAtLeast(0)
    return effectiveBaseline to (safeCurrent - effectiveBaseline)
}
