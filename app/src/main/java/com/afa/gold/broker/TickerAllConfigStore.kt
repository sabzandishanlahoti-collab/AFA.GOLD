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

/** Encrypted local credentials for the user's TickerAll demo connection. */
data class TickerAllConfig(val apiKey: String, val accountId: String, val symbol: String = "XAUUSD") {
    init {
        require(apiKey.matches(Regex("cf_api_[A-Za-z0-9._~-]{16,220}"))) { "TickerAll API key format is invalid." }
        require(accountId.matches(Regex("acc_[A-Za-z0-9_-]{6,80}"))) { "TickerAll account ID format is invalid." }
        require(symbol.isNotBlank() && symbol.length <= 32) { "Symbol is invalid." }
    }
}

class TickerAllConfigStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("afa_tickerall_secure", Context.MODE_PRIVATE)

    @Synchronized fun save(config: TickerAllConfig) {
        val plain = JSONObject().put("apiKey", config.apiKey)
            .put("accountId", config.accountId).put("symbol", config.symbol.trim()).toString()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val packed = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString(KEY, Base64.encodeToString(packed, Base64.NO_WRAP)).commit()) {
            "Unable to save TickerAll configuration."
        }
    }

    @Synchronized fun load(): TickerAllConfig? {
        val encoded = prefs.getString(KEY, null) ?: return null
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        require(packed.size > IV_SIZE) { "Saved TickerAll configuration is damaged." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, packed.copyOfRange(0, IV_SIZE)))
        val json = JSONObject(cipher.doFinal(packed.copyOfRange(IV_SIZE, packed.size)).toString(Charsets.UTF_8))
        return TickerAllConfig(json.getString("apiKey"), json.getString("accountId"), json.optString("symbol", "XAUUSD"))
    }

    @Synchronized fun clear() {
        check(prefs.edit().remove(KEY).commit()) { "Unable to clear TickerAll configuration." }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return gen.generateKey()
    }

    private companion object {
        const val ALIAS = "afa_tickerall_v1"
        const val KEY = "config"
        const val IV_SIZE = 12
    }
}
