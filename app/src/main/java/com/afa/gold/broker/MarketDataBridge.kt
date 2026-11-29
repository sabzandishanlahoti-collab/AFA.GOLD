package com.afa.gold.broker

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Configurable HTTPS-only read-only quote adapter for a companion MT5 bridge.
 * It intentionally exposes quote retrieval only; no order/account APIs.
 */
class ReadOnlyHttpQuoteBridge(
    private val baseUrl: String,
    private val expectedSymbol: String = "XAUUSD",
    private val connectTimeoutMillis: Int = 3_000,
    private val readTimeoutMillis: Int = 3_000,
    private val guard: MarketDataGuard = MarketDataGuard()
) : QuotePollingSource {
    private val validatedBaseUrl: URL

    init {
        val parsed = runCatching { URL(baseUrl) }.getOrNull()
        require(parsed != null && parsed.protocol.equals("https", ignoreCase = true) &&
            parsed.host.isNotBlank() && parsed.userInfo == null && parsed.query == null &&
            parsed.ref == null) { "Bridge URL must be a valid HTTPS URL without credentials, query or fragment." }
        validatedBaseUrl = parsed
        require(connectTimeoutMillis > 0 && readTimeoutMillis > 0)
        require(expectedSymbol.isNotBlank())
    }

    override suspend fun quote(): MarketDataState = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val encodedSymbol = URLEncoder.encode(expectedSymbol, StandardCharsets.UTF_8.name())
            val url = URL(validatedBaseUrl.toExternalForm().trimEnd('/') + "/v1/quote?symbol=" + encodedSymbol)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMillis
                readTimeout = readTimeoutMillis
                setRequestProperty("Accept", "application/json")
            }
            if (connection.responseCode !in 200..299) return@withContext MarketDataState.Disconnected
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            if (!json.optBoolean("connected", false)) return@withContext MarketDataState.Disconnected
            val symbol = json.optString("symbol", "")
            val bid = json.optDouble("bid", Double.NaN)
            val ask = json.optDouble("ask", Double.NaN)
            val timestamp = json.optLong("timestampMillis", 0L)
            val now = System.currentTimeMillis()
            val check = guard.validate(Quote(symbol, bid, ask, timestamp), expectedSymbol, now)
            if (!check.accepted) return@withContext MarketDataState.Rejected(check.rejection)
            MarketDataState.Live(
                symbol, bid, ask,
                check.spread ?: return@withContext MarketDataState.Rejected(QuoteRejection.INVALID_PRICE),
                if (timestamp > now) 0L else now - timestamp, timestamp
            )
        } catch (_: Exception) {
            MarketDataState.Disconnected
        } finally {
            connection?.disconnect()
        }
    }
}
