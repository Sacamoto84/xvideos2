package com.client.xvideos.common.videoplayer.filters

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Exposure
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val EnhancementActiveOrange = Color(0xFFFF9800)
internal val FilterRowHeight = 28.dp
private val CasChoiceHeight = 24.dp

private fun VideoEnhancementMode.parameterHeight(showCas: Boolean) =
    FilterRowHeight * (
        (if (usesSharpness) 1 else 0) +
            (if (VideoEnhancementParameter.forMode(this) != null) 1 else 0)
        ) + if (showCas && this == VideoEnhancementMode.Standard) CasChoiceHeight else 0.dp

private fun VideoFilterParameter.icon(): ImageVector = when (this) {
    VideoFilterParameter.Brightness -> Icons.Filled.Brightness6
    VideoFilterParameter.Contrast -> Icons.Filled.Contrast
    VideoFilterParameter.Saturation -> Icons.Filled.Palette
    VideoFilterParameter.Gamma -> Icons.Filled.Exposure
    VideoFilterParameter.Hue -> Icons.Filled.Colorize
    VideoFilterParameter.Sharpness -> Icons.Filled.ChangeHistory
}

private fun VideoEnhancementParameter.icon(): ImageVector = when (this) {
    VideoEnhancementParameter.Deblock -> Icons.Filled.BlurOn
    VideoEnhancementParameter.CnnGain -> Icons.Filled.AutoFixHigh
    VideoEnhancementParameter.TemporalDenoise -> Icons.Filled.Grain
    VideoEnhancementParameter.Clarity -> Icons.Filled.Flare
}

@Composable
internal fun VideoFiltersParametersList(
    state: VideoFilterState,
    showCas: Boolean,
    onToggleEnhancement: () -> Unit,
    onCycleEnhancement: () -> Unit,
    onToggleCas: () -> Unit,
    onToggleParameter: (VideoFilterParameter) -> Unit,
    onAdjustParameter: (VideoFilterParameter, Int) -> Unit,
    onToggleEnhancementParameter: (VideoEnhancementParameter) -> Unit,
    onAdjustEnhancementParameter: (VideoEnhancementParameter, Int) -> Unit,
    interpolationContent: @Composable () -> Unit = {},
) {
    Column {
        FilterSectionHeader("Цвет", showDivider = false)
        VideoFilterParameter.entries.forEach { parameter ->
            if (parameter == VideoFilterParameter.Sharpness) {
                interpolationContent()
                FilterSectionHeader("Улучшение")
                val hasMode = state.enhancementMode != VideoEnhancementMode.Standard
                val isActive = hasMode && !state.enhancementBypassed
                Row(
                    modifier = Modifier.fillMaxWidth().height(26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactFilterIconButton(
                        icon = Icons.Filled.AutoAwesome,
                        contentDescription = "Включить или отключить улучшение видео",
                        tint = if (isActive) EnhancementActiveOrange else Color.White,
                        enabled = hasMode,
                        onClick = onToggleEnhancement,
                    )
                    TextButton(
                        onClick = onCycleEnhancement,
                        modifier = Modifier.weight(1f).height(24.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    ) {
                        Text(
                            "Улучшение · ${state.enhancementMode.title}",
                            color = when {
                                isActive -> EnhancementActiveOrange
                                hasMode -> Color.White.copy(alpha = 0.65f)
                                else -> Color.White
                            },
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                        )
                    }
                }
                VideoEnhancementParameter.forMode(state.enhancementMode)?.let { enhParam ->
                    FilterRow(
                        title = enhParam.title,
                        icon = enhParam.icon(),
                        range = enhParam.range,
                        saved = enhParam.read(state.enhancementSettings),
                        bypassed = enhParam in state.bypassedEnhancements,
                        onToggle = { onToggleEnhancementParameter(enhParam) },
                        onAdjust = { delta -> onAdjustEnhancementParameter(enhParam, delta) },
                    )
                }
            }
            if (showCas && parameter == VideoFilterParameter.Sharpness &&
                state.enhancementMode == VideoEnhancementMode.Standard
            ) {
                TextButton(
                    onClick = onToggleCas,
                    modifier = Modifier.fillMaxWidth().height(CasChoiceHeight),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                ) {
                    Text(
                        if (state.preferCas) "Метод резкости · CAS" else "Метод резкости · обычный",
                        color = Color.White,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                    )
                }
            }
            if (parameter != VideoFilterParameter.Sharpness || state.enhancementMode.usesSharpness) {
                FilterRow(
                    title = parameter.title,
                    icon = parameter.icon(),
                    range = parameter.range,
                    saved = parameter.read(state.saved),
                    bypassed = parameter in state.bypassed,
                    onToggle = { onToggleParameter(parameter) },
                    onAdjust = { delta -> onAdjustParameter(parameter, delta) },
                )
            }
        }
        val maxParameterHeight = VideoEnhancementMode.entries.maxOf { it.parameterHeight(showCas) }
        Spacer(Modifier.height(maxParameterHeight - state.enhancementMode.parameterHeight(showCas)))
    }
}
