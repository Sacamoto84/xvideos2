package com.client.xvideos.common.videoplayer.filters

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(UnstableApi::class)
@Composable
internal fun rememberVideoFilterEffect(enabled: Boolean): Effect {
    val context = LocalContext.current
    val enabledForGl = remember { AtomicBoolean(enabled) }
    SideEffect { enabledForGl.set(enabled) }
    return remember(context) { createVideoFilterEffect(context, enabled = enabledForGl::get) }
}
