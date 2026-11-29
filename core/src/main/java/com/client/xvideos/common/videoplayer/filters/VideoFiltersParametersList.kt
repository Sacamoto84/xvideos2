package com.client.xvideos.common.videoplayer.filters

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun VideoFiltersParametersList(
    state: VideoFilterState,
    showCas: Boolean,
    onCycleEnhancement: () -> Unit,
    onToggleCas: () -> Unit,
    onToggleParameter: (VideoFilterParameter) -> Unit,
    onAdjustParameter: (VideoFilterParameter, Int) -> Unit,
) {
    Column {
        VideoFilterParameter.entries.forEach { parameter ->
            if (parameter == VideoFilterParameter.Sharpness) {
                TextButton(
                    onClick = onCycleEnhancement,
                    modifier = Modifier.fillMaxWidth().height(24.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                ) {
                    Text(
                        "Улучшение · ${state.enhancementMode.title}",
                        color = if (state.enhancementMode == VideoEnhancementMode.Standard) {
                            Color.White
                        } else {
                            ActiveFilterColor
                        },
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                    )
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
