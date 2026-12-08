package com.client.xvideos.common.videoplayer.filters

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun FilterRow(
    title: String,
    icon: ImageVector,
    range: IntRange,
    saved: Int,
    bypassed: Boolean,
    onToggle: () -> Unit,
    onAdjust: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(FilterRowHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompactFilterIconButton(
            icon = icon,
            contentDescription = "$title. Включить или отключить коррекцию",
            tint = if (saved != 0 && !bypassed) ActiveFilterColor else Color.White,
            enabled = saved != 0,
            modifier = Modifier.semantics {
                if (bypassed) stateDescription = "Отключено, сохранено $saved"
            },
            onClick = onToggle,
        )
        CompactFilterIconButton(
            icon = Icons.Filled.Remove,
            contentDescription = "$title. Уменьшить",
            tint = Color.White,
            enabled = saved > range.first || bypassed,
            onClick = { onAdjust(-1) },
        )
        Text(
            text = "$title: $saved",
            modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
            color = Color.White.copy(alpha = if (bypassed) 0.65f else 1f),
            fontSize = 11.sp,
            lineHeight = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        CompactFilterIconButton(
            icon = Icons.Filled.Add,
            contentDescription = "$title. Увеличить",
            tint = Color.White,
            enabled = saved < range.last || bypassed,
            onClick = { onAdjust(1) },
        )
    }
}
