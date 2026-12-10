package com.client.xvideos.common.imageenhancement

import android.graphics.Bitmap

internal data class Waifu2xPreview(
    val bitmap: Bitmap? = null,
    val processing: Boolean = false,
    val message: String? = null,
    val onDisplayFailure: () -> Unit = {},
)
