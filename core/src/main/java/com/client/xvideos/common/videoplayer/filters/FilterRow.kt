package com.client.xvideos.common.videoplayer.filters

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Exposure
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

    Row(
        modifier = Modifier.fillMaxWidth().height(28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompactFilterIconButton(
            icon = icon,
            contentDescription = "${parameter.title}. Включить или отключить коррекцию",
            tint = if (saved != 0 && !bypassed) ActiveFilterColor else Color.White,
            enabled = saved != 0,
            modifier = Modifier.semantics {
                if (bypassed) stateDescription = "Отключено, сохранено $saved"
            },
            onClick = onToggle,
        )
        CompactFilterIconButton(
            icon = Icons.Filled.Remove,
            contentDescription = "${parameter.title}. Уменьшить",
            tint = Color.White,
            enabled = saved > parameter.range.first || bypassed,
            onClick = { onAdjust(-1) },
        )
        Text(
            text = "${parameter.title}: $saved",
            modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
            color = Color.White.copy(alpha = if (bypassed) 0.65f else 1f),
            fontSize = 11.sp,
            lineHeight = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        CompactFilterIconButton(
            icon = Icons.Filled.Add,
            contentDescription = "${parameter.title}. Увеличить",
            tint = Color.White,
            enabled = saved < parameter.range.last || bypassed,
            onClick = { onAdjust(1) },
        )
    }
}
