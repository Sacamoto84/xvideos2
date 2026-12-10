package com.client.xvideos.common.imageenhancement.ui.molecule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.imageenhancement.PictureEnhancementMode
import com.client.xvideos.common.imageenhancement.PictureEnhancementSettings
import com.client.xvideos.common.imageenhancement.ui.atom.EnhancementSlider

@Composable
internal fun PictureEnhancementControls(
    settings: PictureEnhancementSettings,
    onChange: (PictureEnhancementSettings) -> Unit,
) {
    var modeMenuExpanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Алгоритм", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Box {
            TextButton(
                onClick = { modeMenuExpanded = true },
                modifier = Modifier.height(32.dp),
                contentPadding = PaddingValues(horizontal = 4.dp),
            ) {
                Text(
                    if (settings.mode == PictureEnhancementMode.Off) "Выбрать" else settings.mode.label,
                    style = MaterialTheme.typography.labelMedium,
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = modeMenuExpanded, onDismissRequest = { modeMenuExpanded = false }) {
                PictureEnhancementMode.entries.filterNot { it == PictureEnhancementMode.Off }.forEach { mode ->
                    val isSelected = mode == settings.mode
                    DropdownMenuItem(
                        text = { Text(mode.label) },
                        modifier = Modifier.semantics { selected = isSelected },
                        trailingIcon = {
                            if (isSelected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            } else {
                                Box(Modifier.size(18.dp))
                            }
                        },
                        onClick = {
                            modeMenuExpanded = false
                            onChange(settings.copy(mode = mode, paused = false))
                        },
                    )
                }
            }
        }
    }

    if (settings.mode == PictureEnhancementMode.Off) return
    val options = settings.options
    EnhancementSlider("Сила эффекта", options.strength) { onChange(settings.withOptions(options.copy(strength = it))) }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).toggleable(
            value = options.protectTones,
            role = Role.Checkbox,
            onValueChange = { onChange(settings.withOptions(options.copy(protectTones = it))) },
        ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = options.protectTones, onCheckedChange = null)
        Column {
            Text("Защищать чёрное и белое", style = MaterialTheme.typography.bodySmall)
            Text("Слабее эффект у чёрного и белого", style = MaterialTheme.typography.labelSmall)
        }
    }
    if (settings.mode == PictureEnhancementMode.Clahe) {
        EnhancementSlider("Локальный контраст", options.clip, 100..400) {
            onChange(settings.withOptions(options.copy(clip = it)))
        }
        EnhancementSlider("Насыщенность приглушённых цветов", options.vibrance) {
            onChange(settings.withOptions(options.copy(vibrance = it)))
        }
    }
    if (settings.mode == PictureEnhancementMode.GuidedTone) {
        EnhancementSlider("Осветление теней", options.shadows) {
            onChange(settings.withOptions(options.copy(shadows = it)))
        }
        EnhancementSlider("Смягчение светов", options.highlights) {
            onChange(settings.withOptions(options.copy(highlights = it)))
        }
    }
}


@Preview
@Composable
private fun PictureEnhancementControlsPreview() {
    Column {
        PictureEnhancementControls(PictureEnhancementSettings(mode = PictureEnhancementMode.Clahe)) {}
    }
}
