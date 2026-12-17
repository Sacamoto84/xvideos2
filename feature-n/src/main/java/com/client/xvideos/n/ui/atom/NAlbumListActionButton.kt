package com.client.xvideos.n.ui.atom

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.ui.HintTooltip

internal val NAlbumListActionSize = 48.dp

@Composable
internal fun NAlbumListActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    icon: @Composable () -> Unit
) {
    HintTooltip(text = label, modifier = modifier) {
        Box(
            modifier = Modifier
                .size(NAlbumListActionSize)
                .background(Color(0xFF414141))
                .border(2.dp, if (active) Color(0xFFED2553) else Color(0xFF434343))
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
    }
}

@Preview
@Composable
private fun NAlbumListActionButtonPreview() {
    NAlbumListActionButton(label = "Фильтры", onClick = {}) {
        Icon(Icons.Default.FilterList, contentDescription = null, tint = Color.White)
    }
}
