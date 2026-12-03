package com.client.xvideos.l.ui.screens.screenFullScreen.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val enhancementJson = Json { ignoreUnknownKeys = true }

internal enum class LPictureEnhancementMode(
    val nativeId: Int,
    val label: String,
    val asset: String? = null,
    val portrait: Boolean = false,
) {
    Off(0, "Выкл."),
    Clahe(1, "CLAHE"),
    AdaptiveLut(2, "Adaptive 3D LUT", "adaptive-lut.onnx"),
    SvdLut(3, "SVDLUT · FiveK", "svdlut.onnx"),
    Ppr10kA(3, "SVDLUT · PPR10K A", "svdlut-ppr10k-a.onnx", portrait = true),
    Ppr10kB(3, "SVDLUT · PPR10K B", "svdlut-ppr10k-b.onnx", portrait = true),
    Ppr10kC(3, "SVDLUT · PPR10K C", "svdlut-ppr10k-c.onnx", portrait = true),
    LocalLaplacian(4, "Fast Local Laplacian"),
    CsrNet(2, "CSRNet", "csrnet.onnx"),
    GuidedTone(5, "Guided Filter · тона"),
    HdrNet(6, "HDRNet", "hdrnet.onnx"),
    ZeroDce(7, "Zero-DCE++", "zero-dce-plus-plus.onnx"),
}

@Serializable
internal data class LPictureEnhancementOptions(
    val strength: Int,
    val protectTones: Boolean = true,
    val clip: Int = 200,
    val vibrance: Int = 25,
    val detail: Int = 45,
    val localContrast: Int = 40,
    val shadows: Int = 55,
    val highlights: Int = 35,
)

@Serializable
internal data class LPictureEnhancementSettings(
    val mode: LPictureEnhancementMode = LPictureEnhancementMode.Off,
    val clahe: LPictureEnhancementOptions = LPictureEnhancementOptions(55),
    val adaptive: LPictureEnhancementOptions = LPictureEnhancementOptions(60),
    val spatial: LPictureEnhancementOptions = LPictureEnhancementOptions(60),
    val paused: Boolean = false,
    val laplacian: LPictureEnhancementOptions = LPictureEnhancementOptions(55),
    val csrNet: LPictureEnhancementOptions = LPictureEnhancementOptions(50),
    val guided: LPictureEnhancementOptions = LPictureEnhancementOptions(60),
    val hdrNet: LPictureEnhancementOptions = LPictureEnhancementOptions(50),
    val zeroDce: LPictureEnhancementOptions = LPictureEnhancementOptions(45),
) {
    val isOn: Boolean get() = mode != LPictureEnhancementMode.Off && !paused
    val enabled: Boolean get() = isOn && options.strength > 0

    fun toggled() = when (mode) {
        LPictureEnhancementMode.Off -> copy(mode = LPictureEnhancementMode.Clahe, paused = false)
        else -> copy(paused = !paused)
    }

    val options: LPictureEnhancementOptions
        get() = when (mode) {
            LPictureEnhancementMode.Off, LPictureEnhancementMode.Clahe -> clahe
            LPictureEnhancementMode.AdaptiveLut -> adaptive
            LPictureEnhancementMode.SvdLut,
            LPictureEnhancementMode.Ppr10kA, LPictureEnhancementMode.Ppr10kB, LPictureEnhancementMode.Ppr10kC -> spatial
            LPictureEnhancementMode.LocalLaplacian -> laplacian
            LPictureEnhancementMode.CsrNet -> csrNet
            LPictureEnhancementMode.GuidedTone -> guided
            LPictureEnhancementMode.HdrNet -> hdrNet
            LPictureEnhancementMode.ZeroDce -> zeroDce
        }

    fun withOptions(value: LPictureEnhancementOptions) = when (mode) {
        LPictureEnhancementMode.Off -> this
        LPictureEnhancementMode.Clahe -> copy(clahe = value)
        LPictureEnhancementMode.AdaptiveLut -> copy(adaptive = value)
        LPictureEnhancementMode.SvdLut,
        LPictureEnhancementMode.Ppr10kA, LPictureEnhancementMode.Ppr10kB, LPictureEnhancementMode.Ppr10kC ->
            copy(spatial = value)
        LPictureEnhancementMode.LocalLaplacian -> copy(laplacian = value)
        LPictureEnhancementMode.CsrNet -> copy(csrNet = value)
        LPictureEnhancementMode.GuidedTone -> copy(guided = value)
        LPictureEnhancementMode.HdrNet -> copy(hdrNet = value)
        LPictureEnhancementMode.ZeroDce -> copy(zeroDce = value)
    }

    fun encode(): String = enhancementJson.encodeToString(this)

    companion object {
        fun decode(value: String): LPictureEnhancementSettings =
            runCatching { enhancementJson.decodeFromString<LPictureEnhancementSettings>(value) }
                .getOrElse { LPictureEnhancementSettings() }
    }
}
