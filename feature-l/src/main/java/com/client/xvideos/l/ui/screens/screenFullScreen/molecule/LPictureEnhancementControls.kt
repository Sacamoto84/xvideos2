package com.client.xvideos.l.ui.screens.screenFullScreen.molecule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.client.xvideos.l.ui.screens.screenFullScreen.model.LPictureEnhancementMode
import com.client.xvideos.l.ui.screens.screenFullScreen.model.LPictureEnhancementSettings
import kotlin.math.roundToInt

@Composable
internal fun LPictureEnhancementControls(
    settings: LPictureEnhancementSettings,
    onChange: (LPictureEnhancementSettings) -> Unit,
) {
    Text("Автоулучшение", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LPictureEnhancementMode.entries.forEach { mode ->
            FilterChip(
                selected = mode == settings.mode,
                onClick = { onChange(settings.copy(mode = mode)) },
                label = { Text(mode.label) },
            )
        }
    }

    if (settings.mode == LPictureEnhancementMode.Off) return
    val options = settings.options
    EnhancementSlider("Сила эффекта", options.strength) { onChange(settings.withOptions(options.copy(strength = it))) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = options.protectTones, onCheckedChange = {
            onChange(settings.withOptions(options.copy(protectTones = it)))
        }, modifier = Modifier.semantics { contentDescription = "Защищать чёрное и белое" })
        Text("Защищать чёрное и белое")
    }
    if (settings.mode == LPictureEnhancementMode.Clahe) {
        EnhancementSlider("Локальный контраст", options.clip, 100..400, "%") {
            onChange(settings.withOptions(options.copy(clip = it)))
        }
        EnhancementSlider("Насыщенность приглушённых цветов", options.vibrance) {
            onChange(settings.withOptions(options.copy(vibrance = it)))
        }
    }
    if (settings.mode == LPictureEnhancementMode.SvdLut) {
        EnhancementSlider("Влияние окружения", options.spatial) {
            onChange(settings.withOptions(options.copy(spatial = it)))
        }
    }
}

@Composable
private fun EnhancementSlider(
    title: String,
    value: Int,
    range: IntRange = 0..100,
    suffix: String = "%",
    onCommit: (Int) -> Unit,
) {
    var thumb by remember(title) { mutableFloatStateOf(value.toFloat()) }
    LaunchedEffect(value) { thumb = value.toFloat() }
    val currentOnCommit by rememberUpdatedState(onCommit)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text("${thumb.roundToInt()}$suffix", style = MaterialTheme.typography.bodySmall)
    }
    Slider(
        value = thumb,
        onValueChange = { thumb = it },
        onValueChangeFinished = { currentOnCommit(thumb.roundToInt()) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        modifier = Modifier.semantics { contentDescription = title },
    )
}
