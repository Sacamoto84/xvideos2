package com.client.xvideos.common.videoplayer.filters

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class VideoFilterValues(
    val brightness: Int = 0,
    val saturation: Int = 0,
    val contrast: Int = 0,
    val gamma: Int = 0,
    val hue: Int = 0,
    val sharpness: Int = 0,
) {
    companion object {
        val Neutral = VideoFilterValues()

        fun decode(encoded: String?): VideoFilterValues {
            val values = encoded?.split(',')?.map { it.toIntOrNull() ?: return Neutral }
            if (values?.size != 6) return Neutral
            return VideoFilterValues(
                values[0].coerceIn(-100, 100), values[1].coerceIn(-100, 100),
                values[2].coerceIn(-100, 100), values[3].coerceIn(-100, 100),
                values[4].coerceIn(-100, 100), values[5].coerceIn(VideoFilterParameter.Sharpness.range),
            )
        }
    }

    fun encode() = listOf(brightness, saturation, contrast, gamma, hue, sharpness).joinToString(",")
}

internal enum class VideoFilterParameter(
    val title: String,
    val read: (VideoFilterValues) -> Int,
    val write: (VideoFilterValues, Int) -> VideoFilterValues,
    val range: IntRange = -100..100,
) {
    Brightness("Яркость", VideoFilterValues::brightness, { values, value -> values.copy(brightness = value) }),
    Contrast("Контраст", VideoFilterValues::contrast, { values, value -> values.copy(contrast = value) }),
    Saturation("Насыщенность", VideoFilterValues::saturation, { values, value -> values.copy(saturation = value) }),
    Gamma("Гамма", VideoFilterValues::gamma, { values, value -> values.copy(gamma = value) }),
    Hue("Цветовой тон", VideoFilterValues::hue, { values, value -> values.copy(hue = value) }),
    Sharpness("Резкость", VideoFilterValues::sharpness, { values, value -> values.copy(sharpness = value) }, range = -5..20),
}

internal data class VideoEnhancementSettings(
    val deblock: Int = DEFAULT_STRENGTH,
    val cnnGain: Int = DEFAULT_STRENGTH,
    val temporalDenoise: Int = DEFAULT_STRENGTH,
    val clarity: Int = DEFAULT_STRENGTH,
) {
    companion object {
        const val DEFAULT_STRENGTH = 10
        val Default = VideoEnhancementSettings()

        fun decode(encoded: String?): VideoEnhancementSettings {
            val values = encoded?.split(',')?.map { it.toIntOrNull() ?: return Default }
            if (values?.size != 4) return Default
            return VideoEnhancementSettings(
                deblock = values[0].coerceIn(VideoEnhancementParameter.Deblock.range),
                cnnGain = values[1].coerceIn(VideoEnhancementParameter.CnnGain.range),
                temporalDenoise = values[2].coerceIn(VideoEnhancementParameter.TemporalDenoise.range),
                clarity = values[3].coerceIn(VideoEnhancementParameter.Clarity.range),
            )
        }
    }

    fun encode() = listOf(deblock, cnnGain, temporalDenoise, clarity).joinToString(",")
}

internal enum class VideoEnhancementParameter(
    val mode: VideoEnhancementMode,
    val title: String,
    val read: (VideoEnhancementSettings) -> Int,
    val write: (VideoEnhancementSettings, Int) -> VideoEnhancementSettings,
    val range: IntRange = 0..20,
) {
    Deblock(
        mode = VideoEnhancementMode.DeblockDebandCas,
        title = "Деблокинг",
        read = VideoEnhancementSettings::deblock,
        write = { settings, value -> settings.copy(deblock = value) },
    ),
    CnnGain(
        mode = VideoEnhancementMode.Anime4kRestore,
        title = "Усиление CNN",
        read = VideoEnhancementSettings::cnnGain,
        write = { settings, value -> settings.copy(cnnGain = value) },
    ),
    TemporalDenoise(
        mode = VideoEnhancementMode.TemporalCas,
        title = "Шумодав",
        read = VideoEnhancementSettings::temporalDenoise,
        write = { settings, value -> settings.copy(temporalDenoise = value) },
    ),
    Clarity(
        mode = VideoEnhancementMode.ClarityCas,
        title = "Микроконтраст",
        read = VideoEnhancementSettings::clarity,
        write = { settings, value -> settings.copy(clarity = value) },
    );

    companion object {
        fun forMode(mode: VideoEnhancementMode): VideoEnhancementParameter? =
            entries.firstOrNull { it.mode == mode }
    }
}

internal data class VideoFilterState(
    val saved: VideoFilterValues,
    val bypassed: Set<VideoFilterParameter> = emptySet(),
    val preferCas: Boolean = false,
    val enhancementMode: VideoEnhancementMode = VideoEnhancementMode.Standard,
    val enhancementBypassed: Boolean = false,
    val enhancementSettings: VideoEnhancementSettings = VideoEnhancementSettings.Default,
    val bypassedEnhancements: Set<VideoEnhancementParameter> = emptySet(),
) {
    val applied = bypassed.fold(saved) { values, parameter -> parameter.write(values, 0) }
    val appliedEnhancementMode: VideoEnhancementMode
        get() = if (enhancementBypassed) VideoEnhancementMode.Standard else enhancementMode
    val hasActiveEffects: Boolean
        get() = applied != VideoFilterValues.Neutral || appliedEnhancementMode != VideoEnhancementMode.Standard
    val appliedEnhancementSettings: VideoEnhancementSettings
        get() = bypassedEnhancements.fold(enhancementSettings) { settings, parameter ->
            parameter.write(settings, 0)
        }

    fun toggleEnhancement(): VideoFilterState =
        if (enhancementMode == VideoEnhancementMode.Standard) this else copy(enhancementBypassed = !enhancementBypassed)

    fun cycleEnhancement(): VideoFilterState =
        copy(enhancementMode = enhancementMode.next(), enhancementBypassed = false)

    fun toggle(parameter: VideoFilterParameter): VideoFilterState {
        if (parameter.read(saved) == 0) return this
        val updated = if (parameter in bypassed) bypassed - parameter else bypassed + parameter
        return copy(bypassed = updated)
    }

    fun adjust(parameter: VideoFilterParameter, delta: Int): VideoFilterState {
        val value = (parameter.read(saved) + delta).coerceIn(parameter.range)
        return copy(saved = parameter.write(saved, value), bypassed = bypassed - parameter)
    }

    fun toggleEnhancementParameter(parameter: VideoEnhancementParameter): VideoFilterState {
        if (parameter.read(enhancementSettings) == 0) return this
        val updated = if (parameter in bypassedEnhancements) {
            bypassedEnhancements - parameter
        } else {
            bypassedEnhancements + parameter
        }
        return copy(bypassedEnhancements = updated)
    }

    fun adjustEnhancementParameter(parameter: VideoEnhancementParameter, delta: Int): VideoFilterState {
        val value = (parameter.read(enhancementSettings) + delta).coerceIn(parameter.range)
        return copy(
            enhancementSettings = parameter.write(enhancementSettings, value),
            bypassedEnhancements = bypassedEnhancements - parameter,
        )
    }
}

internal class VideoFilterPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("video_filters", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(
        VideoFilterState(
            saved = VideoFilterValues.decode(preferences.getString("values", null)),
            bypassed = preferences.getStringSet("bypassed", emptySet()).orEmpty().let { names ->
                VideoFilterParameter.entries.filterTo(mutableSetOf()) { it.name in names }
            },
            preferCas = preferences.getBoolean("prefer_cas", false),
            enhancementMode = VideoEnhancementMode.fromName(preferences.getString("enhancement_mode", null)),
            enhancementBypassed = preferences.getBoolean("enhancement_bypassed", false),
            enhancementSettings = VideoEnhancementSettings.decode(preferences.getString("enhancement_settings", null)),
            bypassedEnhancements = preferences.getStringSet("bypassed_enhancements", emptySet()).orEmpty().let { names ->
                VideoEnhancementParameter.entries.filterTo(mutableSetOf()) { it.name in names }
            },
        )
    )
    val flow = current.asStateFlow()
    val appliedValues: VideoFilterValues get() = current.value.applied
    val preferCas: Boolean get() = current.value.preferCas
    val appliedEnhancementMode: VideoEnhancementMode get() = current.value.appliedEnhancementMode
    val appliedEnhancementSettings: VideoEnhancementSettings get() = current.value.appliedEnhancementSettings

    fun update(change: (VideoFilterState) -> VideoFilterState) {
        val updated = change(current.value)
        if (updated == current.value) return
        current.value = updated
        preferences.edit()
            .putString("values", updated.saved.encode())
            .putStringSet("bypassed", updated.bypassed.mapTo(mutableSetOf()) { it.name })
            .putBoolean("prefer_cas", updated.preferCas)
            .putString("enhancement_mode", updated.enhancementMode.name)
            .putBoolean("enhancement_bypassed", updated.enhancementBypassed)
            .putString("enhancement_settings", updated.enhancementSettings.encode())
            .putStringSet("bypassed_enhancements", updated.bypassedEnhancements.mapTo(mutableSetOf()) { it.name })
            .apply()
    }

    companion object {
        private var instance: VideoFilterPreferences? = null

        @Synchronized
        fun get(context: Context) = instance ?: VideoFilterPreferences(context.applicationContext).also { instance = it }
    }
}
