package com.client.xvideos.common.imageenhancement

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.client.xvideos.common.settings.Settings

@Composable
fun rememberFullscreenEnhancement(pictureKey: Any?): FullscreenEnhancement {
    val state = remember(pictureKey) { FullscreenEnhancement(pictureKey) }
    if (!LocalInspectionMode.current) {
        val saved by Settings.l_picture_enhancement.field.collectAsStateWithLifecycle()
        val showDetails by Settings.l_picture_enhancement_show_details.field.collectAsStateWithLifecycle()
        val noise by Settings.l_waifu2x_noise_level.field.collectAsStateWithLifecycle()
        val limitEnabled by Settings.l_waifu2x_limit_enabled.field.collectAsStateWithLifecycle()
        val limit by Settings.l_waifu2x_limit_megapixels.field.collectAsStateWithLifecycle()
        val settings = remember(saved) { PictureEnhancementSettings.decode(saved) }
        SideEffect {
            state.settings = settings
            state.showDetails = showDetails
            state.waifu2xNoise = Waifu2xNoiseLevel.fromValue(noise)
            state.waifu2xLimit = limit.takeIf { limitEnabled }
        }
    }
    return state
}
