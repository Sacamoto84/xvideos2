package com.client.xvideos.common.imageenhancement.ui.atom

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
fun CompactPictureSlider(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(valueText, style = MaterialTheme.typography.bodySmall)
    }
    PictureSliderTrack(title, value, range, onValueChange, onValueChangeFinished)
}

@Preview
@Composable
private fun CompactPictureSliderPreview() {
    Column { CompactPictureSlider("Яркость", "+5%", 0.05f, -0.25f..0.25f, {}) }
}
