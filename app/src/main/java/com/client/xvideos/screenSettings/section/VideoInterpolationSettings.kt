package com.client.xvideos.screenSettings.section

import com.client.xvideos.common.videoplayer.util.effectiveInterpolationFps
import com.client.xvideos.common.videoplayer.util.supportedInterpolationFps

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.r.common.export.InterpolationBenchmarkMode
import com.client.xvideos.r.common.export.OpenSvpFlowOptions
import com.client.xvideos.r.ui.video.InterpolationBenchmarkDialog
import com.client.xvideos.screenSettings.components.SettingsDivider
import com.client.xvideos.screenSettings.components.SettingsGroup
import com.client.xvideos.screenSettings.components.SettingsListItem
import com.client.xvideos.screenSettings.components.SettingsSectionTitle
import com.client.xvideos.common.videoplayer.util.isPlaybackInterpolationSupported

@Composable
@OptIn(UnstableApi::class)
internal fun VideoInterpolationSettings() {
    val savedFps by Settings.video_frame_interpolation_max_fps.field.collectAsStateWithLifecycle()
    val fpsOptions = supportedInterpolationFps()
    val targetFps = fpsOptions.effectiveInterpolationFps(savedFps)
    val settings by Settings.open_svpflow_options.field.collectAsStateWithLifecycle()
    val options = remember(settings) { OpenSvpFlowOptions.decode(settings) }
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    val smoothSupported = targetFps != null && remember(context, preview) { preview || isPlaybackInterpolationSupported(context) }
    val openSupported = remember(context, preview) { preview || OpenSvpFlowOptions.isSupported(context) }
    var benchmark by remember { mutableStateOf<InterpolationBenchmarkMode?>(null) }

    SettingsSectionTitle("Плавность воспроизведения в R")
    SettingsGroup {
        if (targetFps != null) {
            InterpolationChoice("Целевая частота SmoothMotion", "$targetFps fps", fpsOptions, { "$it fps" }) {
                Settings.video_frame_interpolation_max_fps.setValue(it)
            }
        }
    }

    SettingsSectionTitle("Настройки OpenSVPFlow для бенчмарка")
    SettingsGroup {
        OpenSvpFlowSettings(options = options, preview = preview) { Settings.open_svpflow_options.setValue(it.encode()) }
    }

    SettingsSectionTitle("Бенчмарк")
    SettingsGroup {
        SettingsListItem(
            text = "SmoothMotion",
            subtitle = if (smoothSupported) "Воспроизведение · время обработки и пропуски кадров" else "Требуется OpenGL ES 3.2",
            onClick = if (smoothSupported) ({ benchmark = InterpolationBenchmarkMode.SMOOTH_MOTION }) else null,
        )
        SettingsDivider()
        SettingsListItem(
            text = "OpenSVPFlow",
            subtitle = if (openSupported) "Экспорт · время синтеза кадров" else "Требуются ARM64 и OpenGL ES 3.0",
            onClick = if (openSupported) ({ benchmark = InterpolationBenchmarkMode.OPEN_SVPFLOW_EXPORT }) else null,
        )
    }
    benchmark?.let { mode -> InterpolationBenchmarkDialog(mode, options, targetFps ?: 60) { benchmark = null } }
}
