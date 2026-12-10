package com.client.xvideos.common.imageenhancement

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val enhancementJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

internal enum class PictureEnhancementMode(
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
    GuidedTone(5, "Guided Filter · тона"),
    ZeroDce(7, "Zero-DCE++", "zero-dce-plus-plus.onnx"),
}

@Serializable
internal data class PictureEnhancementOptions(
    val strength: Int,
    val protectTones: Boolean = true,
    val clip: Int = 200,
    val vibrance: Int = 25,
    val shadows: Int = 55,
    val highlights: Int = 35,
)

@Serializable
internal data class PictureEnhancementSettings(
    val mode: PictureEnhancementMode = PictureEnhancementMode.Off,
    val clahe: PictureEnhancementOptions = PictureEnhancementOptions(55),
    val adaptive: PictureEnhancementOptions = PictureEnhancementOptions(60),
    val spatial: PictureEnhancementOptions = PictureEnhancementOptions(60),
    val paused: Boolean = false,
    val guided: PictureEnhancementOptions = PictureEnhancementOptions(60),
    val zeroDce: PictureEnhancementOptions = PictureEnhancementOptions(45),
) {
    val isOn: Boolean get() = mode != PictureEnhancementMode.Off && !paused
    val enabled: Boolean get() = isOn && options.strength > 0

    fun toggled() = when (mode) {
        PictureEnhancementMode.Off -> copy(mode = PictureEnhancementMode.Clahe, paused = false)
        else -> copy(paused = !paused)
    }

    val options: PictureEnhancementOptions
        get() = when (mode) {
            PictureEnhancementMode.Off, PictureEnhancementMode.Clahe -> clahe
            PictureEnhancementMode.AdaptiveLut -> adaptive
            PictureEnhancementMode.SvdLut,
            PictureEnhancementMode.Ppr10kA, PictureEnhancementMode.Ppr10kB, PictureEnhancementMode.Ppr10kC -> spatial
            PictureEnhancementMode.GuidedTone -> guided
            PictureEnhancementMode.ZeroDce -> zeroDce
        }

    fun withOptions(value: PictureEnhancementOptions) = when (mode) {
        PictureEnhancementMode.Off -> this
        PictureEnhancementMode.Clahe -> copy(clahe = value)
        PictureEnhancementMode.AdaptiveLut -> copy(adaptive = value)
        PictureEnhancementMode.SvdLut,
        PictureEnhancementMode.Ppr10kA, PictureEnhancementMode.Ppr10kB, PictureEnhancementMode.Ppr10kC ->
            copy(spatial = value)
        PictureEnhancementMode.GuidedTone -> copy(guided = value)
        PictureEnhancementMode.ZeroDce -> copy(zeroDce = value)
    }

    fun encode(): String = enhancementJson.encodeToString(this)

    companion object {
        fun decode(value: String): PictureEnhancementSettings =
            runCatching { enhancementJson.decodeFromString<PictureEnhancementSettings>(value) }
                .getOrElse { PictureEnhancementSettings() }
    }
}
