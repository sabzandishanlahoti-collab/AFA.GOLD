package com.afa.gold.broker

/**
 * Rejects unusable market quotes before they can be considered by strategy logic.
 * This class does not create trading signals or submit orders.
 */
enum class QuoteRejection {
    NONE,
    WRONG_SYMBOL,
    INVALID_PRICE,
    CROSSED_MARKET,
    INVALID_TIMESTAMP,
    STALE_QUOTE,
    FUTURE_TIMESTAMP,
    BRIDGE_UNREACHABLE,
    BRIDGE_TLS_ERROR,
    BRIDGE_UNAUTHORIZED,
    BRIDGE_HTTP_ERROR,
    BRIDGE_INVALID_RESPONSE
}

data class QuoteCheck(
    val accepted: Boolean,
    val rejection: QuoteRejection,
    val spread: Double? = null
)

class MarketDataGuard(
    private val maxAgeMillis: Long = 5_000L,
    private val futureToleranceMillis: Long = 1_000L
) {
    init {
        require(maxAgeMillis > 0L)
        require(futureToleranceMillis >= 0L)
    }

    fun validate(
        quote: Quote?,
        expectedSymbol: String = "XAUUSD",
        nowMillis: Long
    ): QuoteCheck {
        if (quote == null) return QuoteCheck(false, QuoteRejection.INVALID_PRICE)
        if (!quote.symbol.equals(expectedSymbol, ignoreCase = true)) {
            return QuoteCheck(false, QuoteRejection.WRONG_SYMBOL)
        }
        if (!quote.bid.isFinite() || !quote.ask.isFinite() ||
            quote.bid <= 0.0 || quote.ask <= 0.0
        ) {
            return QuoteCheck(false, QuoteRejection.INVALID_PRICE)
        }
        if (quote.ask < quote.bid) {
            return QuoteCheck(false, QuoteRejection.CROSSED_MARKET)
        }
        if (quote.timestampMillis <= 0L || nowMillis <= 0L) {
            return QuoteCheck(false, QuoteRejection.INVALID_TIMESTAMP)
        }
        if (quote.timestampMillis > nowMillis &&
            quote.timestampMillis - nowMillis > futureToleranceMillis
        ) {
            return QuoteCheck(false, QuoteRejection.FUTURE_TIMESTAMP)
        }
        if (quote.timestampMillis <= nowMillis &&
            nowMillis - quote.timestampMillis > maxAgeMillis
        ) {
            return QuoteCheck(false, QuoteRejection.STALE_QUOTE)
        }
        val spread = quote.ask - quote.bid
        if (!spread.isFinite()) {
            return QuoteCheck(false, QuoteRejection.INVALID_PRICE)
        }
        return QuoteCheck(true, QuoteRejection.NONE, spread)
    }
}
