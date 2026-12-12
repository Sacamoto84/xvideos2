package com.client.xvideos.common.p2p.ui

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import com.client.xvideos.common.snackbar.SnackBar

@Composable
internal fun rememberEnableP2pBluetooth(onEnabled: () -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onEnabled()
    }
    return {
        try {
            launcher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } catch (_: ActivityNotFoundException) {
            SnackBar.error("Включите Bluetooth в настройках телефона и снова откройте P2P.")
        } catch (_: SecurityException) {
            SnackBar.error("Разрешите доступ к ближайшим устройствам в настройках приложения.")
        }
    }
}
