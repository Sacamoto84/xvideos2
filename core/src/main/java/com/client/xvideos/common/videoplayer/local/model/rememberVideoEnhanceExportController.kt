package com.client.xvideos.common.videoplayer.local.model

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.client.xvideos.common.videoplayer.export.LocalVideoEnhancementExporter

@Composable
internal fun rememberVideoEnhanceExportController(fileUrl: String): VideoEnhanceExportController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sourceFile = remember(fileUrl) { LocalVideoEnhancementExporter.resolveLocalFile(fileUrl) }
    return remember(context, sourceFile, scope) {
        VideoEnhanceExportController(context, sourceFile, scope)
    }
}
