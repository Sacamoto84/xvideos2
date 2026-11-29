package com.client.xvideos.common.videoplayer.filters

enum class VideoFilterMode {
    Disabled,
    Standby,
    Active;

    companion object {
        fun forFullscreen(isFullscreen: Boolean) = if (isFullscreen) Active else Standby
    }
}
