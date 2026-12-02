package com.client.xvideos.common.videoplayer.filters

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun rememberHasActiveVideoFilters(): Boolean {
    val context = LocalContext.current
    val preferences = remember(context) { VideoFilterPreferences.get(context) }
    val state by preferences.flow.collectAsStateWithLifecycle()
    return state.hasActiveEffects
}
