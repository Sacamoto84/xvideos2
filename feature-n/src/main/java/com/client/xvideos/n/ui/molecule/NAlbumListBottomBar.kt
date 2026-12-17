package com.client.xvideos.n.ui.molecule

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.theme.Theme
import com.client.xvideos.n.model.NSortType
import com.client.xvideos.n.ui.atom.NAlbumListActionSize
import com.client.xvideos.n.ui.atom.NAlbumListPageSelector
import com.client.xvideos.n.ui.atom.NFilterButton
import com.client.xvideos.n.ui.screens.explorer.tab.list.atom.NFeedSortIcon
import kotlinx.collections.immutable.persistentListOf

/**
 * Нижняя панель пагинации страниц каталога манги с поддержкой кнопки фильтров (как в разделе L).
 */
@Composable
fun NAlbumListBottomBar(
    currentPage: Int,
    totalPages: Int,
    onPageChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onFilterClick: (() -> Unit)? = null,
    hasActiveFilter: Boolean = false,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    Column(modifier = modifier) {
        HorizontalDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(NAlbumListActionSize)
                .background(Theme.tabLevel1),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingContent != null) {
                Box(Modifier.width(NAlbumListActionSize + 2.dp).padding(end = 2.dp)) {
                    leadingContent()
                }
            }

            if (onFilterClick != null) {
                NFilterButton(
                    modifier = Modifier.padding(end = 2.dp),
                    onClick = onFilterClick,
                    hasActiveFilter = hasActiveFilter
                )
            }

            NAlbumListPageSelector(
                page = currentPage,
                pageMax = totalPages,
                onChange = onPageChange,
                modifier = Modifier.weight(1f)
            )

            if (onFilterClick != null) {
                NFilterButton(
                    modifier = Modifier.padding(start = 2.dp),
                    onClick = onFilterClick,
                    hasActiveFilter = hasActiveFilter
                )
            }
            if (leadingContent != null || trailingContent != null) {
                Box(Modifier.width(NAlbumListActionSize + 2.dp).padding(start = 2.dp)) {
                    trailingContent?.invoke()
                }
            }
        }
        HorizontalDivider()
    }
}

@Preview(name = "Телефон с фильтрами", widthDp = 360)
@Preview(name = "Планшет с фильтрами", widthDp = 768)
@Composable
private fun NAlbumListBottomBarPreview() {
    NAlbumListBottomBar(
        currentPage = 1,
        totalPages = 25,
        onPageChange = {},
        onFilterClick = {},
        hasActiveFilter = true
    )
}

@Preview(name = "Телефон с сортировкой и поиском", widthDp = 360)
@Preview(name = "Планшет с сортировкой и поиском", widthDp = 768)
@Composable
private fun NAlbumListBottomBarSortPreview() {
    NAlbumListBottomBar(
        currentPage = 1,
        totalPages = 26744,
        onPageChange = {},
        leadingContent = {
            NSortMenuButton(
                options = persistentListOf(NSortType.RECENT.title),
                selectedIndex = 0,
                onSelectIndex = {},
                contentDescription = "Сортировка",
                modeIcon = { NFeedSortIcon(NSortType.RECENT) }
            )
        },
        trailingContent = { NFilterButton(onClick = {}, label = "Поиск и фильтры") }
    )
}
