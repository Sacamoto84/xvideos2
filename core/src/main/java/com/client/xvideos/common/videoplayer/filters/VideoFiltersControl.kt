package com.client.xvideos.common.videoplayer.filters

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.unit.dp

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
    showCas: Boolean = false,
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
            val context = LocalContext.current
            val preferences = remember(context) { VideoFilterPreferences.get(context) }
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
                        onClick = { preferences.update { it.copy(saved = preset.values, bypassed = emptySet()) } },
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
                    if (showCas && parameter == VideoFilterParameter.Sharpness) {
                        TextButton(
                            onClick = { preferences.update { it.copy(preferCas = !it.preferCas) } },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (state.preferCas) "Метод резкости · CAS" else "Метод резкости · обычный",
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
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

internal val ActiveFilterColor = Color(0xFF8ACBFF)
