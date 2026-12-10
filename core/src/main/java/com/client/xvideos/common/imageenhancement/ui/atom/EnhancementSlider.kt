package com.client.xvideos.common.imageenhancement.ui.atom

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import kotlin.math.roundToInt

@Composable
internal fun EnhancementSlider(
    title: String,
    value: Int,
    range: IntRange = 0..100,
    onCommit: (Int) -> Unit,
) {
    var thumb by remember(title) { mutableFloatStateOf(value.toFloat()) }
    LaunchedEffect(value) { thumb = value.toFloat() }
    val currentOnCommit by rememberUpdatedState(onCommit)
    CompactPictureSlider(
        title = title,
        valueText = "${thumb.roundToInt()}%",
        value = thumb,
        range = range.first.toFloat()..range.last.toFloat(),
        onValueChange = { thumb = it },
        onValueChangeFinished = { currentOnCommit(thumb.roundToInt()) },
    )
}

@Preview
@Composable
private fun EnhancementSliderPreview() {
    Column { EnhancementSlider("Сила эффекта", 55) {} }
}
