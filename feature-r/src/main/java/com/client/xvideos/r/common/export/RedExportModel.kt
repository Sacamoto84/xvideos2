package com.client.xvideos.r.common.export

// Keep the JVM name for fullscreen entries serialized by previous app versions.
internal typealias RedExportModel = RifeExportModel

internal enum class RifeExportModel(
    val label: String,
    val fileSuffix: String,
    val canGenerate: Boolean = true,
    val isEnhancement: Boolean = false,
) {
    // Files generated in older versions are still listed, playable and removable.
    V425_LITE_512("RIFE 4.25 Lite · до 512 px", "_120fps_RIFE-4.25-Lite-512", canGenerate = false),
    V425("RIFE 4.25", "_120fps", canGenerate = false),
    V425_LITE("RIFE 4.25 Lite", "_120fps_RIFE-4.25-Lite", canGenerate = false),
    V426("RIFE 4.26", "_120fps_RIFE-4.26", canGenerate = false),
    SMOOTH_MOTION("SmoothMotion", "_120fps_SmoothMotion", canGenerate = false),
    ANVIL("ANVIL‑S", "_120fps_ANVIL-S", canGenerate = false),
    OPEN_SVPFLOW("OpenSVPFlow", "_120fps_OpenSVPFlow", canGenerate = false),
    REALTIME("Фильтры и эффекты", "_realtime_filters", isEnhancement = true),
    VIDEO_ENHANCEMENT_GLSL("Улучшено · GLSL", "_enhanced_GLSL", canGenerate = false, isEnhancement = true),
    VIDEO_ENHANCEMENT_NCNN("Улучшено · ncnn", "_enhanced_ncnn", canGenerate = false, isEnhancement = true),
    VIDEO_ENHANCEMENT_LITERT("Улучшено · LiteRT", "_enhanced_LiteRT", canGenerate = false, isEnhancement = true),
}
