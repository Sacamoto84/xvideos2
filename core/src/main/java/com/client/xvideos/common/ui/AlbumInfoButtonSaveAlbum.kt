package com.client.xvideos.common.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview

@Composable
fun AlbumInfoButtonSaveAlbum(
    saved: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
) {
    AlbumInfoActionButton(
        buttonText = if (saved) "Удалить из сохранённых" else "Сохранить альбом",
        iconVector = if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
        isSelected = saved,
        isLoading = isLoading,
        onClick = onClick,
        modifier = modifier,
    )
}

@Preview
@Composable
private fun AlbumInfoButtonSaveAlbumPreview() {
    AlbumInfoButtonSaveAlbum(saved = false, onClick = {})
}

@Preview
@Composable
private fun AlbumInfoButtonSaveAlbumSavedPreview() {
    AlbumInfoButtonSaveAlbum(saved = true, onClick = {})
}
