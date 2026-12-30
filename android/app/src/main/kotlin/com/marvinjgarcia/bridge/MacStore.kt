package com.marvinjgarcia.bridge

import android.content.Context
import androidx.core.content.edit
import com.marvinjgarcia.bridge.core.Endpoint
import com.marvinjgarcia.bridge.core.Fingerprint

data class PairedMac(
    val name: String,
    val fingerprint: Fingerprint,
    /** Where it was the last time, to try there first. */
    val endpoint: Endpoint,
)

class MacStore(context: Context) {
    private val preferences = context.getSharedPreferences("mac", Context.MODE_PRIVATE)

    fun load(): PairedMac? {
        val fingerprint = preferences.getString("fingerprint", null)?.let(Fingerprint::parse) ?: return null
        return PairedMac(
            name = preferences.getString("name", null) ?: return null,
            fingerprint = fingerprint,
            endpoint = Endpoint(
                preferences.getString("address", null) ?: return null,
                preferences.getInt("port", 0),
            ),
        )
    }

    fun save(mac: PairedMac) = preferences.edit {
        putString("name", mac.name)
        putString("fingerprint", mac.fingerprint.toString())
        putString("address", mac.endpoint.address)
        putInt("port", mac.endpoint.port)
    }

    fun clear() = preferences.edit { clear() }
}
