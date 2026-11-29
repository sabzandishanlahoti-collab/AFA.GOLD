package com.afa.gold.core

/**
 * Conservative readiness assessment for the paper engine.
 * "Standby" is not execution permission: a validated configuration and a fresh
 * quote are still required before an order can be accepted.
 */
data class PaperEngineStandby(
    val engineInitialized: Boolean,
    val instrumentConfigured: Boolean,
    val quoteFresh: Boolean,
    val accountRecovered: Boolean
) {
    val readyForPaperOrders: Boolean
        get() = engineInitialized && instrumentConfigured && quoteFresh && accountRecovered

    val missingRequirements: List<String>
        get() = buildList {
            if (!engineInitialized) add("Engine not initialized")
            if (!instrumentConfigured) add("Instrument metadata not configured")
            if (!quoteFresh) add("Fresh verified quote unavailable")
            if (!accountRecovered) add("Account recovery not confirmed")
        }

    companion object {
        fun assess(
            engineInitialized: Boolean,
            instrumentSpec: PaperInstrumentSpec?,
            quoteTimestampMillis: Long?,
            nowMillis: Long,
            accountRecovered: Boolean,
            maxQuoteAgeMillis: Long = 5_000L
        ): PaperEngineStandby {
            require(nowMillis >= 0)
            require(maxQuoteAgeMillis >= 0)
            val quoteFresh = quoteTimestampMillis?.let { stamp ->
                stamp >= 0 && stamp <= nowMillis && nowMillis - stamp <= maxQuoteAgeMillis
            } ?: false
            return PaperEngineStandby(
                engineInitialized = engineInitialized,
                instrumentConfigured = instrumentSpec != null,
                quoteFresh = quoteFresh,
                accountRecovered = accountRecovered
            )
        }
    }
}
