package com.client.xvideos.common.videoplayer.filters

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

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
                values[4].coerceIn(-100, 100), values[5].coerceIn(-5, 5),
            )
        }
    }

    fun encode() = listOf(brightness, saturation, contrast, gamma, hue, sharpness).joinToString(",")
}

internal class VideoFilterPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("video_filters", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(VideoFilterValues.decode(preferences.getString("values", null)))
    val flow = current.asStateFlow()
    val values: VideoFilterValues get() = current.value

    fun update(values: VideoFilterValues, persist: Boolean = false) {
        current.value = values
        if (persist) persist()
    }

    fun persist() {
        preferences.edit().putString("values", values.encode()).apply()
    }

    companion object {
        private var instance: VideoFilterPreferences? = null

        @Synchronized
        fun get(context: Context) = instance ?: VideoFilterPreferences(context.applicationContext).also { instance = it }
    }
}

@Composable
internal fun rememberVideoFilterPreferences(): VideoFilterPreferences {
    val context = LocalContext.current
    return remember(context) { VideoFilterPreferences.get(context) }
}

private enum class FilterPreset(val title: String, val values: VideoFilterValues) {
    Neutral("Без фильтра", VideoFilterValues.Neutral),
    Vivid("Насыщенный", VideoFilterValues(brightness = 5, saturation = 25, contrast = 15)),
    Warm("Тёплый", VideoFilterValues(brightness = 4, saturation = 10, contrast = 5, gamma = 5, hue = 9)),
    Cool("Холодный", VideoFilterValues(saturation = 5, contrast = 8, hue = -9)),
    Pastel("Пастель", VideoFilterValues(brightness = 8, saturation = -15, contrast = -10, gamma = 5)),
    Cinema("Кино", VideoFilterValues(brightness = -4, saturation = -10, contrast = 20, gamma = -5, hue = 3)),
    Drama("Драматичный", VideoFilterValues(brightness = -8, saturation = 15, contrast = 30, gamma = -10)),
    Night("Ночной", VideoFilterValues(brightness = -16, saturation = -5, contrast = 5, gamma = -10)),
    Vintage("Ретро", VideoFilterValues(brightness = 4, saturation = -20, contrast = 10, hue = 12)),
    Soft("Мягкие цвета", VideoFilterValues(brightness = 6, saturation = 15, contrast = -5, gamma = 5, hue = 3)),
    Neon("Неон", VideoFilterValues(brightness = 4, saturation = 40, contrast = 20)),
    DeepBlack("Глубокий чёрный", VideoFilterValues(brightness = -12, saturation = 5, contrast = 25, gamma = -15)),
}

@Composable
fun VideoFiltersButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = Color.Black.copy(alpha = 0.55f),
            contentColor = Color.White,
        ),
    ) {
        Icon(Icons.Filled.Tune, contentDescription = "Фильтры изображения")
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VideoFiltersSheet(onDismiss: () -> Unit) {
    val preferences = rememberVideoFilterPreferences()
    val values by preferences.flow.collectAsState()
    val close = {
        preferences.persist()
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = close) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Фильтры изображения", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = close) {
                        Icon(Icons.Filled.Close, contentDescription = "Закрыть")
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = values == preset.values,
                            onClick = { preferences.update(preset.values, persist = true) },
                            label = { Text(preset.title) },
                        )
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ручная настройка", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { preferences.update(VideoFilterValues.Neutral, persist = true) }) {
                        Text("Сбросить")
                    }
                }
            }
            item {
                FilterSlider("Яркость", values.brightness, onFinished = preferences::persist) {
                    preferences.update(preferences.values.copy(brightness = it))
                }
            }
            item {
                FilterSlider("Насыщенность", values.saturation, onFinished = preferences::persist) {
                    preferences.update(preferences.values.copy(saturation = it))
                }
            }
            item {
                FilterSlider("Контраст", values.contrast, onFinished = preferences::persist) {
                    preferences.update(preferences.values.copy(contrast = it))
                }
            }
            item {
                FilterSlider("Гамма", values.gamma, onFinished = preferences::persist) {
                    preferences.update(preferences.values.copy(gamma = it))
                }
            }
            item {
                FilterSlider("Цветовой тон", values.hue, onFinished = preferences::persist) {
                    preferences.update(preferences.values.copy(hue = it))
                }
            }
            item {
                FilterSlider("Резкость", values.sharpness, limit = 5, onFinished = preferences::persist) {
                    preferences.update(preferences.values.copy(sharpness = it))
                }
            }
        }
    }
}

@Composable
private fun FilterSlider(label: String, value: Int, limit: Int = 100, onFinished: () -> Unit, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Text(value.toString())
    }
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.roundToInt()) },
        onValueChangeFinished = onFinished,
        valueRange = -limit.toFloat()..limit.toFloat(),
        steps = if (limit == 5) 9 else 0,
        modifier = Modifier.fillMaxWidth(),
    )
}
