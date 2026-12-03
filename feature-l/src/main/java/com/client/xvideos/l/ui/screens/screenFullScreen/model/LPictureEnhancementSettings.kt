package com.client.xvideos.l.ui.screens.screenFullScreen.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal enum class LPictureEnhancementMode(val nativeId: Int, val label: String) {
    Off(0, "Выкл."),
    Clahe(1, "CLAHE"),
    AdaptiveLut(2, "Adaptive 3D LUT"),
    SvdLut(3, "SVDLUT"),
}

@Serializable
internal data class LPictureEnhancementOptions(
    val strength: Int,
    val protectTones: Boolean = true,
    val clip: Int = 200,
    val vibrance: Int = 25,
    val spatial: Int = 100,
)

@Serializable
internal data class LPictureEnhancementSettings(
    val mode: LPictureEnhancementMode = LPictureEnhancementMode.Off,
    val clahe: LPictureEnhancementOptions = LPictureEnhancementOptions(55),
    val adaptive: LPictureEnhancementOptions = LPictureEnhancementOptions(60),
    val spatial: LPictureEnhancementOptions = LPictureEnhancementOptions(60),
) {
    val enabled: Boolean get() = mode != LPictureEnhancementMode.Off && options.strength > 0

    val options: LPictureEnhancementOptions
        get() = when (mode) {
            LPictureEnhancementMode.Off, LPictureEnhancementMode.Clahe -> clahe
            LPictureEnhancementMode.AdaptiveLut -> adaptive
            LPictureEnhancementMode.SvdLut -> spatial
        }

    fun withOptions(value: LPictureEnhancementOptions) = when (mode) {
        LPictureEnhancementMode.Off -> this
        LPictureEnhancementMode.Clahe -> copy(clahe = value)
        LPictureEnhancementMode.AdaptiveLut -> copy(adaptive = value)
        LPictureEnhancementMode.SvdLut -> copy(spatial = value)
    }

    fun encode(): String = Json.encodeToString(this)

    companion object {
        fun decode(value: String): LPictureEnhancementSettings =
            runCatching { Json.decodeFromString<LPictureEnhancementSettings>(value) }
                .getOrElse { LPictureEnhancementSettings() }
    }
}
