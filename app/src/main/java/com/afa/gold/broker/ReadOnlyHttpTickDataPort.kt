package com.afa.gold.broker

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** Polls the companion read-only MT5 tick endpoint; forwards broker-originated BID ticks only. */
class ReadOnlyHttpTickDataPort(
    private val baseUrl: String,
    private val bearerToken: String,
    private val pollMillis: Long = 500L,
    private val maxTicksPerPoll: Int = 200
) : TickDataPort {
    private val root: URL
    init {
        val u = runCatching { URL(baseUrl) }.getOrNull()
        require(u != null && u.protocol.equals("https", true) && u.host.isNotBlank() &&
            u.userInfo == null && u.query == null && u.ref == null) { "Tick bridge must be HTTPS." }
        require(bearerToken.length in 24..256 && bearerToken.matches(Regex("[A-Za-z0-9._~-]+")))
        require(pollMillis in 250L..5000L && maxTicksPerPoll in 1..500)
        root = u
    }

    override suspend fun subscribe(symbol: String, onTick: (MarketTick) -> Unit) {
        require(symbol.isNotBlank() && symbol.length <= 32)
        var since = System.currentTimeMillis() - 3_000L
        // Only the current cursor millisecond can be replayed by the inclusive MT5 query.
        // Keep all event identities at that millisecond; older rows are behind the cursor.
        val seenAtCursorMillis = HashSet<String>()
        var retryDelay = pollMillis
        while (true) {
            val payload = try {
                fetch(symbol, since).also { json ->
                    require(json.optJSONArray("ticks") != null) { "Tick payload missing." }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Recover from temporary bridge/network outages without ending the stream.
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(5_000L)
                continue
            }
            retryDelay = pollMillis
            val ticks = payload.optJSONArray("ticks") ?: continue
            for (i in 0 until ticks.length()) {
                val item = ticks.optJSONObject(i) ?: continue
                val stamp = item.optLong("timestampMillis", 0L)
                val bid = item.optDouble("bid", Double.NaN)
                val ask = item.optDouble("ask", Double.NaN)
                val last = item.optDouble("last", Double.NaN)
                val volume = item.optDouble("volume", 0.0)
                val now = System.currentTimeMillis()
                if (stamp <= 0L || stamp > now + 1000L || stamp < since) continue
                // MT5's since-time query is inclusive. Advance monotonically and retain
                // every distinct event at the current millisecond, even during bursts.
                if (stamp > since) {
                    since = stamp
                    seenAtCursorMillis.clear()
                }
                val key = "$stamp|$bid|$ask|$last|$volume"
                if (!seenAtCursorMillis.add(key)) continue
                // Also consume unusable event rows so they cannot pin the inclusive cursor.
                if (!bid.isFinite() || bid <= 0.0 || !ask.isFinite() || ask < bid ||
                    !volume.isFinite() || volume < 0.0 || now - stamp > 15_000L) continue
                onTick(MarketTick(symbol, stamp, bid, volume, TickPriceBasis.BID))
            }
            delay(pollMillis)
        }
    }

    private suspend fun fetch(symbol: String, sinceMillis: Long): JSONObject = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val encoded = URLEncoder.encode(symbol, StandardCharsets.UTF_8.name())
            val url = URL(root.toExternalForm().trimEnd('/') + "/v1/ticks?symbol=" + encoded +
                "&sinceMillis=" + sinceMillis + "&limit=" + maxTicksPerPoll)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; instanceFollowRedirects = false
                connectTimeout = 3000; readTimeout = 3000; useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer " + bearerToken)
                setRequestProperty("Cache-Control", "no-store")
            }
            if (connection.responseCode !in 200..299) {
                connection.errorStream?.close()
                throw IllegalStateException("Tick bridge HTTP failure.")
            }
            val body = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            require(body.length <= 128_000) { "Tick response exceeds limit." }
            val json = JSONObject(body)
            require(json.optBoolean("connected", false) && json.optString("symbol").equals(symbol, true)) {
                "Tick bridge rejected request."
            }
            json
        } catch (cancelled: CancellationException) { throw cancelled }
        finally { connection?.disconnect() }
    }
}
