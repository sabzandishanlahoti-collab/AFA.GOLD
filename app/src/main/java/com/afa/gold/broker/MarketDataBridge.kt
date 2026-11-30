package com.afa.gold.broker

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import javax.net.ssl.SSLException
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
        require(bearerToken.length in 24..256 && bearerToken.matches(Regex("[A-Za-z0-9._~-]+"))) {
            "Bridge token must be 24-256 URL-safe characters."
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
                // Preserve a useful, non-secret diagnostic instead of collapsing every
                // bridge response into a generic DISCONNECTED state.
                connection.errorStream?.close()
                val reason = if (status == 401 || status == 403) {
                    QuoteRejection.BRIDGE_UNAUTHORIZED
                } else {
                    QuoteRejection.BRIDGE_HTTP_ERROR
                }
                return@withContext MarketDataState.Rejected(reason)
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
        } catch (_: SSLException) {
            MarketDataState.Rejected(QuoteRejection.BRIDGE_TLS_ERROR)
        } catch (_: UnknownHostException) {
            MarketDataState.Rejected(QuoteRejection.BRIDGE_UNREACHABLE)
        } catch (_: ConnectException) {
            MarketDataState.Rejected(QuoteRejection.BRIDGE_UNREACHABLE)
        } catch (_: SocketTimeoutException) {
            MarketDataState.Rejected(QuoteRejection.BRIDGE_UNREACHABLE)
        } catch (_: IOException) {
            MarketDataState.Rejected(QuoteRejection.BRIDGE_UNREACHABLE)
        } catch (_: Exception) {
            MarketDataState.Rejected(QuoteRejection.BRIDGE_INVALID_RESPONSE)
        } finally {
            connection?.disconnect()
        }
    }
}
