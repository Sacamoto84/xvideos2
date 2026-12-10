package com.client.xvideos.common.imageenhancement.ui.molecule

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.imageenhancement.Waifu2xNoiseLevel

@Composable
fun Waifu2xSettingsDialog(
    noiseLevel: Waifu2xNoiseLevel,
    onSave: (Waifu2xNoiseLevel) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by rememberSaveable(noiseLevel) { mutableStateOf(noiseLevel) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Шумоподавление waifu2x") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                for (level in Waifu2xNoiseLevel.entries) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                            selected = selected == level,
                            onClick = { selected = level },
                            role = Role.RadioButton,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == level, onClick = null)
                        Text(level.label, Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(selected) }) { Text("Сохранить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}

@Preview
@Composable
private fun Waifu2xSettingsDialogPreview() {
    Waifu2xSettingsDialog(noiseLevel = Waifu2xNoiseLevel.Level1, onSave = {}, onDismiss = {})
}
