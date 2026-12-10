package com.client.xvideos.common.videoplayer.filters

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun FilterSectionHeader(title: String, showDivider: Boolean = true) {
    Column(Modifier.fillMaxWidth()) {
        if (showDivider) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(1.dp)
                .background(Color.White.copy(alpha = 0.18f)))
        }
        Text(
            text = title,
            modifier = Modifier.padding(start = 8.dp, top = 7.dp, bottom = 3.dp),
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 11.sp,
            lineHeight = 14.sp,
        )
    }
}
