package io.github.qi1021.signalmap.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

class IdentityManager {
    private val alias = "signal_map_es256"

    fun publicKeyDer(): ByteArray {
        val keyPair = getOrCreateKeyPair()
        return keyPair.public.encoded
    }

    fun publicKeyBase64Url(): String =
        Base64.encodeToString(publicKeyDer(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun sign(data: ByteArray): ByteArray {
        val privateKey = getOrCreateKeyPair().private
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initSign(privateKey)
        signature.update(data)
        return signature.sign()
    }

    fun signBase64Url(data: ByteArray): String =
        Base64.encodeToString(sign(data), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun getOrCreateKeyPair(): KeyPair {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getEntry(alias, null) as? KeyStore.PrivateKeyEntry
        if (existing != null) {
            return KeyPair(existing.certificate.publicKey, existing.privateKey)
        }
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        generator.initialize(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build(),
        )
        return generator.generateKeyPair()
    }

    @Suppress("unused")
    private fun privateKey(): PrivateKey = getOrCreateKeyPair().private
}
