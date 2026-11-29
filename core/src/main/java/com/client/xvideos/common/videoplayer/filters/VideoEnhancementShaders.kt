package com.client.xvideos.common.videoplayer.filters

import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi

/**
 * Промежуточный или пинг-понг FBO с привязанной RGBA-текстурой для многопроходных шейдеров.
 */
@OptIn(UnstableApi::class)
internal class FboTarget(val width: Int, val height: Int) {
    val texId: Int
    val fboId: Int

    init {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        texId = textures[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            GLES20.GL_RGBA,
            width,
            height,
            0,
            GLES20.GL_RGBA,
            GLES20.GL_UNSIGNED_BYTE,
            null,
        )
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)

        val fbos = IntArray(1)
        GLES20.glGenFramebuffers(1, fbos, 0)
        fboId = fbos[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER,
            GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D,
            texId,
            0,
        )
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GlUtil.checkGlError()
    }

    fun release() {
        GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
        GLES20.glDeleteTextures(1, intArrayOf(texId), 0)
    }
}

/**
 * Управляет FBO и GLSL-программами для 3 экспериментальных режимов улучшения видео.
 */
@OptIn(UnstableApi::class)
internal class VideoEnhancementPipeline {
    private var width = 0
    private var height = 0
    private val pixelSize = FloatArray(2)

    private var scratchTarget: FboTarget? = null
    private var historyA: FboTarget? = null
    private var historyB: FboTarget? = null
    private var historyIndex = 0
    private var hasHistory = false

    private var deblockDebandProgram: GlProgram? = null
    private var casColorProgram: GlProgram? = null
    private var cnnFeaturesProgram: GlProgram? = null
    private var cnnRestoreProgram: GlProgram? = null
    private var temporalDenoiseProgram: GlProgram? = null

    fun configure(inputWidth: Int, inputHeight: Int) {
        if (width == inputWidth && height == inputHeight) return
        width = inputWidth
        height = inputHeight
        pixelSize[0] = 1f / inputWidth
        pixelSize[1] = 1f / inputHeight
        releaseFbos()
    }

    fun resetTemporalHistory() {
        hasHistory = false
    }

    fun draw(
        mode: VideoEnhancementMode,
        inputTexId: Int,
        color: FloatArray,
        gamma: Float,
        strength: Float,
    ) {
        val prevFbo = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, prevFbo, 0)
        val outputFbo = prevFbo[0]

        when (mode) {
            VideoEnhancementMode.DeblockDebandCas -> drawDeblockDebandCas(
                inputTexId = inputTexId,
                outputFbo = outputFbo,
                color = color,
                gamma = gamma,
                strength = strength,
            )
            VideoEnhancementMode.CnnRestore -> drawCnnRestore(
                inputTexId = inputTexId,
                outputFbo = outputFbo,
                color = color,
                gamma = gamma,
                strength = strength,
            )
            VideoEnhancementMode.TemporalCas -> drawTemporalCas(
                inputTexId = inputTexId,
                outputFbo = outputFbo,
                color = color,
                gamma = gamma,
                strength = strength,
            )
            VideoEnhancementMode.Standard -> Unit
        }
    }

    private fun drawDeblockDebandCas(
        inputTexId: Int,
        outputFbo: Int,
        color: FloatArray,
        gamma: Float,
        strength: Float,
    ) {
        val scratch = ensureScratchTarget()
        val pass1 = ensureDeblockDebandProgram()
        val pass2 = ensureCasColorProgram()

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, scratch.fboId)
        GLES20.glViewport(0, 0, width, height)
        pass1.use()
        pass1.setSamplerTexIdUniform("uTexture", inputTexId, 0)
        pass1.setFloatsUniform("uPixel", pixelSize)
        pass1.setFloatUniform("uStrength", strength)
        pass1.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outputFbo)
        GLES20.glViewport(0, 0, width, height)
        pass2.use()
        pass2.setSamplerTexIdUniform("uTexture", scratch.texId, 0)
        pass2.setFloatsUniform("uPixel", pixelSize)
        pass2.setFloatsUniform("uColor", color)
        pass2.setFloatsUniform("uDetail", floatArrayOf(gamma, strength))
        pass2.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    private fun drawCnnRestore(
        inputTexId: Int,
        outputFbo: Int,
        color: FloatArray,
        gamma: Float,
        strength: Float,
    ) {
        val featuresTarget = ensureScratchTarget()
        val pass1 = ensureCnnFeaturesProgram()
        val pass2 = ensureCnnRestoreProgram()

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, featuresTarget.fboId)
        GLES20.glViewport(0, 0, width, height)
        pass1.use()
        pass1.setSamplerTexIdUniform("uTexture", inputTexId, 0)
        pass1.setFloatsUniform("uPixel", pixelSize)
        pass1.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outputFbo)
        GLES20.glViewport(0, 0, width, height)
        pass2.use()
        pass2.setSamplerTexIdUniform("uTexture", inputTexId, 0)
        pass2.setSamplerTexIdUniform("uFeatures", featuresTarget.texId, 1)
        pass2.setFloatsUniform("uPixel", pixelSize)
        pass2.setFloatsUniform("uColor", color)
        pass2.setFloatsUniform("uDetail", floatArrayOf(gamma, strength))
        pass2.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    private fun drawTemporalCas(
        inputTexId: Int,
        outputFbo: Int,
        color: FloatArray,
        gamma: Float,
        strength: Float,
    ) {
        val (prevHistory, nextHistory) = ensureHistoryTargets()
        val pass1 = ensureTemporalDenoiseProgram()
        val pass2 = ensureCasColorProgram()

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, nextHistory.fboId)
        GLES20.glViewport(0, 0, width, height)
        pass1.use()
        pass1.setSamplerTexIdUniform("uTexture", inputTexId, 0)
        pass1.setSamplerTexIdUniform("uHistory", prevHistory.texId, 1)
        pass1.setFloatsUniform("uPixel", pixelSize)
        pass1.setFloatUniform("uHasHistory", if (hasHistory) 1f else 0f)
        pass1.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outputFbo)
        GLES20.glViewport(0, 0, width, height)
        pass2.use()
        pass2.setSamplerTexIdUniform("uTexture", nextHistory.texId, 0)
        pass2.setFloatsUniform("uPixel", pixelSize)
        pass2.setFloatsUniform("uColor", color)
        pass2.setFloatsUniform("uDetail", floatArrayOf(gamma, strength))
        pass2.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()

        historyIndex = 1 - historyIndex
        hasHistory = true
    }

    private fun ensureScratchTarget(): FboTarget =
        scratchTarget ?: FboTarget(width, height).also { scratchTarget = it }

    private fun ensureHistoryTargets(): Pair<FboTarget, FboTarget> {
        val a = historyA ?: FboTarget(width, height).also { historyA = it }
        val b = historyB ?: FboTarget(width, height).also { historyB = it }
        return if (historyIndex == 0) a to b else b to a
    }

    private fun createProgram(fragmentShader: String): GlProgram =
        GlProgram(ENHANCEMENT_VERTEX_SHADER, fragmentShader).apply {
            setBufferAttribute("aPosition", GlUtil.getNormalizedCoordinateBounds(), 4)
        }

    private fun ensureDeblockDebandProgram(): GlProgram =
        deblockDebandProgram ?: createProgram(DEBLOCK_DEBAND_FRAGMENT_SHADER).also { deblockDebandProgram = it }

    private fun ensureCasColorProgram(): GlProgram =
        casColorProgram ?: createProgram(CAS_COLOR_FRAGMENT_SHADER).also { casColorProgram = it }

    private fun ensureCnnFeaturesProgram(): GlProgram =
        cnnFeaturesProgram ?: createProgram(CNN_FEATURES_FRAGMENT_SHADER).also { cnnFeaturesProgram = it }

    private fun ensureCnnRestoreProgram(): GlProgram =
        cnnRestoreProgram ?: createProgram(CNN_RESTORE_FRAGMENT_SHADER).also { cnnRestoreProgram = it }

    private fun ensureTemporalDenoiseProgram(): GlProgram =
        temporalDenoiseProgram ?: createProgram(TEMPORAL_DENOISE_FRAGMENT_SHADER).also { temporalDenoiseProgram = it }

    private fun releaseFbos() {
        scratchTarget?.release()
        scratchTarget = null
        historyA?.release()
        historyA = null
        historyB?.release()
        historyB = null
        hasHistory = false
    }

    fun release() {
        releaseFbos()
        val programs = listOfNotNull(
            deblockDebandProgram,
            casColorProgram,
            cnnFeaturesProgram,
            cnnRestoreProgram,
            temporalDenoiseProgram,
        )
        deblockDebandProgram = null
        casColorProgram = null
        cnnFeaturesProgram = null
        cnnRestoreProgram = null
        temporalDenoiseProgram = null
        programs.forEach { it.delete() }
    }
}

private const val ENHANCEMENT_VERTEX_SHADER = """
    attribute vec4 aPosition;
    varying vec2 vUv;
    void main() {
        gl_Position = aPosition;
        vUv = aPosition.xy * 0.5 + 0.5;
    }
"""

private const val GLSL_CAS_FUNCTION = """
    vec3 sharpenCas(vec3 center, vec3 left, vec3 right, vec3 up, vec3 down, float strength) {
        center *= center;
        left *= left;
        right *= right;
        up *= up;
        down *= down;
        float low = min(center.g, min(min(left.g, right.g), min(up.g, down.g)));
        float high = max(center.g, max(max(left.g, right.g), max(up.g, down.g)));
        float headroom = clamp(min(low, 1.0 - high) / max(high, 0.000001), 0.0, 1.0);
        float w = -sqrt(headroom) / mix(8.0, 5.0, min(strength, 1.0));
        vec3 sharpened = (center + (left + right + up + down) * w) / (1.0 + 4.0 * w);
        return sqrt(clamp(mix(center, sharpened, strength), 0.0, 1.0));
    }
"""

private const val GLSL_COLOR_FUNCTION = """
    vec3 applyColorAndGamma(vec3 rgb, vec4 colorParam, float gammaVal) {
        float y = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
        vec2 chroma = vec2((rgb.b - y) / 1.8556, (rgb.r - y) / 1.5748);
        float c = cos(colorParam.w);
        float s = sin(colorParam.w);
        chroma = mat2(c, s, -s, c) * chroma * colorParam.z;
        rgb = vec3(
            y + 1.5748 * chroma.y,
            y - 0.187324 * chroma.x - 0.468124 * chroma.y,
            y + 1.8556 * chroma.x
        );
        rgb = (rgb - vec3(0.5)) * colorParam.y + vec3(0.5 + colorParam.x);
        return pow(max(rgb, vec3(0.0)), vec3(gammaVal));
    }
"""

// Вариант 1 (Pass 1): Edge-preserving Bilateral Deblock + Deband + micro-dither.
private const val DEBLOCK_DEBAND_FRAGMENT_SHADER = """
    precision highp float;
    uniform sampler2D uTexture;
    uniform vec2 uPixel;
    uniform float uStrength;
    varying vec2 vUv;

    float ign(vec2 coord) {
        return fract(52.9829189 * fract(dot(coord, vec2(0.06711056, 0.00583715))));
    }

    void main() {
        vec4 src = texture2D(uTexture, vUv);
        vec3 center = src.rgb;

        // 3x3 Bilateral filter: сглаживает блочность на плоских участках, не трогает края.
        float sigmaR = mix(0.045, 0.095, clamp(uStrength * 0.5, 0.0, 1.0));
        float invTwoSigmaR2 = 1.0 / (2.0 * sigmaR * sigmaR);
        vec3 acc = vec3(0.0);
        float wSum = 0.0;

        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                vec2 offset = vec2(float(dx), float(dy)) * uPixel;
                vec3 s = texture2D(uTexture, vUv + offset).rgb;
                vec3 diff = s - center;
                float spatialW = exp(-0.5 * float(dx * dx + dy * dy) / 1.5);
                float rangeW = exp(-dot(diff, diff) * invTwoSigmaR2);
                float w = spatialW * rangeW;
                acc += s * w;
                wSum += w;
            }
        }
        vec3 denoised = acc / max(wSum, 0.0001);

        // Deband: проверка диагональных соседей на расстоянии 2.5px.
        vec2 d1 = vec2(2.5, 2.5) * uPixel;
        vec2 d2 = vec2(2.5, -2.5) * uPixel;
        vec3 b1 = texture2D(uTexture, vUv + d1).rgb;
        vec3 b2 = texture2D(uTexture, vUv - d1).rgb;
        vec3 b3 = texture2D(uTexture, vUv + d2).rgb;
        vec3 b4 = texture2D(uTexture, vUv - d2).rgb;
        vec3 avgBand = (b1 + b2 + b3 + b4) * 0.25;
        vec3 maxDelta = max(max(abs(b1 - denoised), abs(b2 - denoised)),
                            max(abs(b3 - denoised), abs(b4 - denoised)));
        float bandMask = 1.0 - smoothstep(0.015, 0.045, max(maxDelta.r, max(maxDelta.g, maxDelta.b)));
        vec3 debanded = mix(denoised, avgBand, bandMask * 0.45);

        // Лёгкий triangular dither (1/255) против ступенек в тёмных сценах.
        float n = (ign(gl_FragCoord.xy) - 0.5) * (1.2 / 255.0);
        gl_FragColor = vec4(clamp(debanded + vec3(n), 0.0, 1.0), src.a);
    }
"""

// Общий Pass 2 для Варианта 1 и Варианта 3: AMD FidelityFX CAS + цветокоррекция.
private const val CAS_COLOR_FRAGMENT_SHADER = """
    precision highp float;
    uniform sampler2D uTexture;
    uniform vec2 uPixel;
    uniform vec4 uColor;
    uniform vec2 uDetail;
    varying vec2 vUv;

    $GLSL_CAS_FUNCTION
    $GLSL_COLOR_FUNCTION

    void main() {
        vec4 src = texture2D(uTexture, vUv);
        vec3 left = texture2D(uTexture, vUv - vec2(uPixel.x, 0.0)).rgb;
        vec3 right = texture2D(uTexture, vUv + vec2(uPixel.x, 0.0)).rgb;
        vec3 up = texture2D(uTexture, vUv + vec2(0.0, uPixel.y)).rgb;
        vec3 down = texture2D(uTexture, vUv - vec2(0.0, uPixel.y)).rgb;

        vec3 rgb = sharpenCas(src.rgb, left, right, up, down, uDetail.y);
        rgb = applyColorAndGamma(rgb, uColor, uDetail.x);
        gl_FragColor = vec4(rgb, src.a);
    }
"""

// Вариант 2 (Pass 1): Свёрточный экстрактор признаков (Sobel X/Y, Laplacian, Edge Strength).
private const val CNN_FEATURES_FRAGMENT_SHADER = """
    precision highp float;
    uniform sampler2D uTexture;
    uniform vec2 uPixel;
    varying vec2 vUv;

    float luma(vec2 offset) {
        return dot(texture2D(uTexture, vUv + offset).rgb, vec3(0.299, 0.587, 0.114));
    }

    void main() {
        float tl = luma(vec2(-uPixel.x,  uPixel.y));
        float t  = luma(vec2( 0.0,       uPixel.y));
        float tr = luma(vec2( uPixel.x,  uPixel.y));
        float l  = luma(vec2(-uPixel.x,  0.0));
        float c  = luma(vec2( 0.0,       0.0));
        float r  = luma(vec2( uPixel.x,  0.0));
        float bl = luma(vec2(-uPixel.x, -uPixel.y));
        float b  = luma(vec2( 0.0,      -uPixel.y));
        float br = luma(vec2( uPixel.x, -uPixel.y));

        float gx = (tr + 2.0 * r + br) - (tl + 2.0 * l + bl);
        float gy = (bl + 2.0 * b + br) - (tl + 2.0 * t + tr);
        float lap = 4.0 * c - (l + r + t + b);
        float edgeMag = clamp(length(vec2(gx, gy)) * 1.25, 0.0, 1.0);

        // Кодируем знаковые признаки в [0..1] для RGBA8 текстуры.
        gl_FragColor = vec4(
            clamp(gx * 0.25 + 0.5, 0.0, 1.0),
            clamp(gy * 0.25 + 0.5, 0.0, 1.0),
            clamp(lap * 0.5 + 0.5, 0.0, 1.0),
            edgeMag
        );
    }
"""

// Вариант 2 (Pass 2): Реконструкция 1x Deblur (стягивание размытых граней по нормали градиента + residual).
private const val CNN_RESTORE_FRAGMENT_SHADER = """
    precision highp float;
    uniform sampler2D uTexture;
    uniform sampler2D uFeatures;
    uniform vec2 uPixel;
    uniform vec4 uColor;
    uniform vec2 uDetail;
    varying vec2 vUv;

    $GLSL_COLOR_FUNCTION

    void main() {
        vec4 src = texture2D(uTexture, vUv);
        vec4 feat = texture2D(uFeatures, vUv);

        vec2 grad = (feat.xy - 0.5) * 4.0;
        float lap = (feat.z - 0.5) * 2.0;
        float edgeMag = feat.w;

        float gradLen = length(grad);
        vec2 dir = gradLen > 0.001 ? (grad / gradLen) : vec2(0.0);

        // Сэмплинг перпендикулярно контуру для сужения размытой грани (edge-thinning / shock deblur).
        vec3 fwd = texture2D(uTexture, vUv + dir * uPixel).rgb;
        vec3 bwd = texture2D(uTexture, vUv - dir * uPixel).rgb;
        float lC = dot(src.rgb, vec3(0.299, 0.587, 0.114));
        float lF = dot(fwd, vec3(0.299, 0.587, 0.114));
        float lB = dot(bwd, vec3(0.299, 0.587, 0.114));

        // Определяем, в какую сторону от центра лежит более крутой перепад.
        vec3 targetEdge = abs(lF - lC) > abs(lB - lC) ? fwd : bwd;
        // Подавляем шум на плоских участках, активируем сжатие только на реальных контурах.
        float activeEdge = smoothstep(0.04, 0.22, edgeMag);
        float strength = clamp(uDetail.y, 0.0, 2.0);
        float thinAmount = clamp(0.32 * strength * activeEdge, 0.0, 0.65);

        vec3 deblurred = mix(src.rgb, targetEdge, thinAmount);

        // Когерентность лапласиана с соседними пикселями для подавления одиночного шума.
        float lapN = (texture2D(uFeatures, vUv + vec2(0.0, uPixel.y)).z - 0.5) * 2.0;
        float lapS = (texture2D(uFeatures, vUv - vec2(0.0, uPixel.y)).z - 0.5) * 2.0;
        float lapE = (texture2D(uFeatures, vUv + vec2(uPixel.x, 0.0)).z - 0.5) * 2.0;
        float lapW = (texture2D(uFeatures, vUv - vec2(uPixel.x, 0.0)).z - 0.5) * 2.0;
        float coherentLap = (lap * 2.0 + lapN + lapS + lapE + lapW) / 6.0;

        vec3 restored = clamp(deblurred + vec3(coherentLap * 0.22 * strength * activeEdge), 0.0, 1.0);
        vec3 rgb = applyColorAndGamma(restored, uColor, uDetail.x);
        gl_FragColor = vec4(rgb, src.a);
    }
"""

// Вариант 3 (Pass 1): Временное шумоподавление (motion-adaptive Temporal Denoise).
private const val TEMPORAL_DENOISE_FRAGMENT_SHADER = """
    precision highp float;
    uniform sampler2D uTexture;
    uniform sampler2D uHistory;
    uniform vec2 uPixel;
    uniform float uHasHistory;
    varying vec2 vUv;

    float diffAt(vec2 offset) {
        vec3 c = texture2D(uTexture, vUv + offset).rgb;
        vec3 h = texture2D(uHistory, vUv + offset).rgb;
        return dot(abs(c - h), vec3(0.3333));
    }

    void main() {
        vec4 src = texture2D(uTexture, vUv);
        if (uHasHistory < 0.5) {
            gl_FragColor = src;
            return;
        }

        vec3 prev = texture2D(uHistory, vUv).rgb;
        // 5-точечная оценка движения, устойчивая к одиночному шуму сжатия.
        float d = (
            diffAt(vec2(0.0, 0.0)) * 2.0 +
            diffAt(vec2(uPixel.x, 0.0)) +
            diffAt(vec2(-uPixel.x, 0.0)) +
            diffAt(vec2(0.0, uPixel.y)) +
            diffAt(vec2(0.0, -uPixel.y))
        ) / 6.0;

        // В статике/медленном движении смешиваем с историей, в динамике отключаем чтобы не было шлейфов.
        float motion = smoothstep(0.02, 0.085, d);
        float alpha = mix(0.28, 1.0, motion);
        vec3 denoised = mix(prev, src.rgb, alpha);
        gl_FragColor = vec4(denoised, src.a);
    }
"""
