package com.client.xvideos.n.ui.screens.gallery.molecule

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.client.xvideos.common.ui.AlbumInfoButtonSaveAlbum
import com.client.xvideos.common.ui.AlbumInfoButtonServerFavorite
import com.client.xvideos.n.ui.screens.gallery.NServerFavoriteState

@Composable
internal fun NGalleryFavoriteActions(
    isFavorite: Boolean,
    canToggleFavorite: Boolean,
    onFavoriteClick: () -> Unit,
    serverFavorite: NServerFavoriteState,
    onServerFavoriteClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        AlbumInfoButtonSaveAlbum(
            saved = isFavorite,
            isLoading = !canToggleFavorite,
            onClick = onFavoriteClick,
        )
        AlbumInfoButtonServerFavorite(
            isFavorite = serverFavorite.saved == true,
            isLoading = serverFavorite.loading,
            onClick = onServerFavoriteClick,
            label = if (serverFavorite.readError != null) "Проверить избранное" else null
        )
    }
}

@Preview(widthDp = 360)
@Composable
private fun NGalleryFavoriteActionsPreview() {
    NGalleryFavoriteActions(
        isFavorite = false,
        canToggleFavorite = true,
        onFavoriteClick = {},
        serverFavorite = NServerFavoriteState(),
        onServerFavoriteClick = {},
    )
}
