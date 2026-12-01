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
        title = "Текущие фильтры и эффекты",
        subtitle = "Сохраняет применённые настройки плеера",
        modelSizeHint = "Без модели",
        fileSuffix = "_realtime_filters",
    ),
}

sealed interface VideoExportState {
    data object Idle : VideoExportState
    data class Processing(val progressPercent: Float) : VideoExportState
    data class Completed(val outputFile: File) : VideoExportState
    data class Error(val message: String) : VideoExportState
}
