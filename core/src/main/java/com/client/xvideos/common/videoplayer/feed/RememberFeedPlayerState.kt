package com.client.xvideos.common.videoplayer.feed

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.client.xvideos.common.settings.Settings

@Composable
fun rememberFeedPlayerState(
    poolCapacity: Int = FeedPlayerState.DEFAULT_POOL_CAPACITY,
    allowInterpolation: Boolean = true,
): FeedPlayerState {
    val context = LocalContext.current
    val enableInterpolation by Settings.video_frame_interpolation.field.collectAsStateWithLifecycle()
    val useInterpolation = allowInterpolation && enableInterpolation
    val state = remember(context, poolCapacity, useInterpolation) {
        FeedPlayerState(context, poolCapacity, useInterpolation)
    }
    // Освобождение объявлено первым: эффекты снимаются в обратном порядке, и
    // foreground-режим выключается у ещё живого пула. Раньше пул освобождался
    // раньше, а режим выключался уже на освобождённом.
    DisposableEffect(state) { onDispose { state.release() } }
    LifecycleStartEffect(state) {
        state.setForegroundMode(true)
        onStopOrDispose { state.setForegroundMode(false) }
    }
    return state
}
