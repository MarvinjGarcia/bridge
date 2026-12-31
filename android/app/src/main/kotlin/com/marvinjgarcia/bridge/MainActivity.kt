package com.marvinjgarcia.bridge

import android.Manifest
import android.app.DownloadManager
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.marvinjgarcia.bridge.ui.Actions
import com.marvinjgarcia.bridge.ui.BridgeTheme
import com.marvinjgarcia.bridge.ui.BridgeUi
import com.marvinjgarcia.bridge.ui.UiState

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The opening of the app begins as the same picture, so the start screen of Android just
        // leaves. With its own fade the symbol would blink between the two.
        splashScreen.setOnExitAnimationListener { it.remove() }
        val controller = bridge
        val version = packageManager.getPackageInfo(packageName, 0)
        setContent {
            val state by controller.state.collectAsStateWithLifecycle()
            val ringing by controller.ringer.ringing.collectAsStateWithLifecycle()
            val transfers by controller.files.transfers.collectAsStateWithLifecycle()
            val codes by controller.codes.state.collectAsStateWithLifecycle()
            val music by controller.music.state.collectAsStateWithLifecycle()
            val playing by controller.music.shown.collectAsStateWithLifecycle()
            val relay by controller.relay.state.collectAsStateWithLifecycle()

            var canNotify by remember { mutableStateOf(Notifications.canNotify(this)) }
            var tile by remember { mutableStateOf(tileState()) }
            LifecycleResumeEffect(Unit) {
                tile = tileState()
                canNotify = Notifications.canNotify(this@MainActivity)
                controller.codes.refresh()
                controller.music.refresh()
                controller.relay.refresh()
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

            val actions = remember {
                Actions(
                    scan = {
                        scan.launch(
                            ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setPrompt(getString(R.string.scan_prompt))
                                .setBeepEnabled(false)
                                .setOrientationLocked(false)
                        )
                    },
                    unpair = controller::unpair,
                    sendFiles = { choose.launch(arrayOf("*/*")) },
                    sendCopied = controller.clips::sendCopied,
                    addTile = {
                        if (Build.VERSION.SDK_INT >= 33) ClipTile.offer(this) { tile = tileState() }
                    },
                    setCodes = { on ->
                        if (on) controller.codes.turnOn { link.launch(IntentSenderRequest.Builder(it).build()) }
                        else controller.codes.turnOff()
                    },
                    setMusic = { on -> if (on) controller.music.turnOn() else controller.music.turnOff() },
                    setRelay = { on -> if (on) controller.relay.turnOn() else controller.relay.turnOff() },
                    chooseApp = controller.relay::choose,
                    installedApps = controller.relay::installed,
                    appPicture = controller.relay::picture,
                    allowAccess = controller.access::ask,
                    appInfo = controller.access::openAppInfo,
                    allowNotifications = {
                        startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                        )
                    },
                    cancel = { controller.files.cancel(it.id) },
                    dismiss = { controller.files.dismiss(it.id) },
                    open = { open(it.viewIntent(this)) },
                    openDownloads = { open(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) },
                    stopRinging = controller.ringer::stop,
                )
            }

            BridgeTheme {
                BridgeUi(
                    UiState(
                        bridge = state,
                        ringing = ringing,
                        transfers = transfers,
                        codes = codes,
                        music = music,
                        playing = playing,
                        relay = relay,
                        canNotify = canNotify,
                        fromFile = controller.access.fromFile,
                        tile = tile,
                        versionName = version.versionName.orEmpty(),
                        versionCode = version.longVersionCode,
                    ),
                    actions,
                    controller.traffic,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        BridgeService.start(this)
        // Whoever opens the app wants the Mac now, wherever the phone thinks it is.
        Wakeups.retryNow(this)
    }

    private fun tileState() = when {
        ClipTile.isAdded(this) -> UiState.Tile.ADDED
        Build.VERSION.SDK_INT >= 33 -> UiState.Tile.CAN_ADD
        else -> UiState.Tile.BY_HAND
    }

    private fun open(intent: Intent) = try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        toast(R.string.nothing_opens_it)
    }
}
