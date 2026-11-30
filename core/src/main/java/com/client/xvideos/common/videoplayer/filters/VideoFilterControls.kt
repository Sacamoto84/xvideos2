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

internal data class VideoFilterState(
    val saved: VideoFilterValues,
    val bypassed: Set<VideoFilterParameter> = emptySet(),
    val preferCas: Boolean = false,
    val enhancementMode: VideoEnhancementMode = VideoEnhancementMode.Standard,
    val enhancementBypassed: Boolean = false,
) {
    val applied = bypassed.fold(saved) { values, parameter -> parameter.write(values, 0) }
    val appliedEnhancementMode: VideoEnhancementMode
        get() = if (enhancementBypassed) VideoEnhancementMode.Standard else enhancementMode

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
        )
    )
    val flow = current.asStateFlow()
    val appliedValues: VideoFilterValues get() = current.value.applied
    val preferCas: Boolean get() = current.value.preferCas
    val appliedEnhancementMode: VideoEnhancementMode get() = current.value.appliedEnhancementMode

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
            .apply()
    }

    companion object {
        private var instance: VideoFilterPreferences? = null

        @Synchronized
        fun get(context: Context) = instance ?: VideoFilterPreferences(context.applicationContext).also { instance = it }
    }
}
