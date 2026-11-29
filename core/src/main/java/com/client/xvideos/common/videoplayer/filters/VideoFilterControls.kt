package com.client.xvideos.common.videoplayer.filters

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Exposure
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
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
                values[4].coerceIn(-100, 100), values[5].coerceIn(-5, 5),
            )
        }
    }

    fun encode() = listOf(brightness, saturation, contrast, gamma, hue, sharpness).joinToString(",")
}

internal enum class VideoFilterParameter(
    val title: String,
    val read: (VideoFilterValues) -> Int,
    val write: (VideoFilterValues, Int) -> VideoFilterValues,
    val limit: Int = 100,
) {
    Brightness("Яркость", VideoFilterValues::brightness, { values, value -> values.copy(brightness = value) }),
    Contrast("Контраст", VideoFilterValues::contrast, { values, value -> values.copy(contrast = value) }),
    Saturation("Насыщенность", VideoFilterValues::saturation, { values, value -> values.copy(saturation = value) }),
    Gamma("Гамма", VideoFilterValues::gamma, { values, value -> values.copy(gamma = value) }),
    Hue("Цветовой тон", VideoFilterValues::hue, { values, value -> values.copy(hue = value) }),
    Sharpness("Резкость", VideoFilterValues::sharpness, { values, value -> values.copy(sharpness = value) }, limit = 5),
}

internal data class VideoFilterState(
    val saved: VideoFilterValues,
    val bypassed: Set<VideoFilterParameter> = emptySet(),
) {
    val applied = bypassed.fold(saved) { values, parameter -> parameter.write(values, 0) }

    fun toggle(parameter: VideoFilterParameter): VideoFilterState {
        if (parameter.read(saved) == 0) return this
        val updated = if (parameter in bypassed) bypassed - parameter else bypassed + parameter
        return copy(bypassed = updated)
    }

    fun adjust(parameter: VideoFilterParameter, delta: Int): VideoFilterState {
        val value = (parameter.read(saved) + delta).coerceIn(-parameter.limit, parameter.limit)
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
        )
    )
    val flow = current.asStateFlow()
    val appliedValues: VideoFilterValues get() = current.value.applied

    fun update(change: (VideoFilterState) -> VideoFilterState) {
        val updated = change(current.value)
        if (updated == current.value) return
        current.value = updated
        preferences.edit()
            .putString("values", updated.saved.encode())
            .putStringSet("bypassed", updated.bypassed.mapTo(mutableSetOf()) { it.name })
            .apply()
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
fun VideoFiltersControl(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        IconButton(
            onClick = { onExpandedChange(!expanded) },
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = Color.Black.copy(alpha = 0.55f),
                contentColor = Color.White,
            ),
        ) {
            Icon(Icons.Filled.Tune, contentDescription = "Фильтры изображения")
        }

        var showPresets by remember(expanded) { mutableStateOf(false) }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier.width(248.dp),
            shape = RoundedCornerShape(12.dp),
            containerColor = Color(0xEB1C1C20),
            tonalElevation = 0.dp,
            scrollState = key(expanded, showPresets) { rememberScrollState() },
        ) {
            val preferences = rememberVideoFilterPreferences()
            val state by preferences.flow.collectAsState()

            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (showPresets) {
                    IconButton(onClick = { showPresets = false }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "К ручной настройке",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text("Пресеты", Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.bodySmall)
                } else {
                    TextButton(onClick = { showPresets = true }, modifier = Modifier.weight(1f)) {
                        Text("Пресеты", color = Color.White, style = MaterialTheme.typography.bodySmall)
                    }
                }
                IconButton(onClick = { onExpandedChange(false) }) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Закрыть фильтры",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (showPresets) {
                FilterPreset.entries.forEach { preset ->
                    val selected = state.bypassed.isEmpty() && state.saved == preset.values
                    DropdownMenuItem(
                        text = { Text(preset.title, color = Color.White, style = MaterialTheme.typography.bodySmall) },
                        onClick = { preferences.update { VideoFilterState(preset.values) } },
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        trailingIcon = {
                            if (selected) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "Выбран",
                                    tint = ActiveFilterColor,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                }
            } else {
                VideoFilterParameter.entries.forEach { parameter ->
                    FilterRow(
                        parameter = parameter,
                        saved = parameter.read(state.saved),
                        bypassed = parameter in state.bypassed,
                        onToggle = { preferences.update { it.toggle(parameter) } },
                        onAdjust = { delta -> preferences.update { it.adjust(parameter, delta) } },
                    )
                }
            }
        }
    }
}

private val ActiveFilterColor = Color(0xFF8ACBFF)

@Composable
private fun FilterRow(
    parameter: VideoFilterParameter,
    saved: Int,
    bypassed: Boolean,
    onToggle: () -> Unit,
    onAdjust: (Int) -> Unit,
) {
    val applied = if (bypassed) 0 else saved
    val icon = when (parameter) {
        VideoFilterParameter.Brightness -> Icons.Filled.Brightness6
        VideoFilterParameter.Contrast -> Icons.Filled.Contrast
        VideoFilterParameter.Saturation -> Icons.Filled.Palette
        VideoFilterParameter.Gamma -> Icons.Filled.Exposure
        VideoFilterParameter.Hue -> Icons.Filled.Colorize
        VideoFilterParameter.Sharpness -> Icons.Filled.ChangeHistory
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconToggleButton(
            checked = saved != 0 && !bypassed,
            enabled = saved != 0,
            onCheckedChange = { onToggle() },
            modifier = Modifier.semantics {
                if (bypassed) stateDescription = "Отключено, сохранено $saved"
            },
        ) {
            Icon(
                icon,
                contentDescription = "${parameter.title}. Включить или отключить коррекцию",
                tint = if (saved != 0 && !bypassed) ActiveFilterColor else Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = { onAdjust(-1) }, enabled = saved > -parameter.limit || bypassed) {
            Icon(
                Icons.Filled.Remove,
                contentDescription = "${parameter.title}. Уменьшить",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = "${parameter.title}: $applied",
            modifier = Modifier.weight(1f),
            color = Color.White,
            style = MaterialTheme.typography.bodySmall,
        )
        IconButton(onClick = { onAdjust(1) }, enabled = saved < parameter.limit || bypassed) {
            Icon(
                Icons.Filled.Add,
                contentDescription = "${parameter.title}. Увеличить",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
