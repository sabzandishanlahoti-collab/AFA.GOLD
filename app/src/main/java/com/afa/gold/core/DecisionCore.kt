package com.afa.gold.core

enum class EngineName { FLOW, LIQUIDITY, STRUCTURE, VOLATILITY, SNIPER, RISK }
enum class Decision { WAIT, REVIEW_REQUIRED, APPROVED_FOR_RISK_CHECK }
enum class EngineApproval { PENDING, APPROVE, REJECT }

data class EngineReport(
    val engine: EngineName,
    val summary: String,
    val isValid: Boolean = false,
    val approval: EngineApproval = EngineApproval.PENDING
)

/**
 * Fail-closed engine consensus.
 * Valid reports alone require review; every engine must explicitly APPROVE
 * before the proposal can proceed to the separate risk-authorization gate.
 * This decision never submits an order to a broker.
 */
class DecisionCore {
    fun evaluate(reports: List<EngineReport>): Decision {
        val expected = EngineName.entries.toSet()
        if (reports.size != expected.size) return Decision.WAIT
        if (reports.map { it.engine }.toSet() != expected) return Decision.WAIT
        if (reports.any { !it.isValid || it.summary.isBlank() }) return Decision.WAIT
        if (reports.any { it.approval == EngineApproval.REJECT }) return Decision.WAIT
        if (reports.all { it.approval == EngineApproval.APPROVE }) {
            return Decision.APPROVED_FOR_RISK_CHECK
        }
        return Decision.REVIEW_REQUIRED
    }
}
