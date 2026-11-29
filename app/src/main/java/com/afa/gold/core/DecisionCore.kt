package com.afa.gold.core

enum class EngineName { FLOW, LIQUIDITY, STRUCTURE, VOLATILITY, SNIPER, RISK }
enum class Decision { WAIT, REVIEW_REQUIRED }

data class EngineReport(
    val engine: EngineName,
    val summary: String,
    val isValid: Boolean = false
)

class DecisionCore {
    fun evaluate(reports: List<EngineReport>): Decision {
        // Foundation phase: no signal aggregation or order action yet.
        // Fail closed until validation, data freshness and risk controls are implemented.
        if (reports.size != EngineName.entries.size) return Decision.WAIT
        if (reports.any { !it.isValid || it.summary.isBlank() }) return Decision.WAIT
        return Decision.REVIEW_REQUIRED
    }
}
