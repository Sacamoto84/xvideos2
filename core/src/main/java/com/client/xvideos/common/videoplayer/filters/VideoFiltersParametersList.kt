package com.client.xvideos.common.videoplayer.filters

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val EnhancementActiveOrange = Color(0xFFFF9800)

@Composable
internal fun VideoFiltersParametersList(
    state: VideoFilterState,
    showCas: Boolean,
    onToggleEnhancement: () -> Unit,
    onCycleEnhancement: () -> Unit,
    onToggleCas: () -> Unit,
    onToggleParameter: (VideoFilterParameter) -> Unit,
    onAdjustParameter: (VideoFilterParameter, Int) -> Unit,
) {
    Column {
        VideoFilterParameter.entries.forEach { parameter ->
            if (parameter == VideoFilterParameter.Sharpness) {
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
            }
            if (showCas && parameter == VideoFilterParameter.Sharpness &&
                state.enhancementMode == VideoEnhancementMode.Standard
            ) {
                TextButton(
                    onClick = onToggleCas,
                    modifier = Modifier.fillMaxWidth().height(24.dp),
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
            FilterRow(
                parameter = parameter,
                saved = parameter.read(state.saved),
                bypassed = parameter in state.bypassed,
                onToggle = { onToggleParameter(parameter) },
                onAdjust = { delta -> onAdjustParameter(parameter, delta) },
            )
        }
    }
}
