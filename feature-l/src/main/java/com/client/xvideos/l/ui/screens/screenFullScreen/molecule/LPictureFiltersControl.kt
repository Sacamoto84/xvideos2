package com.client.xvideos.l.ui.screens.screenFullScreen.molecule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.client.xvideos.l.ui.screens.screenFullScreen.model.LPictureFilters
import kotlin.math.roundToInt

private val picturePresets = listOf(
    "Оригинал" to LPictureFilters(),
    "Цветная манга" to LPictureFilters(brightness = 0.02f, contrast = 1.12f, saturation = 1.22f),
    "Мягкие цвета" to LPictureFilters(brightness = 0.03f, contrast = 0.94f, saturation = 0.88f),
    "Ч/б" to LPictureFilters(contrast = 1.15f, saturation = 0f),
)

@Composable
internal fun LPictureFiltersControl(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    filters: LPictureFilters,
    onFiltersChange: (LPictureFilters) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        IconButton(onClick = { onExpandedChange(!expanded) }) {
            Icon(Icons.Default.Tune, contentDescription = "Фильтры картинки", tint = Color.White)
        }

        if (expanded) {
            val density = LocalDensity.current
            val screenHeight = LocalConfiguration.current.screenHeightDp.dp
            Popup(
                alignment = Alignment.TopEnd,
                offset = with(density) { IntOffset(0, 48.dp.roundToPx()) },
                onDismissRequest = { onExpandedChange(false) },
                properties = PopupProperties(focusable = true),
            ) {
                Surface(
                    modifier = Modifier.widthIn(max = 280.dp).heightIn(max = screenHeight * 0.65f),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shadowElevation = 6.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Фильтры картинки", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            IconButton(
                                onClick = { onExpandedChange(false) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Закрыть фильтры", modifier = Modifier.size(20.dp))
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            picturePresets.forEach { (name, preset) ->
                                FilterChip(
                                    selected = filters == preset,
                                    onClick = { onFiltersChange(preset) },
                                    label = { Text(name) },
                                )
                            }
                        }
                        PictureFilterSlider("Яркость", filters.brightness, -0.25f..0.25f, neutral = 0f) {
                            onFiltersChange(filters.copy(brightness = it))
                        }
                        PictureFilterSlider("Контраст", filters.contrast, 0.5f..1.5f, neutral = 1f) {
                            onFiltersChange(filters.copy(contrast = it))
                        }
                        PictureFilterSlider("Насыщенность", filters.saturation, 0f..2f, neutral = 1f) {
                            onFiltersChange(filters.copy(saturation = it))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PictureFilterSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    neutral: Float,
    onValueChange: (Float) -> Unit,
) {
    val percent = ((value - neutral) * 100).roundToInt()
    CompactPictureSlider(
        title = label,
        valueText = if (percent > 0) "+$percent%" else "$percent%",
        value = value,
        range = range,
        onValueChange = onValueChange,
    )
}

@Composable
internal fun CompactPictureSlider(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(valueText, style = MaterialTheme.typography.bodySmall)
    }
    val state = remember(range) { SliderState(value = value, trackRange = range) }
    state.value = value
    val interactionSource = remember { MutableInteractionSource() }
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 32.dp) {
        Slider(
            state = state,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            interactionSource = interactionSource,
            modifier = Modifier.fillMaxWidth().height(32.dp)
                .semantics { contentDescription = title },
            thumb = { SliderDefaults.Thumb(interactionSource, thumbSize = DpSize(14.dp, 14.dp)) },
            track = {
                SliderDefaults.Track(
                    sliderState = it,
                    modifier = Modifier.height(4.dp),
                    thumbTrackGapSize = 0.dp,
                    drawStopIndicator = null,
                )
            },
        )
    }
}
