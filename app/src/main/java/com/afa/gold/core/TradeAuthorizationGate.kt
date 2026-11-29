package com.afa.gold.core

import java.math.BigDecimal

data class TradeProposal(
    val side: PositionSide,
    val requestedVolume: BigDecimal,
    val positionId: String
)

data class RiskApproval(
    val approved: Boolean,
    val accountMode: AccountMode,
    val maxVolumePerPosition: BigDecimal,
    val maxOpenPositions: Int,
    val maxAggregateVolume: BigDecimal
)

enum class AuthorizationRejection {
    ENGINE_REVIEW_FAILED,
    RISK_NOT_APPROVED,
    INVALID_PROPOSAL,
    POSITION_LIMIT_REACHED,
    POSITION_VOLUME_EXCEEDED,
    AGGREGATE_VOLUME_EXCEEDED,
    ACCOUNT_MODE_UNVERIFIED,
    NETTING_MODE_REQUIRES_SINGLE_POSITION,
    VOLUME_SIZING_REJECTED
}

data class TradeAuthorizationResult(
    val authorized: Boolean,
    val rejection: AuthorizationRejection? = null,
    val approvedVolume: BigDecimal? = null,
    val sizingRejection: VolumeSizingRejection? = null
)

/**
 * Final fail-closed gate for proposed entries.
 * It authorizes an intent only; it never submits an order to a broker.
 */
class TradeAuthorizationGate(
    private val decisionCore: DecisionCore = DecisionCore(),
    private val volumeCalculator: RiskVolumeCalculator = RiskVolumeCalculator()
) {
    /**
     * Derives requested volume from a risk budget and trusted instrument loss/volume
     * specifications, then applies all engine, account and portfolio authorization checks.
     */
    fun evaluateSized(
        reports: List<EngineReport>,
        side: PositionSide,
        positionId: String,
        sizing: VolumeSizingRequest,
        risk: RiskApproval,
        positionBook: PositionBook
    ): TradeAuthorizationResult {
        if (decisionCore.evaluate(reports) != Decision.APPROVED_FOR_RISK_CHECK) {
            return reject(AuthorizationRejection.ENGINE_REVIEW_FAILED)
        }
        if (!risk.approved ||
            risk.maxVolumePerPosition <= BigDecimal.ZERO ||
            risk.maxOpenPositions < 1 ||
            risk.maxAggregateVolume <= BigDecimal.ZERO
        ) return reject(AuthorizationRejection.RISK_NOT_APPROVED)

        val effectiveMaximum = sizing.maximumVolume.min(risk.maxVolumePerPosition)
        val sized = volumeCalculator.calculate(sizing.copy(maximumVolume = effectiveMaximum))
        val volume = sized.volume
            ?: return TradeAuthorizationResult(
                authorized = false,
                rejection = AuthorizationRejection.VOLUME_SIZING_REJECTED,
                sizingRejection = sized.rejection
            )
        return evaluate(
            reports,
            TradeProposal(side, volume, positionId),
            risk,
            positionBook
        )
    }

    fun evaluate(
        reports: List<EngineReport>,
        proposal: TradeProposal,
        risk: RiskApproval,
        positionBook: PositionBook
    ): TradeAuthorizationResult {
        if (decisionCore.evaluate(reports) != Decision.APPROVED_FOR_RISK_CHECK) {
            return reject(AuthorizationRejection.ENGINE_REVIEW_FAILED)
        }
        if (!risk.approved ||
            risk.maxVolumePerPosition <= BigDecimal.ZERO ||
            risk.maxOpenPositions < 1 ||
            risk.maxAggregateVolume <= BigDecimal.ZERO
        ) return reject(AuthorizationRejection.RISK_NOT_APPROVED)

        if (proposal.positionId.isBlank() || proposal.requestedVolume <= BigDecimal.ZERO) {
            return reject(AuthorizationRejection.INVALID_PROPOSAL)
        }
        if (positionBook.positions.any { it.id == proposal.positionId }) {
            return reject(AuthorizationRejection.INVALID_PROPOSAL)
        }

        val open = positionBook.openPositions
        if (open.size >= risk.maxOpenPositions) {
            return reject(AuthorizationRejection.POSITION_LIMIT_REACHED)
        }
        if (proposal.requestedVolume > risk.maxVolumePerPosition) {
            return reject(AuthorizationRejection.POSITION_VOLUME_EXCEEDED)
        }
        val aggregate = open.fold(proposal.requestedVolume) { total, position ->
            total + position.remainingVolume
        }
        if (aggregate > risk.maxAggregateVolume) {
            return reject(AuthorizationRejection.AGGREGATE_VOLUME_EXCEEDED)
        }
        if (risk.accountMode == AccountMode.UNKNOWN) {
            return reject(AuthorizationRejection.ACCOUNT_MODE_UNVERIFIED)
        }
        if (risk.accountMode == AccountMode.NETTING && open.isNotEmpty()) {
            return reject(AuthorizationRejection.NETTING_MODE_REQUIRES_SINGLE_POSITION)
        }
        if (risk.accountMode != AccountMode.HEDGING && open.any { it.side != proposal.side }) {
            return reject(AuthorizationRejection.ACCOUNT_MODE_UNVERIFIED)
        }

        return TradeAuthorizationResult(
            authorized = true,
            approvedVolume = proposal.requestedVolume
        )
    }

    private fun reject(reason: AuthorizationRejection) =
        TradeAuthorizationResult(authorized = false, rejection = reason)
}
