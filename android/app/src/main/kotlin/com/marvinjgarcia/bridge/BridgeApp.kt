package com.marvinjgarcia.bridge

import android.app.Application
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.annotation.StringRes
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class BridgeApp : Application() {
    lateinit var controller: BridgeController
        private set

    override fun onCreate() {
        super.onCreate()
        controller = BridgeController(this)
        controller.scope.launch {
            controller.state.map { it.mac?.name }.distinctUntilChanged().collect { MacShortcut.update(this@BridgeApp, it) }
        }
    }
}

/** The only [BridgeController], shared by the screen, the service and the receivers. */
val Context.bridge: BridgeController get() = (applicationContext as BridgeApp).controller

/** The paired Mac. If there is none, it says so and opens the app. */
fun Context.requireMac(): PairedMac? {
    bridge.state.value.mac?.let { return it }
    toast(R.string.send_not_paired)
    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    return null
}

fun Context.toast(@StringRes text: Int, vararg values: Any) =
    Toast.makeText(this, getString(text, *values), Toast.LENGTH_SHORT).show()
