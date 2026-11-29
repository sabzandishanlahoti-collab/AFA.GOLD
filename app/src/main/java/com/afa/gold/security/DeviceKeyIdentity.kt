package com.afa.gold.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.MessageDigest

/**
 * Per-installation signing identity. The private key is generated and retained by
 * Android Keystore and is never exported to the app process or sent to the server.
 * The server binds a subscription to the SHA-256 thumbprint of the public key.
 */
class DeviceKeyIdentity(
    private val alias: String = DEFAULT_ALIAS
) {
    fun publicKeyBase64(): String = Base64.encodeToString(publicKey().encoded, Base64.NO_WRAP)

    fun thumbprint(): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKey().encoded)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun signServerChallenge(challenge: ByteArray): String {
        require(challenge.size in MIN_CHALLENGE_BYTES..MAX_CHALLENGE_BYTES) {
            "Server challenge length is invalid."
        }
        val key = keyStore().getKey(alias, null) as? java.security.PrivateKey
            ?: error("Device identity is not initialized.")
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(key)
        signer.update(challenge)
        return Base64.encodeToString(signer.sign(), Base64.NO_WRAP)
    }

    fun ensureCreated() {
        if (keyStore().containsAlias(alias)) return
        val generator = KeyPairGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_EC,
            ANDROID_KEY_STORE
        )
        generator.initialize(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(false)
                .build()
        )
        generator.generateKeyPair()
    }

    private fun publicKey(): java.security.PublicKey {
        ensureCreated()
        return keyStore().getCertificate(alias).publicKey
    }

    private fun keyStore(): KeyStore =
        KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    companion object {
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val DEFAULT_ALIAS = "afa.device.binding.v1"
        private const val MIN_CHALLENGE_BYTES = 32
        private const val MAX_CHALLENGE_BYTES = 256
    }
}
