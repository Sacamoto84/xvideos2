package com.client.xvideos.common.gallery

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.client.xvideos.common.rotation.RotationLockKeeper

internal class GalleryPermissionActivity : ComponentActivity() {
    private val requestPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        IntentCompat.getParcelableExtra(intent, RESULT, ResultReceiver::class.java)
            ?.send(if (granted) Activity.RESULT_OK else Activity.RESULT_CANCELED, null)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requestPermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        RotationLockKeeper.onTopResumedActivityChanged(this, isTopResumedActivity)
    }

    companion object {
        private const val RESULT = "galleryPermissionResult"

        fun withPermission(context: Context, onResult: (Boolean) -> Unit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                onResult(true)
                return
            }
            val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
                override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                    onResult(resultCode == Activity.RESULT_OK)
                }
            }
            try {
                context.startActivity(
                    Intent(context, GalleryPermissionActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(RESULT, receiver),
                )
            } catch (_: android.content.ActivityNotFoundException) {
                onResult(false)
            }
        }
    }
}
