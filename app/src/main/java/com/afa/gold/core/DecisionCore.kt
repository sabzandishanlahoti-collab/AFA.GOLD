package com.afa.gold.core

enum class EngineName { FLOW, LIQUIDITY, STRUCTURE, VOLATILITY, SNIPER, RISK }
enum class Decision { WAIT, REVIEW_REQUIRED }

data class EngineReport(
    val engine: EngineName,
    val summary: String,
    val isValid: Boolean = false
)

/**
 * Fail-closed gate only. REVIEW_REQUIRED is not a trade signal
 * and must never be interpreted as permission to place an order.
 */
class DecisionCore {
    fun evaluate(reports: List<EngineReport>): Decision {
        val expected = EngineName.entries.toSet()
        if (reports.size != expected.size) return Decision.WAIT
        if (reports.map { it.engine }.toSet() != expected) return Decision.WAIT
        if (reports.any { !it.isValid || it.summary.isBlank() }) return Decision.WAIT
        return Decision.REVIEW_REQUIRED
    }
}
