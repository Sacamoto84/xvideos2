package com.client.xvideos.common.videoplayer.filters

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
internal fun VideoFiltersPresetsList(
    state: VideoFilterState,
    onSelectValues: (VideoFilterValues) -> Unit,
) {
    Column {
        FilterPreset.entries.forEach { preset ->
            val selected = state.bypassed.isEmpty() && state.saved == preset.values
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSelectValues(preset.values) }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    preset.title,
                    modifier = Modifier.weight(1f),
                    color = Color.White,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                )
                if (selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "Выбран",
                        tint = ActiveFilterColor,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}
