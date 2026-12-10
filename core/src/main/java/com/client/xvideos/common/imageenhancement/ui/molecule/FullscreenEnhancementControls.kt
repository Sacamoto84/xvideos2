package com.client.xvideos.common.imageenhancement.ui.molecule

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.client.xvideos.common.imageenhancement.FullscreenEnhancement
import com.client.xvideos.common.imageenhancement.rememberFullscreenEnhancement
import com.client.xvideos.common.imageenhancement.ui.atom.EnhancementButton
import com.client.xvideos.common.settings.Settings

@Composable
fun FullscreenEnhancementControls(
    state: FullscreenEnhancement,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
) {
    var showSettings by remember(state) { mutableStateOf(false) }
    var showWaifu2xSettings by rememberSaveable(state.pictureKey) { mutableStateOf(false) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        EnhancementButton(
            Icons.Default.AutoAwesome, "waifu2x 2×", state.waifu2xEnabled, "Настройки waifu2x",
            onClick = { state.waifu2xEnabled = !state.waifu2xEnabled },
            onLongClick = { showWaifu2xSettings = true },
        )
        Box {
            EnhancementButton(
                Icons.Default.Palette, "Автоулучшение картинки", state.settings.isOn, "Настройки автоулучшения",
                onClick = { Settings.l_picture_enhancement.setValue(state.settings.toggled().encode()) },
                onLongClick = {
                    onOpenSettings()
                    showSettings = true
                },
            )
            if (showSettings) {
                PictureEnhancementPopup(
                    settings = state.settings,
                    showDetails = state.showDetails,
                    onShowDetailsChange = Settings.l_picture_enhancement_show_details::setValue,
                    onChange = { Settings.l_picture_enhancement.setValue(it.encode()) },
                    onDismiss = { showSettings = false },
                )
            }
        }
    }
    if (showWaifu2xSettings) {
        Waifu2xSettingsDialog(
            noiseLevel = state.waifu2xNoise,
            onSave = {
                Settings.l_waifu2x_noise_level.setValue(it.value)
                showWaifu2xSettings = false
            },
            onDismiss = { showWaifu2xSettings = false },
        )
    }
}


@Preview
@Composable
private fun FullscreenEnhancementControlsPreview() {
    FullscreenEnhancementControls(rememberFullscreenEnhancement(pictureKey = null))
}
