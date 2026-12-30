package com.marvinjgarcia.bridge

import android.app.Application
import android.content.Context

class BridgeApp : Application() {
    lateinit var controller: BridgeController
        private set

    override fun onCreate() {
        super.onCreate()
        controller = BridgeController(this)
    }
}

/** The only [BridgeController], shared by the screen, the service and the receivers. */
val Context.bridge: BridgeController get() = (applicationContext as BridgeApp).controller
