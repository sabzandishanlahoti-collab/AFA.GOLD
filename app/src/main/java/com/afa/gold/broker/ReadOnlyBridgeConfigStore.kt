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
import org.json.JSONObject

/** Encrypted local configuration for read-only HTTPS quotes; never stores broker credentials. */
data class ReadOnlyBridgeConfig(val endpoint: String, val token: String, val symbol: String = "XAUUSD") {
    init {
        require(endpoint.trim().isNotEmpty())
        require(token.length in 24..256 && token.matches(Regex("[A-Za-z0-9._~-]+")))
        require(symbol.isNotBlank() && symbol.length <= 32)
        val parsed = runCatching { java.net.URL(endpoint) }.getOrNull()
        require(parsed != null && parsed.protocol.equals("https", true) && parsed.host.isNotBlank() &&
            parsed.userInfo == null && parsed.query == null && parsed.ref == null) {
            "Bridge URL must be HTTPS without credentials, query or fragment."
        }
    }
}

class ReadOnlyBridgeConfigStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("afa_readonly_bridge_secure", Context.MODE_PRIVATE)

    @Synchronized fun save(config: ReadOnlyBridgeConfig) {
        val plain = JSONObject().put("endpoint", config.endpoint.trim().trimEnd('/'))
            .put("token", config.token).put("symbol", config.symbol.trim()).toString()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val packed = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString(KEY, Base64.encodeToString(packed, Base64.NO_WRAP)).commit()) {
            "Unable to save bridge configuration."
        }
    }

    @Synchronized fun load(): ReadOnlyBridgeConfig? {
        val encoded = prefs.getString(KEY, null) ?: return null
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        require(packed.size > IV_SIZE) { "Saved bridge configuration is damaged." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, packed.copyOfRange(0, IV_SIZE)))
        val json = JSONObject(cipher.doFinal(packed.copyOfRange(IV_SIZE, packed.size)).toString(Charsets.UTF_8))
        return ReadOnlyBridgeConfig(json.getString("endpoint"), json.getString("token"), json.optString("symbol", "XAUUSD"))
    }

    @Synchronized fun clear() { check(prefs.edit().remove(KEY).commit()) { "Unable to clear bridge configuration." } }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return gen.generateKey()
    }
    private companion object { const val ALIAS="afa_readonly_bridge_v1"; const val KEY="config"; const val IV_SIZE=12 }
}
