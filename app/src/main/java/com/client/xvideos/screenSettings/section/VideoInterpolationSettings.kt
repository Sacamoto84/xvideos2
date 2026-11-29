package com.client.xvideos.screenSettings.section

import androidx.compose.foundation.layout.Box
import androidx.annotation.OptIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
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
import com.client.xvideos.r.common.export.OpenSvpFlowPreset
import com.client.xvideos.r.ui.video.InterpolationBenchmarkDialog
import com.client.xvideos.screenSettings.components.SettingsDivider
import com.client.xvideos.screenSettings.components.SettingsGroup
import com.client.xvideos.screenSettings.components.SettingsListItem
import com.client.xvideos.screenSettings.components.SettingsSectionTitle
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotion

@Composable
@OptIn(UnstableApi::class)
internal fun VideoInterpolationSettings() {
    val targetFps by Settings.video_frame_interpolation_max_fps.field.collectAsStateWithLifecycle()
    val settings by Settings.open_svpflow_options.field.collectAsStateWithLifecycle()
    val options = remember(settings) { OpenSvpFlowOptions.decode(settings) }
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    val smoothSupported = remember(context, preview) { preview || SmoothMotion.isSupported(context) }
    val openSupported = remember(context, preview) { preview || OpenSvpFlowOptions.isSupported(context) }
    var benchmark by remember { mutableStateOf<InterpolationBenchmarkMode?>(null) }

    SettingsSectionTitle("Плавность воспроизведения в R")
    SettingsGroup {
        InterpolationChoice("Целевая частота SmoothMotion", "$targetFps fps", listOf(60, 90, 120), { "$it fps" }) {
            Settings.video_frame_interpolation_max_fps.setValue(it)
        }
    }

    SettingsSectionTitle("Экспорт 120 fps · OpenSVPFlow")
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
    benchmark?.let { mode -> InterpolationBenchmarkDialog(mode, options, targetFps) { benchmark = null } }
}

@Composable
private fun OpenSvpFlowSettings(options: OpenSvpFlowOptions, preview: Boolean, onChange: (OpenSvpFlowOptions) -> Unit) {
    val gpuAvailable = remember(preview) { preview || OpenSvpFlowOptions.gpuAvailable() }
    val preset = OpenSvpFlowPreset.fromOptions(options)
    InterpolationChoice("Вычислитель", if (options.gpu) "GPU · OpenCL" else "CPU", listOf(false, true), {
        when {
            !it -> "CPU"
            gpuAvailable -> "GPU · OpenCL"
            else -> "GPU · OpenCL недоступен"
        }
    }, enabled = { !it || gpuAvailable }) { onChange(options.copy(gpu = it)) }
    InterpolationChoice("Пресет OpenSVPFlow", preset?.label ?: "Пользовательский", OpenSvpFlowPreset.entries, { it.label }) {
        onChange(it.forBackend(options.gpu))
    }
    InterpolationChoice("Уровень ускорения", "fast ${options.fast}", (0..3).toList(), { "fast $it" }) {
        onChange(options.copy(fast = it))
    }
    InterpolationChoice("Масштаб синтеза кадров", "${options.processingPercent}%", listOf(50, 75, 100), { "$it%" }) {
        onChange(options.copy(processingPercent = it))
    }
    InterpolationChoice(
        "Разрешение поиска движения", if (options.halfAnalysis) "Половинное" else "Полное",
        listOf(true, false), { if (it) "Половинное" else "Полное" },
    ) { onChange(options.copy(halfAnalysis = it)) }
    InterpolationChoice("Размер блока", "${options.blockSize}×${options.blockSize}", listOf(8, 16, 32), { "$it×$it" }) {
        onChange(options.copy(blockSize = it))
    }
    val overlapLabels = listOf("Нет", "⅛ блока", "¼ блока", "½ блока")
    InterpolationChoice("Перекрытие блоков", overlapLabels[options.overlap.coerceIn(0, 3)], (0..3).toList(), { overlapLabels[it] }) {
        onChange(options.copy(overlap = it))
    }
    InterpolationChoice(
        "Точность движения", if (options.pel == 2) "До половины пикселя" else "Целый пиксель",
        listOf(1, 2), { if (it == 2) "До половины пикселя" else "Целый пиксель" },
    ) { onChange(options.copy(pel = it)) }
    if (options.gpu) {
        InterpolationChoice(
            "Поиск движения на GPU", if (options.exact) "Точный" else "Ускоренный",
            listOf(true, false), { if (it) "Точный" else "Ускоренный" },
        ) { onChange(options.copy(exact = it)) }
    }
    InterpolationChoice(
        "На смене сцены", if (options.sceneBlend) "Смешивание" else "Без смешивания",
        listOf(true, false), { if (it) "Смешивание" else "Без смешивания" },
    ) { onChange(options.copy(sceneBlend = it)) }
}

@Composable
private fun <T> InterpolationChoice(
    title: String,
    current: String,
    entries: List<T>,
    label: (T) -> String,
    enabled: (T) -> Boolean = { true },
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        SettingsListItem(text = title, subtitle = current, onClick = { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (entry in entries) {
                DropdownMenuItem(text = { Text(label(entry)) }, enabled = enabled(entry), onClick = {
                    expanded = false
                    onSelect(entry)
                })
            }
        }
    }
}
