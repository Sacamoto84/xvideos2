package com.client.xvideos.common.imageenhancement.ui.molecule

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun BoxScope.PictureEnhancementStatus(details: String?, message: String?, thumbnailOverlap: Dp) {
    if (details != null) {
        Surface(
            modifier = Modifier.align(Alignment.BottomStart)
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Start + WindowInsetsSides.Bottom),
                )
                .padding(start = 8.dp, end = 8.dp, bottom = thumbnailOverlap + 8.dp),
            shape = MaterialTheme.shapes.small,
            color = Color.Black.copy(alpha = 0.72f),
            contentColor = Color.White,
        ) {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                message?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                Text(details, style = MaterialTheme.typography.labelSmall)
            }
        }
    } else if (message != null) {
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
            shape = MaterialTheme.shapes.small,
        ) {
            Text(message, Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }
}

@Preview
@Composable
private fun PictureEnhancementStatusPreview() {
    Box { PictureEnhancementStatus("CLAHE · сила 55%", "Обработка · CLAHE", 0.dp) }
}
