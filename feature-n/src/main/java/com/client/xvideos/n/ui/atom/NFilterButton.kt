package com.client.xvideos.n.ui.atom

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview

/**
 * Кнопка вызова фильтров каталога манги (аналог FilterButton из раздела L).
 */
@Composable
fun NFilterButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hasActiveFilter: Boolean = false,
    label: String = "Фильтры"
) {
    NAlbumListActionButton(
        label = label,
        onClick = onClick,
        modifier = modifier,
        active = hasActiveFilter
    ) {
        Icon(
            imageVector = Icons.Default.FilterList,
            contentDescription = null,
            tint = if (hasActiveFilter) Color(0xFFED2553) else Color.White
        )
    }
}

@Preview
@Composable
private fun NFilterButtonPreview() {
    NFilterButton(
        onClick = {},
        hasActiveFilter = true
    )
}
