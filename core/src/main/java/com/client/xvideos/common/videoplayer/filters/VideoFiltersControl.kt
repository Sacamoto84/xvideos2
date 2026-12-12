package com.client.xvideos.common.videoplayer.filters

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.media3.common.util.UnstableApi
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.common.videoplayer.util.effectiveInterpolationFps
import com.client.xvideos.common.videoplayer.util.supportedInterpolationFps
import com.client.xvideos.common.videoplayer.util.isPlaybackInterpolationSupported
import kotlin.math.roundToInt

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoFiltersControl(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showCas: Boolean = false,
    onSaveResult: (() -> Unit)? = null,
    showInterpolation: Boolean = false,
    extraControls: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Box(modifier) {
        IconButton(
            onClick = { onExpandedChange(!expanded) },
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = Color.Transparent,
                contentColor = Color.White,
            ),
        ) {
            Icon(Icons.Filled.Tune, contentDescription = "Фильтры изображения")
        }

        var showPresets by remember(expanded) { mutableStateOf(false) }
        var offsetX by remember { mutableFloatStateOf(0f) }
        var offsetY by remember { mutableFloatStateOf(0f) }

        if (expanded) {
            Popup(
                offset = IntOffset(offsetX.roundToInt(), offsetY.roundToInt()),
                onDismissRequest = { onExpandedChange(false) },
                properties = PopupProperties(focusable = false),
            ) {
                val context = LocalContext.current
                val preferences = remember(context) { VideoFilterPreferences.get(context) }
                val state by preferences.flow.collectAsState()
                val fpsOptions = supportedInterpolationFps()
                val interpolationAvailable = showInterpolation && fpsOptions.isNotEmpty() &&
                    remember(context) { isPlaybackInterpolationSupported(context) }
                val interpolationContent: @Composable () -> Unit = {
                    if (extraControls != null) {
                        Column(content = extraControls)
                    } else if (interpolationAvailable) {
                        val enabled by Settings.video_frame_interpolation.field.collectAsState()
                        val savedFps by Settings.video_frame_interpolation_max_fps.field.collectAsState()
                        val fps = fpsOptions.effectiveInterpolationFps(savedFps)
                        VideoFiltersInterpolationRow(
                            value = if (enabled) "$fps fps" else "Выкл.",
                            onClick = {
                                val next = if (enabled && fps != null) {
                                    fpsOptions.firstOrNull { it > fps }
                                } else {
                                    fpsOptions.firstOrNull()
                                }
                                if (next != null) Settings.video_frame_interpolation_max_fps.setValue(next)
                                Settings.video_frame_interpolation.setValue(next != null)
                            },
                        )
                    }
                }

                Surface(
                    modifier = Modifier.width(204.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xE6141418),
                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.18f)),
                    tonalElevation = 0.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .heightIn(max = (LocalConfiguration.current.screenHeightDp - 24).coerceAtLeast(1).dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        VideoFiltersPopupHeader(
                            showPresets = showPresets,
                            onShowPresetsChange = { showPresets = it },
                            onClose = { onExpandedChange(false) },
                            onDrag = { dx, dy ->
                                offsetX += dx
                                offsetY += dy
                            },
                        )

                        if (showPresets) {
                            VideoFiltersPresetsList(
                                state = state,
                                onSelectValues = { values ->
                                    preferences.update { it.copy(saved = values, bypassed = emptySet()) }
                                },
                            )
                        } else {
                            VideoFiltersParametersList(
                                state = state,
                                showCas = showCas,
                                onToggleEnhancement = {
                                    preferences.update { it.toggleEnhancement() }
                                },
                                onCycleEnhancement = {
                                    preferences.update { it.cycleEnhancement() }
                                },
                                onToggleCas = {
                                    preferences.update { it.copy(preferCas = !it.preferCas) }
                                },
                                onToggleParameter = { parameter ->
                                    preferences.update { it.toggle(parameter) }
                                },
                                onAdjustParameter = { parameter, delta ->
                                    preferences.update { it.adjust(parameter, delta) }
                                },
                                onToggleEnhancementParameter = { parameter ->
                                    preferences.update { it.toggleEnhancementParameter(parameter) }
                                },
                                onAdjustEnhancementParameter = { parameter, delta ->
                                    preferences.update { it.adjustEnhancementParameter(parameter, delta) }
                                },
                                interpolationContent = interpolationContent,
                            )
                        }
                        onSaveResult?.let { save ->
                            TextButton(onClick = save, modifier = Modifier.fillMaxWidth()) {
                                Text("Сохранить результат")
                            }
                        }
                    }
                }
            }
        }
    }
}

internal val ActiveFilterColor = Color(0xFF8ACBFF)
