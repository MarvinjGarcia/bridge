package com.marvinjgarcia.bridge

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Advertises a pretend Mac from the phone itself and looks for it. */
@RunWith(AndroidJUnit4::class)
class MacFinderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val advertisement = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(service: NsdServiceInfo) {}
        override fun onRegistrationFailed(service: NsdServiceInfo, error: Int) {}
        override fun onServiceUnregistered(service: NsdServiceInfo) {}
        override fun onUnregistrationFailed(service: NsdServiceInfo, error: Int) {}
    }

    @Before
    fun advertise() = nsd.registerService(
        NsdServiceInfo().apply {
            serviceName = "0123456789abcdef"
            serviceType = "_mgbridge._tcp"
            port = 4242
        },
        NsdManager.PROTOCOL_DNS_SD,
        advertisement,
    )

    @After
    fun stopAdvertising() = nsd.unregisterService(advertisement)

    @Test
    fun findsTheMacAndItsPort() = runBlocking {
        val found = MacFinder(context).find("0123456789abcdef", 10.seconds)
        assertTrue("Found nothing", found.isNotEmpty())
        assertEquals(setOf(4242), found.map { it.port }.toSet())
    }

    @Test
    fun ignoresOtherMacs() = runBlocking {
        assertEquals(emptyList<Any>(), MacFinder(context).find("ffffffffffffffff", 3.seconds))
    }
}
