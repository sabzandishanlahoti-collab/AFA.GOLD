package com.afa.gold.core

import com.afa.gold.broker.MarketDataGuard
import com.afa.gold.broker.Quote
import com.afa.gold.broker.TickCandle
import java.math.BigDecimal
import kotlin.math.abs

/**
 * Deterministic, explainable analysis over verified broker tick candles.
 *
 * LIQUIDITY is deliberately only a spread-cost proxy: ordinary tick candles
 * do not contain order-book depth or resting liquidity.
 * This class analyzes data and validates a candidate; it never places orders.
 */
class MarketSignalAnalyzer(
    private val marketDataGuard: MarketDataGuard = MarketDataGuard(),
    private val signalGate: SignalGate = SignalGate(marketDataGuard)
) {
    fun evaluate(
        candles: List<TickCandle>,
        quote: Quote?,
        nowMillis: Long,
        expectedSymbol: String = "XAUUSD"
    ): SignalEvaluation {
        val sample = candles.takeLast(REQUIRED_CANDLES)
        val quoteCheck = marketDataGuard.validate(quote, expectedSymbol, nowMillis)
        val activeQuote = quote

        if (sample.size < REQUIRED_CANDLES) {
            return waiting("Need $REQUIRED_CANDLES completed broker tick candles; have ${sample.size}")
        }
        if (!validCandles(sample, expectedSymbol)) {
            return waiting("Waiting for a clean, ordered broker tick-candle sample")
        }
        val latest = sample.last()
        if (latest.closeTimeMillis > nowMillis + FUTURE_TOLERANCE_MILLIS ||
            nowMillis - latest.closeTimeMillis > MAX_CANDLE_AGE_MILLIS
        ) {
            return waiting("Latest completed tick candle is stale or future-dated")
        }
        if (!quoteCheck.accepted || activeQuote == null) {
            return waiting("Waiting for a fresh verified $expectedSymbol bid/ask quote")
        }

        val atr = sample.takeLast(ATR_PERIOD).map { it.high - it.low }.average()
        val spread = quoteCheck.spread ?: return waiting("Spread could not be validated")
        if (!atr.isFinite() || atr <= 0.0) return waiting("Volatility sample is not usable")

        val flowCandles = sample.takeLast(FLOW_PERIOD)
        val signedTicks = flowCandles.sumOf { candle ->
            when {
                candle.close > candle.open -> candle.tickCount.toDouble()
                candle.close < candle.open -> -candle.tickCount.toDouble()
                else -> 0.0
            }
        }
        val totalTicks = flowCandles.sumOf { it.tickCount.toDouble() }
        val flowRatio = if (totalTicks > 0.0) signedTicks / totalTicks else 0.0
        val flowSide = when {
            flowRatio >= FLOW_THRESHOLD -> PositionSide.LONG
            flowRatio <= -FLOW_THRESHOLD -> PositionSide.SHORT
            else -> null
        }
        val flowReport = if (flowSide != null) {
            approved(EngineName.FLOW, "Directional tick-count imbalance ${format(flowRatio * 100.0)}%")
        } else {
            rejected(EngineName.FLOW, "No directional tick-count imbalance; measured ${format(flowRatio * 100.0)}%")
        }

        val previous = sample.dropLast(1).takeLast(STRUCTURE_LOOKBACK)
        val priorHigh = previous.maxOf { it.high }
        val priorLow = previous.minOf { it.low }
        val structureSide = when {
            latest.close > priorHigh -> PositionSide.LONG
            latest.close < priorLow -> PositionSide.SHORT
            else -> null
        }
        val structureReport = if (structureSide != null) {
            approved(
                EngineName.STRUCTURE,
                "Completed candle broke the prior ${STRUCTURE_LOOKBACK}-bar range"
            )
        } else {
            rejected(EngineName.STRUCTURE, "No confirmed close outside the prior ${STRUCTURE_LOOKBACK}-bar range")
        }

        // A spread-cost proxy only; no order-book depth is available in this data model.
        val spreadRatio = spread / atr
        val liquidityOk = spreadRatio.isFinite() && spreadRatio <= MAX_SPREAD_TO_ATR
        val liquidityReport = if (liquidityOk) {
            approved(EngineName.LIQUIDITY, "Spread-cost proxy ${format(spreadRatio * 100.0)}% of average range")
        } else {
            rejected(EngineName.LIQUIDITY, "Spread-cost proxy too high: ${format(spreadRatio * 100.0)}% of average range")
        }

        val latestRange = latest.high - latest.low
        val volatilityOk = latestRange <= atr * MAX_CANDLE_RANGE_TO_ATR &&
            spread <= atr * MAX_SPREAD_TO_ATR
        val volatilityReport = if (volatilityOk) {
            approved(EngineName.VOLATILITY, "Average range ${format(atr)}; latest range ${format(latestRange)}")
        } else {
            rejected(EngineName.VOLATILITY, "Range expansion or spread exceeds volatility limits")
        }

        val quoteAge = if (activeQuote.timestampMillis > nowMillis) 0L
            else nowMillis - activeQuote.timestampMillis
        val sniperOk = quoteAge <= MAX_ENTRY_QUOTE_AGE_MILLIS &&
            spread <= atr * MAX_SPREAD_TO_ATR
        val sniperReport = if (sniperOk) {
            approved(EngineName.SNIPER, "Entry quote age ${quoteAge}ms; spread within execution filter")
        } else {
            rejected(EngineName.SNIPER, "Quote too old or spread too wide for entry timing")
        }

        val proposedSide = structureSide ?: flowSide
        val entry = proposedSide?.let {
            if (it == PositionSide.LONG) activeQuote.ask else activeQuote.bid
        }
        val recentForStop = sample.takeLast(STOP_LOOKBACK)
        val stop = when (proposedSide) {
            PositionSide.LONG -> recentForStop.minOf { it.low }
            PositionSide.SHORT -> recentForStop.maxOf { it.high }
            null -> null
        }
        val riskDistance = if (entry != null && stop != null) {
            if (proposedSide == PositionSide.LONG) entry - stop else stop - entry
        } else null
        val riskOk = proposedSide != null &&
            structureSide == proposedSide &&
            flowSide == proposedSide &&
            riskDistance != null &&
            riskDistance.isFinite() &&
            riskDistance > spread * MIN_RISK_TO_SPREAD &&
            riskDistance <= atr * MAX_STOP_TO_ATR
        val riskReport = if (riskOk) {
            approved(EngineName.RISK, "Stop distance ${format(riskDistance!!)}; target planned at 2R")
        } else {
            rejected(EngineName.RISK, "Direction disagreement or stop distance outside risk limits")
        }

        val reports = listOf(
            flowReport,
            liquidityReport,
            structureReport,
            volatilityReport,
            sniperReport,
            riskReport
        )
        val candidate = if (proposedSide != null && entry != null && stop != null &&
            riskDistance != null && riskDistance > 0.0
        ) {
            val entryDecimal = BigDecimal.valueOf(entry)
            val stopDecimal = BigDecimal.valueOf(stop)
            val riskDecimal = if (proposedSide == PositionSide.LONG) {
                entryDecimal.subtract(stopDecimal)
            } else {
                stopDecimal.subtract(entryDecimal)
            }
            val rewardDecimal = riskDecimal.multiply(BigDecimal.valueOf(TARGET_R_MULTIPLE))
            val targetDecimal = if (proposedSide == PositionSide.LONG) {
                entryDecimal.add(rewardDecimal)
            } else {
                entryDecimal.subtract(rewardDecimal)
            }
            if (targetDecimal > BigDecimal.ZERO) {
                SignalCandidate(
                    symbol = expectedSymbol,
                    side = proposedSide,
                    entryPrice = entryDecimal,
                    stopLoss = stopDecimal,
                    takeProfit = targetDecimal,
                    createdAtMillis = nowMillis,
                    expiresAtMillis = nowMillis + SIGNAL_LIFETIME_MILLIS,
                    rationale = "Tick-flow and range-break analysis; six-engine consensus required"
                )
            } else null
        } else null

        return signalGate.evaluate(
            reports = reports,
            candidate = candidate,
            quote = activeQuote,
            expectedSymbol = expectedSymbol,
            nowMillis = nowMillis
        )
    }

    /**
     * Rechecks an already-created signal as time passes without creating a fresh
     * candidate from unchanged market data. This prevents a stale signal from
     * receiving a renewed lifetime on every UI refresh.
     */
    fun revalidate(
        evaluation: SignalEvaluation,
        quote: Quote?,
        latestCandleCloseTimeMillis: Long?,
        nowMillis: Long,
        expectedSymbol: String = "XAUUSD"
    ): SignalEvaluation {
        val candleAge = latestCandleCloseTimeMillis?.let { nowMillis - it }
        if (latestCandleCloseTimeMillis == null ||
            candleAge == null ||
            candleAge < -FUTURE_TOLERANCE_MILLIS ||
            candleAge > MAX_CANDLE_AGE_MILLIS
        ) {
            return waitingForFreshData("Waiting for a fresh completed broker tick candle")
        }

        val quoteCheck = marketDataGuard.validate(quote, expectedSymbol, nowMillis)
        if (!quoteCheck.accepted) {
            return waitingForFreshData("Waiting for a fresh verified $expectedSymbol bid/ask quote")
        }

        val candidate = evaluation.candidate ?: return evaluation
        if (nowMillis >= candidate.expiresAtMillis) {
            return evaluation.copy(accepted = false, rejection = SignalRejection.SIGNAL_EXPIRED)
        }
        return signalGate.evaluate(
            reports = evaluation.engineReports,
            candidate = candidate,
            quote = quote,
            expectedSymbol = expectedSymbol,
            nowMillis = nowMillis
        )
    }

    private fun waitingForFreshData(reason: String): SignalEvaluation {
        val reports = EngineName.entries.map { engine ->
            EngineReport(
                engine = engine,
                summary = reason,
                isValid = false,
                approval = EngineApproval.PENDING
            )
        }
        return SignalEvaluation(
            accepted = false,
            candidate = null,
            rejection = SignalRejection.STALE_MARKET_DATA,
            engineReports = reports
        )
    }

    private fun validCandles(candles: List<TickCandle>, expectedSymbol: String): Boolean {
        var previousCloseTime = 0L
        return candles.all { candle ->
            val valid = candle.symbol.equals(expectedSymbol, ignoreCase = true) &&
                candle.openTimeMillis > 0L &&
                candle.closeTimeMillis >= candle.openTimeMillis &&
                candle.closeTimeMillis >= previousCloseTime &&
                candle.tickCount > 0 &&
                candle.open.isFinite() && candle.high.isFinite() &&
                candle.low.isFinite() && candle.close.isFinite() &&
                candle.tickVolume.isFinite() && candle.tickVolume >= 0.0 &&
                candle.open > 0.0 && candle.high > 0.0 && candle.low > 0.0 && candle.close > 0.0 &&
                candle.high >= maxOf(candle.open, candle.close, candle.low) &&
                candle.low <= minOf(candle.open, candle.close, candle.high)
            if (valid) previousCloseTime = candle.closeTimeMillis
            valid
        }
    }

    private fun waiting(reason: String): SignalEvaluation {
        val reports = EngineName.entries.map { engine ->
            EngineReport(engine, reason, isValid = false, approval = EngineApproval.PENDING)
        }
        return SignalEvaluation(
            accepted = false,
            rejection = SignalRejection.NO_CANDIDATE,
            engineReports = reports
        )
    }

    private fun approved(engine: EngineName, summary: String) =
        EngineReport(engine, summary, isValid = true, approval = EngineApproval.APPROVE)

    private fun rejected(engine: EngineName, summary: String) =
        EngineReport(engine, summary, isValid = true, approval = EngineApproval.REJECT)

    private fun format(value: Double): String = String.format(java.util.Locale.US, "%.3f", value)

    private companion object {
        const val REQUIRED_CANDLES = 20
        const val ATR_PERIOD = 14
        const val FLOW_PERIOD = 5
        const val STRUCTURE_LOOKBACK = 10
        const val STOP_LOOKBACK = 5
        const val FLOW_THRESHOLD = 0.30
        const val MAX_SPREAD_TO_ATR = 0.25
        const val MAX_CANDLE_RANGE_TO_ATR = 2.5
        const val MAX_STOP_TO_ATR = 3.0
        const val MIN_RISK_TO_SPREAD = 2.0
        const val TARGET_R_MULTIPLE = 2.0
        const val MAX_ENTRY_QUOTE_AGE_MILLIS = 1_500L
        const val MAX_CANDLE_AGE_MILLIS = 60_000L
        const val FUTURE_TOLERANCE_MILLIS = 1_000L
        const val SIGNAL_LIFETIME_MILLIS = 15_000L
    }
}
