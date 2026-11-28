package com.client.xvideos.r.common.export

internal enum class RifeExportModel(
    val assetDirectory: String,
    val label: String,
    val padding: Int,
    val fileSuffix: String,
    val maxOutputSide: Int? = null,
) {
    V425_LITE_512("rife-v4.25-lite", "RIFE 4.25 Lite · до 512 px", 128, "_120fps_RIFE-4.25-Lite-512", 512),
    V425("rife-v4.25", "RIFE 4.25", 64, "_120fps"),
    V425_LITE("rife-v4.25-lite", "RIFE 4.25 Lite", 128, "_120fps_RIFE-4.25-Lite"),
    V426("rife-v4.26", "RIFE 4.26", 64, "_120fps_RIFE-4.26"),
    SMOOTH_MOTION("smoothmotion", "SmoothMotion", 0, "_120fps_SmoothMotion"),
    ANVIL("anvil", "ANVIL‑S", 0, "_120fps_ANVIL-S"),
}
