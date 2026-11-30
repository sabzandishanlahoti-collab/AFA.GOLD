package com.afa.gold.core

import java.math.BigDecimal
import com.afa.gold.broker.Quote

enum class PaperSignalExecutionRejection {
    SIGNAL_NOT_APPROVED, MISSING_CANDIDATE, ENGINE_NOT_CONFIGURED,
    INVALID_VOLUME, STALE_OR_INVALID_QUOTE, WRONG_SYMBOL,
    ENTRY_PRICE_CHANGED, SIGNAL_EXPIRED, DUPLICATE_SIGNAL, ENGINE_REJECTED
}
data class PaperSignalExecutionResult(
    val accepted: Boolean,
    val positionId: String? = null,
    val rejection: PaperSignalExecutionRejection? = null,
    val snapshot: PaperTradingSnapshot
)

/** Explicitly enabled automatic PAPER execution; never routes orders to a broker. */
class PaperSignalExecutor {
    @Synchronized
    fun execute(
        evaluation: SignalEvaluation,
        engine: PaperTradingEngine,
        volume: BigDecimal,
        quote: PositionMarketQuote,
        quoteTimestampMillis: Long,
        nowMillis: Long
    ): PaperSignalExecutionResult {
        fun reject(reason: PaperSignalExecutionRejection) =
            PaperSignalExecutionResult(false, rejection = reason, snapshot = engine.snapshot())
        if (!evaluation.accepted) return reject(PaperSignalExecutionRejection.SIGNAL_NOT_APPROVED)
        val candidate = evaluation.candidate ?: return reject(PaperSignalExecutionRejection.MISSING_CANDIDATE)
        val spec = engine.instrumentSpec ?: return reject(PaperSignalExecutionRejection.ENGINE_NOT_CONFIGURED)
        if (DecisionCore().evaluate(evaluation.engineReports) != Decision.APPROVED_FOR_RISK_CHECK) {
            return reject(PaperSignalExecutionRejection.SIGNAL_NOT_APPROVED)
        }
        if (!spec.acceptsVolume(volume)) return reject(PaperSignalExecutionRejection.INVALID_VOLUME)
        if (quoteTimestampMillis <= 0L || nowMillis < quoteTimestampMillis ||
            nowMillis - quoteTimestampMillis > MAX_QUOTE_AGE_MILLIS ||
            quote.bid <= BigDecimal.ZERO || quote.ask < quote.bid
        ) return reject(PaperSignalExecutionRejection.STALE_OR_INVALID_QUOTE)
        if (!candidate.symbol.equals(spec.symbol, ignoreCase = true)) return reject(PaperSignalExecutionRejection.WRONG_SYMBOL)
        if (nowMillis < candidate.createdAtMillis || nowMillis >= candidate.expiresAtMillis) {
            return reject(PaperSignalExecutionRejection.SIGNAL_EXPIRED)
        }
        val signalRecheck = SignalGate().evaluate(
            reports = evaluation.engineReports,
            candidate = candidate,
            quote = Quote(
                symbol = candidate.symbol,
                bid = quote.bid.toDouble(),
                ask = quote.ask.toDouble(),
                timestampMillis = quoteTimestampMillis
            ),
            expectedSymbol = spec.symbol,
            nowMillis = nowMillis
        )
        if (!signalRecheck.accepted) {
            return reject(
                if (signalRecheck.rejection == SignalRejection.SIGNAL_EXPIRED) PaperSignalExecutionRejection.SIGNAL_EXPIRED
                else PaperSignalExecutionRejection.ENTRY_PRICE_CHANGED
            )
        }
        val executablePrice = if (candidate.side == PositionSide.LONG) quote.ask else quote.bid
        if (candidate.entryPrice.compareTo(executablePrice) != 0) return reject(PaperSignalExecutionRejection.ENTRY_PRICE_CHANGED)
        val id = "AUTO-${candidate.createdAtMillis}-${candidate.side.name}-${candidate.symbol.uppercase()}"
            .replace(Regex("[^A-Z0-9_-]"), "_")
        val ledger = engine.snapshot()
        // A signal is single-use even after its position has been closed. Checking only
        // open positions allowed a still-valid signal to reopen after SL/TP or manual close.
        val alreadyExecuted = ledger.book.positions.any { it.id == id } ||
            ledger.history.all().any { it.dealId == "PAPER-$id-IN" }
        if (alreadyExecuted) return reject(PaperSignalExecutionRejection.DUPLICATE_SIGNAL)
        val opened = engine.open(
            positionId = id, symbol = candidate.symbol, side = candidate.side,
            volume = volume, quote = quote, timestampMillis = nowMillis,
            stopLoss = candidate.stopLoss, takeProfit = candidate.takeProfit
        )
        return if (opened.accepted) PaperSignalExecutionResult(true, id, snapshot = opened.state)
        else PaperSignalExecutionResult(false, rejection = PaperSignalExecutionRejection.ENGINE_REJECTED, snapshot = opened.state)
    }
    private companion object { const val MAX_QUOTE_AGE_MILLIS = 1_500L }
}
