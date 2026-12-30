package com.marvinjgarcia.bridge

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val controller = bridge
        setContent {
            val state by controller.state.collectAsStateWithLifecycle()
            val ringing by controller.ringer.ringing.collectAsStateWithLifecycle()

            var canNotify by remember { mutableStateOf(Notifications.canNotify(this)) }
            LifecycleResumeEffect(Unit) {
                canNotify = Notifications.canNotify(this@MainActivity)
                onPauseOrDispose {}
            }
            val askToNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                canNotify = it
            }
            val scan = rememberLauncherForActivityResult(ScanContract()) { result ->
                result.contents?.let(controller::pair)
            }
            // The best moment to ask is when there is something to notify about.
            LaunchedEffect(state.mac != null) {
                if (state.mac != null && !canNotify && Build.VERSION.SDK_INT >= 33) {
                    askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            val dark = isSystemInDarkTheme()
            MaterialTheme(if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)) {
                BridgeScreen(
                    state = state,
                    ringing = ringing,
                    canNotify = canNotify,
                    onScan = {
                        scan.launch(
                            ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setPrompt(getString(R.string.scan_prompt))
                                .setBeepEnabled(false)
                                .setOrientationLocked(false)
                        )
                    },
                    onUnpair = controller::unpair,
                    onStopRinging = controller.ringer::stop,
                    onAllowNotifications = {
                        startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                        )
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        BridgeService.start(this)
    }
}
