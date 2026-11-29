package com.client.xvideos.common.traficStatistic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.common.videoplayer.stats.PlayerFrameStatsMonitor

@Composable
fun AppNetworkSpeedMonitorLite() {
    val trafficFlow = rememberTrafficFlow()
    val trafficData by trafficFlow.collectAsStateWithLifecycle()
    val frameStatsEnabled by Settings.player_frame_drop_monitor.field.collectAsStateWithLifecycle()
    val frameStats by PlayerFrameStatsMonitor.stats.collectAsStateWithLifecycle()

    AppNetworkSpeedMonitorLiteContent(
        downloadSpeed = trafficData.downloadSpeed,
        sessionDownloaded = trafficData.sessionDownloaded,
        frameStats = frameStats.takeIf { frameStatsEnabled },
    )
}
