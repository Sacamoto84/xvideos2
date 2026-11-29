package com.client.xvideos.r.ui.explorer.tab.saved.tab.molecule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.util.formatBytes
import com.client.xvideos.common.videoplayer.util.formatMinSec
import com.client.xvideos.r.common.export.LocalRedVideoInfo
import com.client.xvideos.r.common.export.readLocalRedVideoInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat

@Composable
internal fun DownloadVideoInfoDialog(file: File, onDismiss: () -> Unit) {
    val result by produceState<Result<LocalRedVideoInfo>?>(initialValue = null, key1 = file) {
        value = try {
            Result.success(withContext(Dispatchers.IO) { readLocalRedVideoInfo(file) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Информация о видео") },
        text = {
            val info = result?.getOrNull()
            when {
                result == null -> Text("Читаем данные файла…")
                info == null -> Text("Не удалось прочитать информацию о видео")
                else -> {
                    val fps = info.frameRate?.let { rate ->
                        val format = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 3 }
                        "${format.format(rate)} кадр/с"
                    } ?: UNKNOWN
                    val dimensions = if (info.width > 0 && info.height > 0) "${info.width} × ${info.height}" else UNKNOWN
                    val duration = if (info.durationUs > 0L) formatMinSec((info.durationUs / 1_000_000).toInt()) else UNKNOWN
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ширина × высота: $dimensions")
                        Text("Размер файла: ${formatBytes(info.bytes)}")
                        Text("Длительность: $duration")
                        Text("Видеокодек: ${codecName(info.mimeType)}")
                        Text("Средняя частота кадров: $fps")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

private const val UNKNOWN = "не определено"

private fun codecName(mimeType: String): String = when (mimeType) {
    "video/avc" -> "H.264 (AVC)"
    "video/hevc" -> "H.265 (HEVC)"
    "video/av01" -> "AV1"
    "video/x-vnd.on2.vp9" -> "VP9"
    "video/x-vnd.on2.vp8" -> "VP8"
    "video/mp4v-es" -> "MPEG-4 Visual"
    "" -> UNKNOWN
    else -> mimeType
}

@Preview
@Composable
private fun DownloadVideoInfoDialogPreview() {
    DownloadVideoInfoDialog(file = File(""), onDismiss = {})
}
