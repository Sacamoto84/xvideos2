package com.client.xvideos.common.imageenhancement.ui.molecule

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.client.xvideos.common.imageenhancement.PictureEnhancementSettings
import kotlin.math.roundToInt

@Composable
internal fun PictureEnhancementPopup(
    settings: PictureEnhancementSettings,
    showDetails: Boolean,
    onShowDetailsChange: (Boolean) -> Unit,
    onChange: (PictureEnhancementSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val position = remember(density) {
        EnhancementPopupPosition(gap = with(density) { 4.dp.roundToPx() })
    }
    val heightLimit = LocalConfiguration.current.screenHeightDp.dp * 0.75f
    val colors = MaterialTheme.colorScheme
    Popup(position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Surface(
            modifier = Modifier.width(248.dp).heightIn(max = heightLimit),
            shape = MaterialTheme.shapes.medium,
            color = colors.surface.copy(alpha = 0.56f),
            contentColor = colors.onSurface,
            shadowElevation = 4.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(36.dp).pointerInput(position) {
                            detectDragGestures { change, amount ->
                                change.consume()
                                position.dragBy(amount)
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.DragIndicator,
                            contentDescription = "Перетащить окно автоулучшения",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text("Автоулучшение", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Checkbox(
                        checked = showDetails,
                        onCheckedChange = onShowDetailsChange,
                        modifier = Modifier.size(32.dp).semantics {
                            contentDescription = "Показывать модель и настройки на картинке"
                        },
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Закрыть настройки автоулучшения",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PictureEnhancementControls(settings, onChange)
                }
            }
        }
    }
}

private class EnhancementPopupPosition(private val gap: Int) : PopupPositionProvider {
    private var draggedPosition by mutableStateOf<Offset?>(null)
    private var anchorPosition = Offset.Zero
    private var bounds = Offset.Zero

    fun dragBy(delta: Offset) {
        val current = (draggedPosition ?: anchorPosition).withinBounds()
        draggedPosition = (current + delta).withinBounds()
    }

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        bounds = Offset(
            (windowSize.width - popupContentSize.width).coerceAtLeast(0).toFloat(),
            (windowSize.height - popupContentSize.height).coerceAtLeast(0).toFloat(),
        )
        val x = if (layoutDirection == LayoutDirection.Ltr) {
            anchorBounds.right - popupContentSize.width
        } else {
            anchorBounds.left
        }
        anchorPosition = Offset(x.toFloat(), (anchorBounds.bottom + gap).toFloat())
        val position = (draggedPosition ?: anchorPosition).withinBounds()
        return IntOffset(position.x.roundToInt(), position.y.roundToInt())
    }

    private fun Offset.withinBounds() = Offset(x.coerceIn(0f, bounds.x), y.coerceIn(0f, bounds.y))
}


@Preview
@Composable
private fun PictureEnhancementPopupPreview() {
    Box(Modifier.size(24.dp)) {
        PictureEnhancementPopup(PictureEnhancementSettings(), false, {}, {}, {})
    }
}
