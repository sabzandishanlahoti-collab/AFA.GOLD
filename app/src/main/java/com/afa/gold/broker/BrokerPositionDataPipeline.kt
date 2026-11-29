package com.afa.gold.broker

import com.afa.gold.core.BrokerPositionReconciler
import com.afa.gold.core.PositionBook
import com.afa.gold.core.PositionReconciliationReport

enum class BrokerPositionSnapshotRejection {
    INVALID_TIME,
    FUTURE_SNAPSHOT,
    STALE_SNAPSHOT,
    RECONCILIATION_FAILED
}

sealed interface BrokerPositionDataState {
    data object Disconnected : BrokerPositionDataState
    data class Rejected(
        val reason: BrokerPositionSnapshotRejection,
        val report: PositionReconciliationReport? = null
    ) : BrokerPositionDataState
    data class Verified(
        val asOfMillis: Long,
        val report: PositionReconciliationReport
    ) : BrokerPositionDataState
}

/**
 * Validates freshness and reconciles a broker snapshot against local state.
 * It never changes the local ledger and never grants execution permission.
 */
class BrokerPositionDataPipeline(
    private val reconciler: BrokerPositionReconciler = BrokerPositionReconciler(),
    private val maxAgeMillis: Long = 15_000L
) {
    init {
        require(maxAgeMillis >= 0)
    }

    fun evaluate(
        snapshot: BrokerPositionsSnapshot?,
        localBook: PositionBook,
        nowMillis: Long
    ): BrokerPositionDataState {
        if (snapshot == null) return BrokerPositionDataState.Disconnected
        if (nowMillis < 0 || snapshot.asOfMillis < 0) {
            return BrokerPositionDataState.Rejected(BrokerPositionSnapshotRejection.INVALID_TIME)
        }
        if (snapshot.asOfMillis > nowMillis) {
            return BrokerPositionDataState.Rejected(BrokerPositionSnapshotRejection.FUTURE_SNAPSHOT)
        }
        if (nowMillis - snapshot.asOfMillis > maxAgeMillis) {
            return BrokerPositionDataState.Rejected(BrokerPositionSnapshotRejection.STALE_SNAPSHOT)
        }
        val report = reconciler.reconcile(localBook, snapshot.positions)
        if (!report.isConsistent) {
            return BrokerPositionDataState.Rejected(
                BrokerPositionSnapshotRejection.RECONCILIATION_FAILED,
                report
            )
        }
        return BrokerPositionDataState.Verified(snapshot.asOfMillis, report)
    }
}
