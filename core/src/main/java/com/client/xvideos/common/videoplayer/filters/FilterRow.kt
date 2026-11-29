package com.client.xvideos.common.videoplayer.filters

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Exposure
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@Composable
internal fun FilterRow(
    parameter: VideoFilterParameter,
    saved: Int,
    bypassed: Boolean,
    onToggle: () -> Unit,
    onAdjust: (Int) -> Unit,
) {
    val icon = when (parameter) {
        VideoFilterParameter.Brightness -> Icons.Filled.Brightness6
        VideoFilterParameter.Contrast -> Icons.Filled.Contrast
        VideoFilterParameter.Saturation -> Icons.Filled.Palette
        VideoFilterParameter.Gamma -> Icons.Filled.Exposure
        VideoFilterParameter.Hue -> Icons.Filled.Colorize
        VideoFilterParameter.Sharpness -> Icons.Filled.ChangeHistory
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconToggleButton(
            checked = saved != 0 && !bypassed,
            enabled = saved != 0,
            onCheckedChange = { onToggle() },
            modifier = Modifier.semantics {
                if (bypassed) stateDescription = "Отключено, сохранено $saved"
            },
        ) {
            Icon(
                icon,
                contentDescription = "${parameter.title}. Включить или отключить коррекцию",
                tint = if (saved != 0 && !bypassed) ActiveFilterColor else Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = { onAdjust(-1) }, enabled = saved > parameter.range.first || bypassed) {
            Icon(
                Icons.Filled.Remove,
                contentDescription = "${parameter.title}. Уменьшить",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = "${parameter.title}: $saved",
            modifier = Modifier.weight(1f),
            color = Color.White.copy(alpha = if (bypassed) 0.65f else 1f),
            style = MaterialTheme.typography.bodySmall,
        )
        IconButton(onClick = { onAdjust(1) }, enabled = saved < parameter.range.last || bypassed) {
            Icon(
                Icons.Filled.Add,
                contentDescription = "${parameter.title}. Увеличить",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
