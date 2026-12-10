package com.client.xvideos.screenSettings.section

import com.client.xvideos.R

import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.screenSettings.components.SettingsDivider
import com.client.xvideos.screenSettings.components.SettingsGroup
import com.client.xvideos.screenSettings.components.SettingsListItem
import com.client.xvideos.screenSettings.components.SettingsValueRow
import com.client.xvideos.screenSettings.components.IntSliderSetting
import com.client.xvideos.common.settings.ThumbnailsSize
import com.client.xvideos.screenSettings.components.ThumbnailSizeSelector
import com.client.xvideos.common.snackbar.SnackBar
import com.client.xvideos.common.imageenhancement.Waifu2xNoiseLevel
import com.client.xvideos.common.imageenhancement.ui.molecule.Waifu2xSettingsDialog
import com.client.xvideos.screenSettings.molecule.LProfileRow

@Composable
internal fun LSettingsSection(
    lLogin: String,
    hasLAccount: Boolean,
    onLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val thumbnailSize by Settings.thumbalistSize.field.collectAsStateWithLifecycle()
    val waifu2xLimitEnabled by Settings.l_waifu2x_limit_enabled.field.collectAsStateWithLifecycle()
    val waifu2xLimitMegapixels by Settings.l_waifu2x_limit_megapixels.field.collectAsStateWithLifecycle()
    val waifu2xNoiseValue by Settings.l_waifu2x_noise_level.field.collectAsStateWithLifecycle()
    val waifu2xNoiseLevel = Waifu2xNoiseLevel.fromValue(waifu2xNoiseValue)
    var showWaifu2xSettings by rememberSaveable { mutableStateOf(false) }
    val currentDisplayName = remember(thumbnailSize) {
        ThumbnailsSize.fromValue(thumbnailSize)?.displayName ?: "?"
    }

    // Стираем только сохранённый профиль: сессию закрывает репозиторий L, когда
    // на следующем запросе увидит, что профиля больше нет.
    val onLogoutL = remember {
        {
            Settings.l_profile.clear()
            SnackBar.success("Вы вышли из профиля L")
        }
    }
    val onSelectThumbnailSize: (String) -> Unit = remember {
        { selectedDisplayName ->
            ThumbnailsSize.fromDisplayName(selectedDisplayName)?.apply {
                Settings.thumbalistSize.setValue(value)
                SnackBar.success("Размер миниатюры: $displayName")
            }
        }
    }

    SettingsGroup(modifier = modifier) {
        LProfileRow(
            login = lLogin,
            hasAccount = hasLAccount,
            onLogin = onLogin,
            onLogout = onLogoutL
        )
        SettingsDivider()
        SettingsValueRow(
            icon = R.drawable.icon_luscious,
            text = "Размер миниатюры",
            value = currentDisplayName
        )
        ThumbnailSizeSelector(
            currentValue = currentDisplayName,
            onSelected = onSelectThumbnailSize
        )
        SettingsDivider()
        SettingsListItem(
            text = "Шумоподавление waifu2x",
            subtitle = waifu2xNoiseLevel.label,
            onClick = { showWaifu2xSettings = true },
        )
        SettingsListItem(
            text = "Ограничить разрешение waifu2x",
            subtitle = if (waifu2xLimitEnabled) "До $waifu2xLimitMegapixels Мп" else "Без лимита",
            modifier = Modifier.toggleable(
                value = waifu2xLimitEnabled,
                role = Role.Checkbox,
                onValueChange = { Settings.l_waifu2x_limit_enabled.setValue(it) },
            ),
            trailing = { Checkbox(checked = waifu2xLimitEnabled, onCheckedChange = null) },
        )
        if (waifu2xLimitEnabled) {
            IntSliderSetting(
                text = "Максимальное разрешение waifu2x",
                value = waifu2xLimitMegapixels,
                min = 1,
                max = 64,
                step = 1,
                suffix = " Мп",
                onValueChangeFinished = { Settings.l_waifu2x_limit_megapixels.setValue(it) },
            )
        }
    }
    if (showWaifu2xSettings) {
        Waifu2xSettingsDialog(
            noiseLevel = waifu2xNoiseLevel,
            onSave = {
                Settings.l_waifu2x_noise_level.setValue(it.value)
                showWaifu2xSettings = false
            },
            onDismiss = { showWaifu2xSettings = false },
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF262626)
@Composable
private fun LSettingsSectionPreview() {
    LSettingsSection(lLogin = "preview_user", hasLAccount = true, onLogin = {}, modifier = Modifier)
}
