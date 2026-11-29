package com.afa.gold.broker

/**
 * Customer-facing AFA activation code.
 * Endpoint, broker routing, account mapping and secrets stay server-side.
 */
data class BrokerConnectionProfile(val activationCode: String) {
    companion object {
        fun parse(pasted: String): BrokerConnectionProfile {
            val normalized = pasted.trim().uppercase()
            require(normalized.matches(Regex("AFA1-[A-Z0-9]{5}(?:-[A-Z0-9]{5}){3}"))) {
                "کد فعال‌سازی AFA معتبر نیست."
            }
            return BrokerConnectionProfile(normalized)
        }
    }

    fun safeDescription(): String = "AFA ACCOUNT CODE • STORED SECURELY"
}
