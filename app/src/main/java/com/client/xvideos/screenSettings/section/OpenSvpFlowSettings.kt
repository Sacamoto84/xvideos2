package com.client.xvideos.screenSettings.section

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.client.xvideos.r.common.export.OpenSvpFlowOptions
import com.client.xvideos.r.common.export.OpenSvpFlowPreset

@Composable
internal fun OpenSvpFlowSettings(
    options: OpenSvpFlowOptions,
    preview: Boolean,
    onChange: (OpenSvpFlowOptions) -> Unit,
) {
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
