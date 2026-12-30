package com.marvinjgarcia.bridge

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.marvinjgarcia.bridge.core.PhoneIdentity
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec

/** The key of this phone. Android creates it, keeps it and never lets it out. */
object PhoneIdentityStore {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "phone"

    @Synchronized
    fun get(): PhoneIdentity {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        if (!store.containsAlias(ALIAS)) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).run {
                // TLS hashes the message itself before signing, so it also needs DIGEST_NONE.
                initialize(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
                        .build()
                )
                generateKeyPair()
            }
        }
        return PhoneIdentity(
            store.getKey(ALIAS, null) as PrivateKey,
            store.getCertificate(ALIAS) as X509Certificate,
        )
    }
}
