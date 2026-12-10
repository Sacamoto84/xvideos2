package com.client.xvideos.common.imageenhancement.ui.atom

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun EnhancementButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    settingsLabel: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Box(
        modifier = Modifier.size(48.dp).clip(CircleShape)
            .semantics { toggleableState = ToggleableState(enabled) }
            .combinedClickable(
                role = Role.Switch,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = settingsLabel,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = if (enabled) Color(0xFF80DEEA) else Color.White)
    }
}

@Preview
@Composable
private fun EnhancementButtonPreview() {
    EnhancementButton(Icons.Default.AutoAwesome, "waifu2x 2×", true, "Настройки waifu2x", {}, {})
}
