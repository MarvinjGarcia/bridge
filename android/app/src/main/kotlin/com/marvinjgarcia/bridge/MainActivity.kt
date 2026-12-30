package com.marvinjgarcia.bridge

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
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

            val transfers by controller.files.transfers.collectAsStateWithLifecycle()
            val codes by controller.codes.state.collectAsStateWithLifecycle()
            val music by controller.music.state.collectAsStateWithLifecycle()

            var canNotify by remember { mutableStateOf(Notifications.canNotify(this)) }
            var canOfferTile by remember { mutableStateOf(ClipTile.canBeOffered(this)) }
            LifecycleResumeEffect(Unit) {
                canOfferTile = ClipTile.canBeOffered(this@MainActivity)
                canNotify = Notifications.canNotify(this@MainActivity)
                controller.codes.refresh()
                controller.music.refresh()
                onPauseOrDispose {}
            }
            val askToNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                canNotify = it
            }
            val scan = rememberLauncherForActivityResult(ScanContract()) { result ->
                result.contents?.let(controller::pair)
            }
            val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files ->
                if (files.isNotEmpty()) SendService.start(this, files)
            }
            // The answer arrives through the companion device manager.
            val link = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {}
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
                    transfers = transfers,
                    codes = codes,
                    music = music,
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
                    onSend = { choose.launch(arrayOf("*/*")) },
                    onSendCopied = controller.clips::sendCopied,
                    onAddTile = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            ClipTile.offer(this) { canOfferTile = ClipTile.canBeOffered(this) }
                        }
                    }.takeIf { canOfferTile },
                    onCodes = { on ->
                        if (on) controller.codes.turnOn { link.launch(IntentSenderRequest.Builder(it).build()) }
                        else controller.codes.turnOff()
                    },
                    onMusic = { on -> if (on) controller.music.turnOn() else controller.music.turnOff() },
                    onAllowAccess = controller.access::ask,
                    onCancel = { controller.files.cancel(it.id) },
                    onDismiss = { controller.files.dismiss(it.id) },
                    onOpen = {
                        try {
                            startActivity(it.viewIntent(this))
                        } catch (_: ActivityNotFoundException) {
                            toast(R.string.nothing_opens_it)
                        }
                    },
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
