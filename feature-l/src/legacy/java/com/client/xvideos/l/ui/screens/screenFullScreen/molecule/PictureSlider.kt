package com.client.xvideos.l.ui.screens.screenFullScreen.molecule

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PictureSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)?,
    interactionSource: MutableInteractionSource,
    modifier: Modifier,
    thumb: @Composable (SliderState) -> Unit,
    track: @Composable (SliderState) -> Unit,
) = Slider(
    value = value,
    valueRange = range,
    onValueChange = onValueChange,
    onValueChangeFinished = onValueChangeFinished,
    interactionSource = interactionSource,
    modifier = modifier,
    thumb = thumb,
    track = track,
)
