package com.afa.gold.broker

import java.net.URI

/** Single-paste profile for the AFA MT5 bridge; never contains an MT5 account password. */
data class BrokerConnectionProfile(
    val endpoint: String,
    val accessToken: String,
    val symbol: String
) {
    companion object {
        fun parse(pasted: String): BrokerConnectionProfile {
            val parts = pasted.trim().split('|')
            require(parts.size == 5 && parts[0] == "AFA-MT5" && parts[1] == "1") {
                "Unsupported connection code. Expected AFA-MT5 version 1."
            }
            val endpoint = parts[2].trim()
            val token = parts[3].trim()
            val symbol = parts[4].trim().uppercase()
            val uri = runCatching { URI(endpoint) }.getOrElse {
                throw IllegalArgumentException("Bridge address is invalid.")
            }
            require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
                uri.userInfo == null && uri.fragment == null && uri.query == null
            ) { "Bridge address must be a secure HTTPS base address." }
            require(token.matches(Regex("[A-Za-z0-9._~-]{20,256}"))) {
                "Access token format is invalid."
            }
            require(symbol.matches(Regex("[A-Z0-9._-]{3,24}"))) {
                "Instrument symbol is invalid."
            }
            return BrokerConnectionProfile(endpoint.trimEnd('/'), token, symbol)
        }
    }

    fun safeDescription(): String = "$endpoint • $symbol • TOKEN STORED SECURELY"
}
