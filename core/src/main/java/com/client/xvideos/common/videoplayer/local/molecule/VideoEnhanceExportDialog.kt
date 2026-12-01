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
import com.client.xvideos.common.videoplayer.export.VideoExportEngine
import com.client.xvideos.common.videoplayer.export.VideoExportState

/**
 * Диалог выбора движка и отслеживания прогресса генерации улучшенной копии видео.
 */
@Composable
internal fun VideoEnhanceExportDialog(
    visible: Boolean,
    selectedEngine: VideoExportEngine,
    exportState: VideoExportState,
    onSelectEngine: (VideoExportEngine) -> Unit,
    onStartExport: () -> Unit,
    onCancelExport: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val isBusy = exportState is VideoExportState.DownloadingModel || exportState is VideoExportState.Processing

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
                    is VideoExportState.DownloadingModel -> {
                        Text(
                            text = "Загрузка модели: ${exportState.progressPercent}%",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { exportState.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    is VideoExportState.Processing -> {
                        Text(
                            text = "Обработка видео: ${exportState.progressPercent}%",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { exportState.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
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

@Preview
@Composable
private fun VideoEnhanceExportDialogPreview() {
    VideoEnhanceExportDialog(
        visible = true,
        selectedEngine = VideoExportEngine.HeavyGlsl,
        exportState = VideoExportState.Processing(42),
        onSelectEngine = {},
        onStartExport = {},
        onCancelExport = {},
        onDismiss = {},
    )
}
