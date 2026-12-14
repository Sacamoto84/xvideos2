package com.client.xvideos.common.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.theme.Theme

/**
 * Кнопка серверного избранного в шапке альбома.
 */
@Composable
fun AlbumInfoButtonServerFavorite(
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    label: String? = null
) {
    val buttonText = label ?: if (isFavorite) "Удалить альбом с сервера" else "Добавить альбом на сервер"
    val iconVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder
    AlbumInfoActionButton(buttonText, iconVector, isFavorite, isLoading, onClick, modifier)
}

@Composable
internal fun AlbumInfoActionButton(
    buttonText: String,
    iconVector: ImageVector,
    isSelected: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val iconTint = if (isSelected) Theme.L.red else Color.White
    val backgroundColor = if (isSelected) Theme.L.grey6 else Theme.L.red
    val buttonTextStyle = remember(Theme.L.Type.button) {
        Theme.L.Type.button.copy(color = Color.White)
    }
    val styledBase = remember(Theme.L.grey3, backgroundColor) {
        val shape = RoundedCornerShape(4.dp)
        Modifier
            .padding(top = 2.dp, bottom = 4.dp)
            .height(46.dp)
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, Theme.L.grey3, shape)
            .background(backgroundColor)
    }

    // Подпись в ряду из трёх на широком окне обрезается — подсказка даёт её целиком.
    HintTooltip(text = buttonText, modifier = modifier) {
        Box(
            modifier = styledBase.clickable(enabled = !isLoading, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
            } else {
                // Отступ и одна строка — для узкой кнопки в ряду из трёх на широком окне.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = buttonText,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = buttonText,
                        color = Color.White,
                        style = buttonTextStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun AlbumInfoButtonServerFavoriteNotLikedPreview() {
    AlbumInfoButtonServerFavorite(isFavorite = false, onClick = {})
}

@Preview
@Composable
private fun AlbumInfoButtonServerFavoriteLikedPreview() {
    AlbumInfoButtonServerFavorite(isFavorite = true, onClick = {})
}
