package com.client.xvideos.l.ui.screens.screenFullScreen.molecule

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.l.model.Waifu2xNoiseLevel
import com.client.xvideos.l.ui.element.Waifu2xSettingsDialog
import com.client.xvideos.l.ui.screens.screenFullScreen.model.LPictureEnhancementSettings

@Stable
class FullscreenEnhancement internal constructor(internal val pictureKey: Any?) {
    internal var settings by mutableStateOf(LPictureEnhancementSettings())
    internal var showDetails by mutableStateOf(false)
    internal var waifu2xEnabled by mutableStateOf(false)
    internal var waifu2xNoise by mutableStateOf(Waifu2xNoiseLevel.Level1)
    internal var waifu2xLimit by mutableStateOf<Int?>(null)
}

@Composable
fun rememberFullscreenEnhancement(pictureKey: Any?): FullscreenEnhancement {
    val state = remember(pictureKey) { FullscreenEnhancement(pictureKey) }
    if (!LocalInspectionMode.current) {
        val saved by Settings.l_picture_enhancement.field.collectAsStateWithLifecycle()
        val showDetails by Settings.l_picture_enhancement_show_details.field.collectAsStateWithLifecycle()
        val noise by Settings.l_waifu2x_noise_level.field.collectAsStateWithLifecycle()
        val limitEnabled by Settings.l_waifu2x_limit_enabled.field.collectAsStateWithLifecycle()
        val limit by Settings.l_waifu2x_limit_megapixels.field.collectAsStateWithLifecycle()
        val settings = remember(saved) { LPictureEnhancementSettings.decode(saved) }
        SideEffect {
            state.settings = settings
            state.showDetails = showDetails
            state.waifu2xNoise = Waifu2xNoiseLevel.fromValue(noise)
            state.waifu2xLimit = limit.takeIf { limitEnabled }
        }
    }
    return state
}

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
                LPictureEnhancementPopup(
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

@Composable
private fun EnhancementButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    settingsLabel: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Box(
        modifier = Modifier.size(48.dp).clip(CircleShape)
            .semantics { toggleableState = ToggleableState(enabled) }
            .combinedClickable(
                role = Role.Switch,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = settingsLabel,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = if (enabled) Color(0xFF80DEEA) else Color.White)
    }
}
