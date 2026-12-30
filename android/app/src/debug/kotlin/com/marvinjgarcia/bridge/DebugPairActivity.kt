package com.marvinjgarcia.bridge

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Pairs without the camera:
 *
 *     adb shell "am start -n com.marvinjgarcia.bridge/.DebugPairActivity --es code '<code>'"
 */
class DebugPairActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra("code")?.let(bridge::pair)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
