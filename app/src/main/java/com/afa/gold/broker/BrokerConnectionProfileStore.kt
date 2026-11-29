package com.afa.gold.broker

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-GCM encrypted profile storage backed by Android Keystore. */
class BrokerConnectionProfileStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "afa_broker_connection_secure", Context.MODE_PRIVATE
    )

    @Synchronized
    fun save(profile: BrokerConnectionProfile) {
        val plain = listOf(profile.endpoint, profile.accessToken, profile.symbol)
            .joinToString("\n").toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plain)
        val packed = cipher.iv + encrypted
        check(preferences.edit().putString(KEY_PROFILE, Base64.encodeToString(packed, Base64.NO_WRAP)).commit()) {
            "Unable to save broker profile."
        }
    }

    @Synchronized
    fun load(): BrokerConnectionProfile? {
        val encoded = preferences.getString(KEY_PROFILE, null) ?: return null
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        require(packed.size > IV_BYTES) { "Stored broker profile is damaged." }
        val iv = packed.copyOfRange(0, IV_BYTES)
        val encrypted = packed.copyOfRange(IV_BYTES, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        val values = cipher.doFinal(encrypted).toString(Charsets.UTF_8).split('\n')
        require(values.size == 3) { "Stored broker profile is invalid." }
        return BrokerConnectionProfile.parse(
            "AFA-MT5|1|${values[0]}|${values[1]}|${values[2]}"
        )
    }

    @Synchronized
    fun clear() {
        preferences.edit().remove(KEY_PROFILE).commit()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "afa_mt5_bridge_profile_v1"
        const val KEY_PROFILE = "encrypted_profile"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val IV_BYTES = 12
    }
}
