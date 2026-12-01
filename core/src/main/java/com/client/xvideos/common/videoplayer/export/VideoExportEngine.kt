package com.client.xvideos.common.videoplayer.export

import java.io.File

/**
 * Доступные движки для генерации улучшенной копии видеофайла через Media3 Transformer.
 */
enum class VideoExportEngine(
    val title: String,
    val subtitle: String,
    val modelSizeHint: String,
) {
    HeavyGlsl(
        title = "Тяжёлый GLSL (H.265)",
        subtitle = "5×5 Bilateral + GLSL CNN + DoG + CAS",
        modelSizeHint = "Встроен",
    ),
    NcnnVulkan(
        title = "ncnn Vulkan (нейросеть)",
        subtitle = "RealESRGAN-x2 с тайлингом на GPU",
        modelSizeHint = "~1.3 МБ",
    ),
    LiteRtInt8(
        title = "LiteRT INT8 (NPU/GPU)",
        subtitle = "Квантованная модель ESRGAN INT8",
        modelSizeHint = "~5 МБ",
    ),
}

internal sealed interface VideoExportState {
    data object Idle : VideoExportState
    data class DownloadingModel(val progressPercent: Int) : VideoExportState
    data class Processing(val progressPercent: Int) : VideoExportState
    data class Completed(val outputFile: File) : VideoExportState
    data class Error(val message: String) : VideoExportState
}
