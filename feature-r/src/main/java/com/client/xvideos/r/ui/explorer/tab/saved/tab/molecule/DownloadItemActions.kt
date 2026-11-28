package com.client.xvideos.r.ui.explorer.tab.saved.tab.molecule

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import com.client.xvideos.common.expandmenu.ExpandMenuActionItem
import com.client.xvideos.r.common.export.AnvilEngine
import com.client.xvideos.r.common.export.RedExportModel
import com.client.xvideos.r.ui.explorer.tab.saved.tab.atom.SavedItemActionsMenu
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotion

@Composable
internal fun DownloadItemActions(
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
    onInformation: () -> Unit = {},
    onOpenInSvPlayer: (() -> Unit)? = null,
    isCopy: Boolean = false,
    onExport: ((RedExportModel) -> Unit)? = null,
    exportedModels: Set<RedExportModel> = emptySet(),
    onCancelExport: (() -> Unit)? = null,
) {
    SavedItemActionsMenu(modifier = modifier, iconModifier = iconModifier) { dismiss ->
        var choosingModel by remember { mutableStateOf(false) }
        if (choosingModel && onExport != null) {
            val fast = RedExportModel.SMOOTH_MOTION
            val context = LocalContext.current
            val supportsSmoothMotion = remember(context) { SmoothMotion.isSupported(context) }
            val supportsAnvil = remember { AnvilEngine.isSupported() }
            val choices = RedExportModel.entries.filter { it.canGenerate }
            for (model in choices) {
                val exported = model in exportedModels
                val available = when (model) {
                    fast -> supportsSmoothMotion
                    RedExportModel.ANVIL -> supportsAnvil
                    else -> false
                }
                val label = when {
                    exported -> "${model.label} · готово"
                    model == RedExportModel.ANVIL && !available -> "${model.label} · требуется NPU MediaTek"
                    model == RedExportModel.ANVIL -> "${model.label} · эксперимент"
                    !available -> "${model.label} · требуется OpenGL ES 3.2"
                    model == fast -> "${model.label} · быстрый режим"
                    else -> model.label
                }
                DropdownMenuItem(
                    text = { Text(label) },
                    enabled = !exported && available,
                    onClick = {
                        choosingModel = false
                        dismiss()
                        onExport(model)
                    },
                )
            }
            return@SavedItemActionsMenu
        }
        ExpandMenuActionItem(Icons.Outlined.Fullscreen, "Открыть во весь экран") {
            dismiss()
            onOpen()
        }
        if (onOpenInSvPlayer != null) {
            ExpandMenuActionItem(Icons.Outlined.PlayCircleOutline, "Открыть в SVPlayer") {
                dismiss()
                onOpenInSvPlayer()
            }
        }
        ExpandMenuActionItem(Icons.Outlined.Info, "Информация") {
            dismiss()
            onInformation()
        }
        ExpandMenuActionItem(Icons.Outlined.Share, if (isCopy) "Поделиться копией" else "Поделиться") {
            dismiss()
            onShare()
        }
        if (onExport != null) {
            ExpandMenuActionItem(Icons.Outlined.Add, "Создать копию 120 fps") {
                choosingModel = true
            }
        }
        if (onCancelExport != null) {
            ExpandMenuActionItem(Icons.Outlined.Close, "Отменить экспорт") {
                dismiss()
                onCancelExport()
            }
        }
        ExpandMenuActionItem(Icons.Outlined.Delete, if (isCopy) "Удалить копию" else "Удалить загрузку") {
            dismiss()
            onDelete()
        }
    }
}

@Preview
@Composable
private fun DownloadItemActionsPreview() {
    DownloadItemActions(onOpen = {}, onShare = {}, onDelete = {})
}
