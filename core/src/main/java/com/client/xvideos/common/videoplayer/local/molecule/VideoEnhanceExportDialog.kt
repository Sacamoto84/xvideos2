package com.client.xvideos.common.videoplayer.local.molecule

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import android.os.SystemClock
import com.client.xvideos.common.videoplayer.export.VideoExportEngine
import com.client.xvideos.common.videoplayer.export.VideoExportState
import kotlinx.coroutines.delay

/**
 * Диалог выбора движка и отслеживания прогресса генерации улучшенной копии видео.
 */
@Composable
fun VideoEnhanceExportDialog(
    visible: Boolean,
    selectedEngine: VideoExportEngine,
    exportState: VideoExportState,
    onSelectEngine: (VideoExportEngine) -> Unit,
    onStartExport: () -> Unit,
    onCancelExport: () -> Unit,
    onDismiss: () -> Unit,
    processingStartedAtElapsedRealtime: Long? = null,
) {
    if (!visible) return
    val isBusy = exportState is VideoExportState.Processing
    val isProcessing = exportState is VideoExportState.Processing
    var nowElapsedRealtime by remember(processingStartedAtElapsedRealtime) {
        mutableLongStateOf(SystemClock.elapsedRealtime())
    }
    LaunchedEffect(visible, isProcessing, processingStartedAtElapsedRealtime) {
        if (visible && isProcessing && processingStartedAtElapsedRealtime != null) {
            while (true) {
                nowElapsedRealtime = SystemClock.elapsedRealtime()
                delay(1_000L)
            }
        }
    }

    Dialog(onDismissRequest = { if (!isBusy) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF1A1A20),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Сохранить улучшенную копию",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(10.dp))

                VideoExportEngine.entries.forEach { engine ->
                    val selected = engine == selectedEngine
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !isBusy) { onSelectEngine(engine) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = if (isBusy) null else {
                                { onSelectEngine(engine) }
                            },
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = engine.title,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "${engine.subtitle} · ${engine.modelSizeHint}",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                when (exportState) {
                    VideoExportState.Idle -> Unit
                    is VideoExportState.Processing -> {
                        Text(
                            text = "Обработка видео: ${formatPercent(exportState.progressPercent)}%",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { exportState.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        processingStartedAtElapsedRealtime?.let { startedAt ->
                            val elapsedMillis = (nowElapsedRealtime - startedAt).coerceAtLeast(0L)
                            val progress = exportState.progressPercent.coerceIn(0f, 100f)
                            val totalMillis = if (progress > 0) {
                                (elapsedMillis.toFloat() * 100f / progress).toLong().coerceAtLeast(elapsedMillis)
                            } else {
                                null
                            }
                            val remainingMillis = totalMillis?.minus(elapsedMillis)?.coerceAtLeast(0L)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = buildString {
                                    append("Прошло ${formatDuration(elapsedMillis)}")
                                    append(" · осталось ")
                                    append(remainingMillis?.let { "~${formatDuration(it)}" } ?: "считаем…")
                                },
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 12.sp,
                            )
                            totalMillis?.let {
                                Text(
                                    text = "Всего примерно ${formatDuration(it)}",
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    is VideoExportState.Completed -> {
                        Text(
                            text = "Сохранено: ${exportState.outputFile.name}",
                            color = Color(0xFF81C784),
                            fontSize = 12.sp,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    is VideoExportState.Error -> {
                        Text(
                            text = exportState.message,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (isBusy) {
                        OutlinedButton(onClick = onCancelExport) {
                            Text("Отмена")
                        }
                    } else {
                        OutlinedButton(onClick = onDismiss) {
                            Text("Закрыть")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = onStartExport) {
                            Text(if (exportState is VideoExportState.Completed) "Повторить" else "Создать")
                        }
                    }
                }
            }
        }
    }
}

private fun formatDuration(durationMillis: Long): String {
    val totalSeconds = (durationMillis / 1_000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

private fun formatPercent(progressPercent: Float): String =
    if (progressPercent % 1f == 0f) progressPercent.toInt().toString()
    else "%.1f".format(progressPercent)

@Preview
@Composable
private fun VideoEnhanceExportDialogPreview() {
    VideoEnhanceExportDialog(
        visible = true,
        selectedEngine = VideoExportEngine.HeavyGlsl,
        exportState = VideoExportState.Processing(42f),
        onSelectEngine = {},
        onStartExport = {},
        onCancelExport = {},
        onDismiss = {},
    )
}
