package com.afa.gold.core

import com.afa.gold.broker.MarketDataGuard
import com.afa.gold.broker.Quote
import java.math.BigDecimal
import java.math.MathContext

/**
 * A strategy-produced candidate. This is data supplied by strategy engines;
 * SignalGate validates it but never invents a direction or price.
 */
data class SignalCandidate(
    val symbol: String,
    val side: PositionSide,
    val entryPrice: BigDecimal,
    val stopLoss: BigDecimal,
    val takeProfit: BigDecimal,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
    val rationale: String
)

enum class SignalRejection {
    NONE,
    NO_CANDIDATE,
    ENGINE_CONSENSUS_FAILED,
    INVALID_MARKET_QUOTE,
    WRONG_SYMBOL,
    INVALID_LEVELS,
    ENTRY_NOT_CURRENT_EXECUTABLE_PRICE,
    INVALID_TIME_WINDOW,
    SIGNAL_EXPIRED,
    STALE_MARKET_DATA,
    INSUFFICIENT_REWARD_TO_RISK
}

data class SignalEvaluation(
    val accepted: Boolean,
    val candidate: SignalCandidate? = null,
    val rejection: SignalRejection = SignalRejection.NONE,
    val rewardToRisk: BigDecimal? = null,
    val engineReports: List<EngineReport> = emptyList()
)

/**
 * Fail-closed signal publication gate.
 * Requires six valid unanimous engine approvals and a fresh verified quote.
 * It validates a strategy candidate; it does not create one or execute orders.
 */
class SignalGate(
    private val marketDataGuard: MarketDataGuard = MarketDataGuard(),
    private val minimumRewardToRisk: BigDecimal = BigDecimal("1.5"),
    private val maximumLifetimeMillis: Long = 60_000L
) {
    init {
        require(minimumRewardToRisk > BigDecimal.ZERO)
        require(maximumLifetimeMillis > 0L)
    }

    fun evaluate(
        reports: List<EngineReport>,
        candidate: SignalCandidate?,
        quote: Quote?,
        expectedSymbol: String = "XAUUSD",
        nowMillis: Long
    ): SignalEvaluation {
        if (candidate == null) return reject(SignalRejection.NO_CANDIDATE, reports)
        if (DecisionCore().evaluate(reports) != Decision.APPROVED_FOR_RISK_CHECK) {
            return reject(SignalRejection.ENGINE_CONSENSUS_FAILED, reports)
        }
        val quoteCheck = marketDataGuard.validate(quote, expectedSymbol, nowMillis)
        if (!quoteCheck.accepted) return reject(SignalRejection.INVALID_MARKET_QUOTE, reports)
        val activeQuote = quote ?: return reject(SignalRejection.INVALID_MARKET_QUOTE, reports)
        if (!candidate.symbol.equals(expectedSymbol, ignoreCase = true) ||
            !activeQuote.symbol.equals(candidate.symbol, ignoreCase = true)
        ) return reject(SignalRejection.WRONG_SYMBOL, reports)
        if (candidate.createdAtMillis <= 0L || candidate.expiresAtMillis <= candidate.createdAtMillis ||
            candidate.expiresAtMillis - candidate.createdAtMillis > maximumLifetimeMillis
        ) return reject(SignalRejection.INVALID_TIME_WINDOW, reports)
        if (nowMillis < candidate.createdAtMillis || nowMillis >= candidate.expiresAtMillis) {
            return reject(SignalRejection.SIGNAL_EXPIRED, reports)
        }
        if (candidate.rationale.isBlank() || candidate.entryPrice <= BigDecimal.ZERO ||
            candidate.stopLoss <= BigDecimal.ZERO || candidate.takeProfit <= BigDecimal.ZERO
        ) return reject(SignalRejection.INVALID_LEVELS, reports)

        val executableEntry = BigDecimal.valueOf(
            if (candidate.side == PositionSide.LONG) activeQuote.ask else activeQuote.bid
        )
        if (candidate.entryPrice.compareTo(executableEntry) != 0) {
            return reject(SignalRejection.ENTRY_NOT_CURRENT_EXECUTABLE_PRICE, reports)
        }

        val risk: BigDecimal
        val reward: BigDecimal
        if (candidate.side == PositionSide.LONG) {
            risk = candidate.entryPrice - candidate.stopLoss
            reward = candidate.takeProfit - candidate.entryPrice
        } else {
            risk = candidate.stopLoss - candidate.entryPrice
            reward = candidate.entryPrice - candidate.takeProfit
        }
        if (risk <= BigDecimal.ZERO || reward <= BigDecimal.ZERO) {
            return reject(SignalRejection.INVALID_LEVELS, reports)
        }
        val ratio = reward.divide(risk, MathContext.DECIMAL64)
        if (ratio < minimumRewardToRisk) {
            return reject(SignalRejection.INSUFFICIENT_REWARD_TO_RISK, reports)
        }
        return SignalEvaluation(true, candidate, SignalRejection.NONE, ratio, reports)
    }

    private fun reject(reason: SignalRejection, reports: List<EngineReport>) =
        SignalEvaluation(false, rejection = reason, engineReports = reports)
}
