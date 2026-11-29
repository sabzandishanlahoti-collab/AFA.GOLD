package com.afa.gold.core

enum class EngineSubmissionStatus {
    ACCEPTED,
    WRONG_CYCLE,
    DUPLICATE_ENGINE,
    CYCLE_SEALED
}

data class EngineBoardSnapshot(
    val cycleId: String,
    val reports: List<EngineReport>,
    val missingEngines: Set<EngineName>,
    val decision: Decision
)

/**
 * Collects one immutable report per engine for a single analysis cycle.
 * A new cycle clears all prior reports. Duplicate submissions are rejected
 * rather than silently replacing an engine's earlier decision.
 */
class EngineApprovalBoard(
    private val decisionCore: DecisionCore = DecisionCore()
) {
    private var activeCycleId: String? = null
    private val usedCycleIds = mutableSetOf<String>()
    private val reports = mutableMapOf<EngineName, EngineReport>()
    private var sealedDecision: Decision? = null

    @Synchronized
    fun beginCycle(cycleId: String): Boolean {
        if (cycleId.isBlank() || !usedCycleIds.add(cycleId)) return false
        activeCycleId = cycleId
        reports.clear()
        sealedDecision = null
        return true
    }

    @Synchronized
    fun submit(cycleId: String, report: EngineReport): EngineSubmissionStatus {
        if (cycleId != activeCycleId) return EngineSubmissionStatus.WRONG_CYCLE
        if (sealedDecision != null) return EngineSubmissionStatus.CYCLE_SEALED
        if (reports.containsKey(report.engine)) return EngineSubmissionStatus.DUPLICATE_ENGINE
        reports[report.engine] = report
        if (reports.size == EngineName.entries.size) {
            sealedDecision = decisionCore.evaluate(EngineName.entries.mapNotNull(reports::get))
        }
        return EngineSubmissionStatus.ACCEPTED
    }

    @Synchronized
    fun snapshot(cycleId: String): EngineBoardSnapshot? {
        if (cycleId != activeCycleId) return null
        val orderedReports = EngineName.entries.mapNotNull(reports::get)
        val missing = EngineName.entries.filterNot(reports::containsKey).toSet()
        return EngineBoardSnapshot(
            cycleId = cycleId,
            reports = orderedReports,
            missingEngines = missing,
            decision = sealedDecision ?: decisionCore.evaluate(orderedReports)
        )
    }
}
