package com.client.xvideos.r.ui.expand_menu_video

import com.client.xvideos.common.videoplayer.util.effectiveInterpolationFps
import com.client.xvideos.common.videoplayer.util.supportedInterpolationFps

import androidx.collection.intListOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.r.ui.explorer.tab.saved.tab.account.accountMenuItemColors
import com.client.xvideos.common.videoplayer.util.isPlaybackInterpolationSupported

@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun PlaybackInterpolationMenu(allowInterpolation: Boolean, closeParent: () -> Unit) {
    val context = LocalContext.current
    val supported = remember(context) { isPlaybackInterpolationSupported(context) }
    val enabled by Settings.video_frame_interpolation.field.collectAsStateWithLifecycle()
    val savedFps by Settings.video_frame_interpolation_max_fps.field.collectAsStateWithLifecycle()
    val fpsOptions = supportedInterpolationFps()
    val limit = fpsOptions.effectiveInterpolationFps(savedFps) ?: 0
    var expanded by remember { mutableStateOf(false) }
    val active = if (enabled) limit else 0
    val available = supported && allowInterpolation && fpsOptions.isNotEmpty()
    Box {
        DropdownMenuItem(
            text = {
                Text(when {
                    !allowInterpolation -> "Готовые 120 fps"
                    !available -> "Интерполяция недоступна"
                    enabled -> "Интерполяция · $limit fps"
                    else -> "Интерполяция"
                })
            },
            leadingIcon = { Icon(Icons.Default.SlowMotionVideo, contentDescription = null) },
            trailingIcon = if (available) {
                { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null) }
            } else null,
            colors = accountMenuItemColors(),
            enabled = available,
            onClick = { expanded = !expanded },
        )
        if (available) {
            DropdownMenuPopup(
                popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(interpolationMenuPosition),
                expanded = expanded,
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = false),
            ) {
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShape(0, 1),
                    modifier = Modifier.widthIn(min = 200.dp),
                ) {
                    for (fps in listOf(0) + fpsOptions) {
                        DropdownMenuItem(
                            text = { Text(if (fps == 0) "Без интерполяции" else "$fps fps") },
                            modifier = Modifier.semantics { selected = active == fps },
                            trailingIcon = if (active == fps) {
                                { Icon(Icons.Default.Check, contentDescription = null) }
                            } else null,
                            onClick = {
                                if (fps != 0) Settings.video_frame_interpolation_max_fps.setValue(fps)
                                Settings.video_frame_interpolation.setValue(fps != 0)
                                expanded = false
                                closeParent()
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
private val interpolationMenuPosition = MenuAnchorPosition.Custom(
    xCandidates = {
        val left = anchorBounds.left - menuSize.width
        val right = anchorBounds.right
        // The parent opens against the end edge, so clamp the submenu toward the start on narrow screens.
        if (layoutDirection == LayoutDirection.Ltr) intListOf(left, right, 0)
        else intListOf(right, left, windowSize.width - menuSize.width)
    },
    yCandidates = {
        intListOf(anchorBounds.top, anchorBounds.bottom - menuSize.height, windowSize.height - menuSize.height)
    },
)
