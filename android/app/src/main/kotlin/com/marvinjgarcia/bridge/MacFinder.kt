package com.marvinjgarcia.bridge

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import com.marvinjgarcia.bridge.core.Endpoint
import java.net.Inet4Address
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Finds where the Mac is now, asking the network with Bonjour. */
class MacFinder(context: Context) {
    private val nsd = context.getSystemService(NsdManager::class.java)

    suspend fun find(macId: String, timeout: Duration = 8.seconds): List<Endpoint> =
        withTimeoutOrNull(timeout) { discover(macId)?.let { resolve(it) } }.orEmpty()

    private suspend fun discover(macId: String): NsdServiceInfo? = suspendCancellableCoroutine { found ->
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) {
                // Bonjour adds a number to the name when it is repeated.
                if (service.serviceName.startsWith(macId)) found.finish(service)
            }

            override fun onStartDiscoveryFailed(type: String, error: Int) {
                Log.w(BridgeController.TAG, "Discovery failed: $error")
                found.finish(null)
            }

            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onStopDiscoveryFailed(type: String, error: Int) {}

            private fun CancellableContinuation<NsdServiceInfo?>.finish(service: NsdServiceInfo?) {
                if (isActive) {
                    if (service != null) stop()
                    resume(service)
                }
            }

            fun stop() {
                try {
                    nsd.stopServiceDiscovery(this)
                } catch (_: IllegalArgumentException) {
                    // It had already stopped.
                }
            }
        }
        found.invokeOnCancellation { listener.stop() }
        nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    @Suppress("DEPRECATION") // The replacement needs Android 14, and this one still works.
    private suspend fun resolve(service: NsdServiceInfo): List<Endpoint> = suspendCancellableCoroutine { done ->
        nsd.resolveService(service, object : NsdManager.ResolveListener {
            override fun onServiceResolved(info: NsdServiceInfo) {
                val addresses =
                    if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
                val endpoints = addresses.filterIsInstance<Inet4Address>().mapNotNull { address ->
                    address.hostAddress?.let { Endpoint(it, info.port) }
                }
                if (done.isActive) done.resume(endpoints)
            }

            override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                Log.w(BridgeController.TAG, "Could not resolve the Mac: $error")
                if (done.isActive) done.resume(emptyList())
            }
        })
    }

    private companion object {
        const val SERVICE_TYPE = "_mgbridge._tcp"
    }
}
