package com.client.xvideos.r.ui.fullscreen.molecule

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.delay

@Composable
internal fun RedExportProgressDialog(
    progressPercent: Int,
    startedAtElapsedRealtime: Long,
    onCancel: () -> Unit,
    isCancelling: Boolean = false,
) {
    var nowElapsedRealtime by remember(startedAtElapsedRealtime) {
        mutableLongStateOf(SystemClock.elapsedRealtime())
    }
    LaunchedEffect(startedAtElapsedRealtime) {
        while (true) {
            nowElapsedRealtime = SystemClock.elapsedRealtime()
            delay(1_000L)
        }
    }

    val elapsed = (nowElapsedRealtime - startedAtElapsedRealtime).coerceAtLeast(0L)
    val total = elapsed.takeIf { progressPercent > 0 }
        ?.let { (it * 100L / progressPercent).coerceAtLeast(elapsed) }
    val remaining = total?.minus(elapsed)?.coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = {},
        title = { Text(if (isCancelling) "Отмена сохранения…" else "Сохранение результата фильтров") },
        text = {
            Column {
                Text("$progressPercent%")
                LinearProgressIndicator(
                    progress = { progressPercent / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Прошло ${formatExportTime(elapsed)} · осталось ${remaining?.let { "~${formatExportTime(it)}" } ?: "считаем…"}",
                )
                total?.let { Text("Всего примерно ${formatExportTime(it)}") }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = onCancel, enabled = !isCancelling) { Text("Отмена") }
        },
    )
}

private fun formatExportTime(milliseconds: Long): String {
    val seconds = (milliseconds / 1_000L).coerceAtLeast(0L)
    val hours = seconds / 3_600L
    val minutes = (seconds % 3_600L) / 60L
    val remainder = seconds % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, remainder)
    else "%02d:%02d".format(minutes, remainder)
}

@Preview
@Composable
private fun RedExportProgressDialogPreview() {
    RedExportProgressDialog(
        progressPercent = 42,
        startedAtElapsedRealtime = SystemClock.elapsedRealtime() - 10_000L,
        onCancel = {},
    )
}
