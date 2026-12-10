package com.client.xvideos.l.ui.screens.screenFullScreen.molecule

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.client.xvideos.common.imageenhancement.ui.atom.CompactPictureSlider
import kotlin.math.roundToInt

@Composable
internal fun PictureFilterSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    neutral: Float,
    onValueChange: (Float) -> Unit,
) {
    val percent = ((value - neutral) * 100).roundToInt()
    CompactPictureSlider(
        title = label,
        valueText = if (percent > 0) "+$percent%" else "$percent%",
        value = value,
        range = range,
        onValueChange = onValueChange,
    )
}


@Preview
@Composable
private fun PictureFilterSliderPreview() {
    Column { PictureFilterSlider("Контраст", 1.15f, 0.5f..1.5f, neutral = 1f) {} }
}
