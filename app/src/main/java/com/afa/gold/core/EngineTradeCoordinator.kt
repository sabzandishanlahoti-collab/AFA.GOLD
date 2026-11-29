package com.afa.gold.core

/**
 * Coordinates a complete engine cycle with the final risk and portfolio gate.
 * Only a sealed, unanimous six-engine cycle can reach sized authorization.
 * This class authorizes an intent; it does not place broker orders.
 */
class EngineTradeCoordinator(
    private val approvalBoard: EngineApprovalBoard = EngineApprovalBoard(),
    private val authorizationGate: TradeAuthorizationGate = TradeAuthorizationGate()
) {
    @Synchronized
    fun beginCycle(cycleId: String): Boolean = approvalBoard.beginCycle(cycleId)

    @Synchronized
    fun submitReport(cycleId: String, report: EngineReport): EngineSubmissionStatus =
        approvalBoard.submit(cycleId, report)

    @Synchronized
    fun snapshot(cycleId: String): EngineBoardSnapshot? =
        approvalBoard.snapshot(cycleId)

    @Synchronized
    fun authorize(
        cycleId: String,
        side: PositionSide,
        positionId: String,
        sizing: VolumeSizingRequest,
        risk: RiskApproval,
        positionBook: PositionBook
    ): TradeAuthorizationResult {
        val cycle = approvalBoard.snapshot(cycleId)
            ?: return blocked()

        if (cycle.missingEngines.isNotEmpty() ||
            cycle.decision != Decision.APPROVED_FOR_RISK_CHECK
        ) return blocked()

        return authorizationGate.evaluateSized(
            reports = cycle.reports,
            side = side,
            positionId = positionId,
            sizing = sizing,
            risk = risk,
            positionBook = positionBook
        )
    }

    private fun blocked() = TradeAuthorizationResult(
        authorized = false,
        rejection = AuthorizationRejection.ENGINE_REVIEW_FAILED
    )
}
