package com.client.xvideos.common.imageenhancement

import android.graphics.Bitmap

internal data class PictureEnhancementPreview(
    val bitmap: Bitmap? = null,
    val appliedSettings: PictureEnhancementSettings? = null,
    val processing: Boolean = false,
    val message: String? = null,
    val onDisplayFailure: () -> Unit = {},
)
