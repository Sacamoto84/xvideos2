package com.client.xvideos.r.common.export

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.opengl.GLES30 as GL
import androidx.annotation.OptIn
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.roundToInt

internal const val INTERPOLATION_BENCHMARK_SOURCE_FPS = 30

enum class InterpolationBenchmarkMode {
    SMOOTH_MOTION,
    OPEN_SVPFLOW_EXPORT,
}

internal data class EngineBenchmarkResult(
    val targetFps: Int,
    val firstIntervalMs: Double,
    val medianMs: Double,
    val p95Ms: Double,
    private val meanMs: Double,
    val lateIntervals: Int,
    val intervals: Int,
) {
    val secondsPerSourceSecond: Double get() = meanMs * INTERPOLATION_BENCHMARK_SOURCE_FPS / 1_000
    val outputFramesPerSecond: Double get() = targetFps / secondsPerSourceSecond
    val score: Int get() = (100 / secondsPerSourceSecond).roundToInt()
}

@OptIn(UnstableApi::class)
internal suspend fun benchmarkInterpolationEngine(
    context: Context,
    mode: InterpolationBenchmarkMode,
    options: OpenSvpFlowOptions,
    targetFps: Int,
): EngineBenchmarkResult = withContext(Dispatchers.Default) {
    val width = 1080
    val height = 1920
    val phases = targetFps / INTERPOLATION_BENCHMARK_SOURCE_FPS
    val display = GlUtil.getDefaultEglDisplay()
    val egl = GlUtil.createEglContext(EGL14.EGL_NO_CONTEXT, display, 3, GlUtil.EGL_CONFIG_ATTRIBUTES_RGBA_8888)
    var surface: EGLSurface? = null
    var input: GlTextureInfo? = null
    var ownedFrames: ExportFrameBuffers? = null
    try {
        surface = GlUtil.createFocusedPlaceholderEglSurface(egl, display)
        val texture = createExportTexture(width, height).also { input = it }
        drawBenchmarkPattern(texture, 0)
        GL.glFinish()

        val startup = System.nanoTime()
        val frames = when (mode) {
            InterpolationBenchmarkMode.OPEN_SVPFLOW_EXPORT -> OpenSvpFlowExportFrames(context, width, height, options)
            InterpolationBenchmarkMode.SMOOTH_MOTION -> createSmoothMotionExportFrames(width, height)
        }.also { ownedFrames = it }
        frames.read(texture)
        frames.swap()
        val startupNs = System.nanoTime() - startup
        val samples = DoubleArray(24)
        var firstIntervalMs = 0.0
        for (interval in 0..samples.size + 1) {
            ensureActive()
            drawBenchmarkPattern(texture, interval + 1)
            GL.glFinish()
            val started = System.nanoTime()
            frames.read(texture)
            // Count the original at the end of each interval along with its synthesized frames.
            for (phase in 1..phases) frames.render(phase.toFloat() / phases, 1f / phases)
            frames.swap()
            GL.glFinish()
            val elapsed = System.nanoTime() - started
            if (interval == 0) firstIntervalMs = (elapsed + startupNs) / 1_000_000.0
            if (interval >= 2) samples[interval - 2] = elapsed / 1_000_000.0
        }
        samples.sort()
        EngineBenchmarkResult(
            targetFps = targetFps,
            firstIntervalMs = firstIntervalMs,
            medianMs = (samples[samples.size / 2 - 1] + samples[samples.size / 2]) / 2,
            p95Ms = samples[ceil(0.95 * samples.size).toInt() - 1],
            meanMs = samples.average(),
            lateIntervals = samples.count { it > 1000.0 / INTERPOLATION_BENCHMARK_SOURCE_FPS },
            intervals = samples.size,
        )
    } finally {
        try {
            ownedFrames?.release()
        } finally {
            try {
                input?.release()
            } finally {
                try {
                    GlUtil.destroyEglSurface(display, surface)
                } finally {
                    GlUtil.destroyEglContext(display, egl)
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun drawBenchmarkPattern(texture: GlTextureInfo, frameIndex: Int) {
    GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, texture.fboId)
    GL.glDisable(GL.GL_SCISSOR_TEST)
    GL.glClearColor(0.16f, 0.24f, 0.34f, 1f)
    GL.glClear(GL.GL_COLOR_BUFFER_BIT)
    GL.glEnable(GL.GL_SCISSOR_TEST)
    for (block in 0 until 48) {
        val x = (block * 137 + frameIndex * (4 + block % 17)) % texture.width
        val y = (block * 181 + frameIndex * (6 + block % 13)) % texture.height
        GL.glScissor(x, y, 82 + block * 7 % 113, 64 + block * 11 % 171)
        GL.glClearColor(block % 5 / 4f, block % 7 / 6f, block % 11 / 10f, 1f)
        GL.glClear(GL.GL_COLOR_BUFFER_BIT)
    }
    GL.glDisable(GL.GL_SCISSOR_TEST)
    GlUtil.checkGlError()
}
