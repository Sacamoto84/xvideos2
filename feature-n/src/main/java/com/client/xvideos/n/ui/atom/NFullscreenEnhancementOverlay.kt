package com.client.xvideos.n.ui.atom

import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.client.xvideos.common.imageenhancement.FullscreenEnhancement
import com.client.xvideos.common.imageenhancement.rememberFullscreenEnhancement
import com.client.xvideos.common.imageenhancement.ui.molecule.FullscreenEnhancementControls

@Composable
internal fun NFullscreenEnhancementOverlay(enhancement: FullscreenEnhancement, modifier: Modifier = Modifier) {
    FullscreenEnhancementControls(
        enhancement,
        modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.End)),
    )
}

@Preview
@Composable
private fun NFullscreenEnhancementOverlayPreview() {
    NFullscreenEnhancementOverlay(rememberFullscreenEnhancement(pictureKey = null))
}
