package com.client.xvideos.screenSettings.section

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.client.xvideos.screenSettings.components.SettingsListItem

@Composable
internal fun <T> InterpolationChoice(
    title: String,
    current: String,
    entries: List<T>,
    label: (T) -> String,
    enabled: (T) -> Boolean = { true },
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        SettingsListItem(text = title, subtitle = current, onClick = { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (entry in entries) {
                DropdownMenuItem(text = { Text(label(entry)) }, enabled = enabled(entry), onClick = {
                    expanded = false
                    onSelect(entry)
                })
            }
        }
    }
}
