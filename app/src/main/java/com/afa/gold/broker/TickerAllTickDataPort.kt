package com.afa.gold.broker

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Read-only broker tick stream from TickerAll. Order routing is deliberately separate. */
class TickerAllTickDataPort(
    private val apiKey: String,
    private val accountId: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
) : TickDataPort {
    init {
        require(apiKey.matches(Regex("cf_api_[A-Za-z0-9._~-]{16,220}"))) { "TickerAll API key format is invalid." }
        require(accountId.matches(Regex("acc_[A-Za-z0-9_-]{6,80}"))) { "TickerAll account ID format is invalid." }
    }

    override suspend fun subscribe(symbol: String, onTick: (MarketTick) -> Unit) {
        require(symbol.isNotBlank() && symbol.length <= 32)
        val ticks = Channel<MarketTick>(Channel.BUFFERED)
        var retryDelay = 500L
        var socket: WebSocket? = null
        try {
            while (currentCoroutineContext().isActive) {
                val disconnected = CompletableDeferred<Unit>()
                val request = Request.Builder()
                    .url("wss://api.tickerall.com/v1/stream")
                    .header("Authorization", "Bearer $apiKey")
                    .build()
                socket = client.newWebSocket(request, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        val channel = JSONObject()
                            .put("kind", "ticks")
                            .put("accountId", accountId)
                            .put("symbols", JSONArray().put(symbol))
                        val message = JSONObject()
                            .put("type", "subscribe")
                            .put("channels", JSONArray().put(channel))
                            .put("correlationId", "afa-" + UUID.randomUUID().toString())
                        if (!webSocket.send(message.toString())) webSocket.close(1001, "subscribe send failed")
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        runCatching { parseTickerAllTick(text, symbol, accountId) }
                            .getOrNull()?.let { ticks.trySend(it) }
                        val type = runCatching { JSONObject(text).optString("type") }.getOrNull()
                        if (type == "error") webSocket.close(1008, "stream rejected")
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        disconnected.complete(Unit)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        disconnected.complete(Unit)
                    }
                })

                while (currentCoroutineContext().isActive && !disconnected.isCompleted) {
                    val tick = withTimeoutOrNull(500L) { ticks.receive() }
                    if (tick != null) {
                        onTick(tick)
                        retryDelay = 500L
                    }
                }
                socket?.close(1000, "reconnect")
                socket = null
                if (currentCoroutineContext().isActive) {
                    delay(retryDelay)
                    retryDelay = (retryDelay * 2L).coerceAtMost(10_000L)
                }
            }
        } finally {
            socket?.cancel()
            ticks.close()
        }
    }
}

/** Strict parser shared with unit tests. Stale snapshots are not promoted to live ticks. */
internal fun parseTickerAllTick(raw: String, expectedSymbol: String, expectedAccountId: String): MarketTick? {
    val json = JSONObject(raw)
    if (json.optString("type") != "tick" || json.optString("accountId") != expectedAccountId) return null
    val symbol = json.optString("symbol")
    if (!symbol.equals(expectedSymbol, ignoreCase = true) || json.optBoolean("stale", false)) return null
    val bid = json.optDouble("bid", Double.NaN)
    val ask = json.optDouble("ask", Double.NaN)
    if (!bid.isFinite() || bid <= 0.0 || !ask.isFinite() || ask < bid) return null
    val timestamp = runCatching { Instant.parse(json.getString("timestamp")).toEpochMilli() }.getOrNull() ?: return null
    if (timestamp <= 0L) return null
    // TickerAll's documented tick frame has no traded-volume field; do not invent one.
    return MarketTick(symbol, timestamp, bid, 0.0, TickPriceBasis.BID, ask)
}
