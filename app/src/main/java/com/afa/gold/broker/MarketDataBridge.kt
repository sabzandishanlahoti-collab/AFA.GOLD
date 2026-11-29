package com.afa.gold.broker

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * HTTPS-only read-only quote adapter for the companion MT5 bridge.
 * Bearer token is supplied by the caller; never logged or persisted here.
 */
class ReadOnlyHttpQuoteBridge(
    private val baseUrl: String,
    private val bearerToken: String,
    private val expectedSymbol: String = "XAUUSD",
    private val connectTimeoutMillis: Int = 3_000,
    private val readTimeoutMillis: Int = 3_000,
    private val guard: MarketDataGuard = MarketDataGuard()
) : QuotePollingSource {
    private val validatedBaseUrl: URL
    private companion object { const val MAX_RESPONSE_CHARS = 8_192 }

    init {
        val parsed = runCatching { URL(baseUrl) }.getOrNull()
        require(parsed != null && parsed.protocol.equals("https", ignoreCase = true) &&
            parsed.host.isNotBlank() && parsed.userInfo == null && parsed.query == null &&
            parsed.ref == null) { "Bridge URL must be a valid HTTPS URL without credentials, query or fragment." }
        validatedBaseUrl = parsed
        require(connectTimeoutMillis > 0 && readTimeoutMillis > 0)
        require(expectedSymbol.isNotBlank() && expectedSymbol.length <= 32)
        require(bearerToken.length >= 24 && !bearerToken.any { it.isWhitespace() }) {
            "Bridge token must be at least 24 characters and contain no whitespace."
        }
    }

    override suspend fun quote(): MarketDataState = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            currentCoroutineContext().ensureActive()
            val encodedSymbol = URLEncoder.encode(expectedSymbol, StandardCharsets.UTF_8.name())
            val url = URL(validatedBaseUrl.toExternalForm().trimEnd('/') + "/v1/quote?symbol=" + encodedSymbol)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMillis
                readTimeout = readTimeoutMillis
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer " + bearerToken)
                setRequestProperty("Cache-Control", "no-store")
                setRequestProperty("Pragma", "no-cache")
            }

            val status = connection.responseCode
            currentCoroutineContext().ensureActive()
            if (status !in 200..299) {
                // Drain/close the error stream too; disconnect alone is not a reliable
                // substitute for releasing a response body on every HttpURLConnection.
                connection.errorStream?.use { stream ->
                    val buffer = ByteArray(512)
                    while (stream.read(buffer) >= 0) currentCoroutineContext().ensureActive()
                }
                return@withContext MarketDataState.Disconnected
            }

            val body = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                val bounded = StringBuilder()
                val buffer = CharArray(1024)
                var total = 0
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = reader.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_RESPONSE_CHARS) {
                        throw IllegalArgumentException("Bridge response too large.")
                    }
                    bounded.append(buffer, 0, count)
                }
                bounded.toString()
            }

            currentCoroutineContext().ensureActive()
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
        } catch (cancelled: CancellationException) {
            // Never turn lifecycle cancellation into a normal Disconnected result.
            throw cancelled
        } catch (_: Exception) {
            MarketDataState.Disconnected
        } finally {
            connection?.disconnect()
        }
    }
}
