package com.client.xvideos.l.ui.screens.screenFullScreen.model

import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix

internal data class LPictureFilters(
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
) {
    fun toColorFilter(): ColorFilter? {
        if (this == LPictureFilters()) return null
        return ColorFilter.colorMatrix(colorMatrix())
    }

    fun colorMatrix(): ColorMatrix {
        val matrix = ColorMatrix().apply { setToSaturation(saturation) }
        // Контраст меняется относительно среднего серого, яркость сдвигает все тона.
        val offset = (1f - contrast) * 127.5f + brightness * 255f
        for (row in 0..2) {
            for (column in 0..2) {
                matrix[row, column] *= contrast
            }
            matrix[row, 4] = offset
        }
        return matrix
    }

    companion object {
        val Saver = listSaver<LPictureFilters, Float>(
            save = { listOf(it.brightness, it.contrast, it.saturation) },
            restore = { LPictureFilters(it[0], it[1], it[2]) },
        )
    }
}
