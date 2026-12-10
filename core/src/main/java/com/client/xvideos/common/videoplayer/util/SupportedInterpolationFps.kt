package com.client.xvideos.common.videoplayer.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import kotlin.math.roundToInt

private val interpolationPresets = listOf(60, 90, 120)

@Composable
fun supportedInterpolationFps(): List<Int> {
    val display = LocalView.current.display
    val maxRefreshRate = display?.supportedModes?.maxOfOrNull { it.refreshRate }
        ?: display?.refreshRate
        ?: 60f
    // Android can report nominal 60 Hz as 59.94 Hz.
    return interpolationPresets.filter { it <= maxRefreshRate.roundToInt() }
}

fun List<Int>.effectiveInterpolationFps(savedFps: Int): Int? =
    lastOrNull { it <= savedFps } ?: firstOrNull()
