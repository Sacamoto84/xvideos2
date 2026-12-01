package com.client.xvideos.common.videoplayer.export

import java.io.File

/**
 * Доступные движки для генерации улучшенной копии видеофайла через Media3 Transformer.
 */
enum class VideoExportEngine(
    val title: String,
    val subtitle: String,
    val modelSizeHint: String,
    val fileSuffix: String,
) {
    HeavyGlsl(
        title = "Тяжёлый GLSL (H.265)",
        subtitle = "5×5 Bilateral + GLSL CNN + DoG + CAS",
        modelSizeHint = "Встроен",
        fileSuffix = "_enhanced_GLSL",
    ),
}

sealed interface VideoExportState {
    data object Idle : VideoExportState
    data class Processing(val progressPercent: Float) : VideoExportState
    data class Completed(val outputFile: File) : VideoExportState
    data class Error(val message: String) : VideoExportState
}
