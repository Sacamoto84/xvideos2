package com.client.xvideos.common.videoplayer.local.model

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.client.xvideos.common.videoplayer.export.LocalVideoEnhancementExporter
import com.client.xvideos.common.videoplayer.export.VideoExportEngine
import com.client.xvideos.common.videoplayer.export.VideoExportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

@Stable
class VideoEnhanceExportController internal constructor(
    private val context: Context,
    private val sourceFile: File?,
    private val scope: CoroutineScope,
) {
    var isDialogVisible by mutableStateOf(false)
        private set
    var selectedEngine by mutableStateOf(VideoExportEngine.HeavyGlsl)
        private set
    var exportState by mutableStateOf<VideoExportState>(VideoExportState.Idle)
        private set
    var processingStartedAtElapsedRealtime by mutableStateOf<Long?>(null)
        private set

    private var exportJob: Job? = null

    val canEnhance: Boolean get() = sourceFile != null

    fun openDialog() {
        if (canEnhance) isDialogVisible = true
    }

    fun enhanceAction(onBeforeOpen: () -> Unit): (() -> Unit)? = if (canEnhance) {
        {
            onBeforeOpen()
            isDialogVisible = true
        }
    } else {
        null
    }

    fun selectEngine(engine: VideoExportEngine) {
        selectedEngine = engine
    }

    fun startExport(
        onBeforeStart: () -> Unit,
        destination: File? = null,
        onCompleted: (File) -> Unit = {},
    ) {
        val file = sourceFile ?: return
        onBeforeStart()
        exportJob?.cancel()
        processingStartedAtElapsedRealtime = null
        exportJob = scope.launch {
            try {
                val output = LocalVideoEnhancementExporter.export(
                    context = context,
                    source = file,
                    engine = selectedEngine,
                    destination = destination,
                    onState = { state ->
                        if (state is VideoExportState.Processing && processingStartedAtElapsedRealtime == null) {
                            processingStartedAtElapsedRealtime = SystemClock.elapsedRealtime()
                        }
                        exportState = state
                    },
                )
                onCompleted(output)
            } catch (_: CancellationException) {
                exportState = VideoExportState.Idle
            } catch (error: Throwable) {
                exportState = VideoExportState.Error(error.message ?: "Ошибка при обработке видео")
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        exportState = VideoExportState.Idle
        processingStartedAtElapsedRealtime = null
    }

    fun dismissDialog() {
        isDialogVisible = false
        if (exportState is VideoExportState.Completed || exportState is VideoExportState.Error) {
            exportState = VideoExportState.Idle
            processingStartedAtElapsedRealtime = null
        }
    }
}
