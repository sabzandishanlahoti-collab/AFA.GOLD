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
    NETTING_MODE_REQUIRES_SINGLE_POSITION
}

data class TradeAuthorizationResult(
    val authorized: Boolean,
    val rejection: AuthorizationRejection? = null,
    val approvedVolume: BigDecimal? = null
)

/**
 * Final fail-closed gate for proposed entries.
 * It authorizes an intent only; it never submits an order to a broker.
 * The requested size must fit the explicit risk-engine approval and account limits.
 */
class TradeAuthorizationGate(
    private val decisionCore: DecisionCore = DecisionCore()
) {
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
        if (risk.accountMode == AccountMode.UNKNOWN && open.isNotEmpty()) {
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
