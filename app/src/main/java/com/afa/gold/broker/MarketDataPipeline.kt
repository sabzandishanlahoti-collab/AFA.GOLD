package com.afa.gold.broker

/**
 * Converts an optional broker quote into an honest UI state.
 * No prices are invented: a live state is emitted only after MarketDataGuard accepts the quote.
 */
sealed interface MarketDataState {
    data object Disconnected : MarketDataState

    data class Rejected(
        val reason: QuoteRejection
    ) : MarketDataState

    data class Live(
        val symbol: String,
        val bid: Double,
        val ask: Double,
        val spread: Double,
        val ageMillis: Long,
        val timestampMillis: Long = 0L
    ) : MarketDataState
}

class MarketDataPipeline(
    private val guard: MarketDataGuard = MarketDataGuard(),
    private val expectedSymbol: String = "XAUUSD"
) {
    /**
     * Revalidates a previously accepted quote against the current clock.
     * A frozen StateFlow value must not keep displaying LIVE after its quote expires.
     */
    fun refresh(state: MarketDataState, nowMillis: Long): MarketDataState {
        if (state !is MarketDataState.Live) return state
        val quote = Quote(
            symbol = state.symbol,
            bid = state.bid,
            ask = state.ask,
            timestampMillis = state.timestampMillis
        )
        val check = guard.validate(quote, expectedSymbol, nowMillis)
        if (!check.accepted) return MarketDataState.Rejected(check.rejection)
        return state.copy(
            spread = check.spread ?: return MarketDataState.Rejected(QuoteRejection.INVALID_PRICE),
            ageMillis = if (quote.timestampMillis > nowMillis) 0L else nowMillis - quote.timestampMillis
        )
    }

    /** Selects a fresh primary feed, falling back to a fresh secondary feed when needed. */
    fun selectFresh(primary: MarketDataState?, secondary: MarketDataState?, fallback: MarketDataState, nowMillis: Long): MarketDataState {
        val checkedPrimary = primary?.let { refresh(it, nowMillis) }
        val checkedSecondary = secondary?.let { refresh(it, nowMillis) }
        return when {
            checkedPrimary is MarketDataState.Live -> checkedPrimary
            checkedSecondary is MarketDataState.Live -> checkedSecondary
            checkedSecondary is MarketDataState.Rejected -> checkedSecondary
            checkedPrimary != null -> checkedPrimary
            checkedSecondary != null -> checkedSecondary
            else -> refresh(fallback, nowMillis)
        }
    }

    fun evaluate(quote: Quote?, nowMillis: Long): MarketDataState {
        if (quote == null) return MarketDataState.Disconnected

        val check = guard.validate(
            quote = quote,
            expectedSymbol = expectedSymbol,
            nowMillis = nowMillis
        )
        if (!check.accepted) {
            return MarketDataState.Rejected(check.rejection)
        }

        val age = if (quote.timestampMillis > nowMillis) {
            0L
        } else {
            nowMillis - quote.timestampMillis
        }

        return MarketDataState.Live(
            symbol = quote.symbol,
            bid = quote.bid,
            ask = quote.ask,
            spread = check.spread ?: return MarketDataState.Rejected(QuoteRejection.INVALID_PRICE),
            ageMillis = age,
            timestampMillis = quote.timestampMillis
        )
    }
}
