package com.afa.gold.core

import java.math.BigDecimal

/**
 * Read-only position data received from a broker account snapshot.
 * Values are broker-reported; this model never synthesizes prices or volume.
 */
data class BrokerPositionSnapshot(
    val positionId: String,
    val symbol: String,
    val side: PositionSide,
    val volume: BigDecimal,
    val entryPrice: BigDecimal,
    val brokerTicket: String? = null
) {
    init {
        require(positionId.isNotBlank())
        require(symbol.isNotBlank())
        require(volume > BigDecimal.ZERO)
        require(entryPrice > BigDecimal.ZERO)
    }
}

enum class PositionReconciliationStatus {
    MATCHED,
    BROKER_ONLY,
    LOCAL_ONLY,
    DATA_MISMATCH
}

data class PositionReconciliationItem(
    val positionId: String,
    val status: PositionReconciliationStatus,
    val details: String
)

data class PositionReconciliationReport(
    val items: List<PositionReconciliationItem>,
    val isConsistent: Boolean
)

/**
 * Compares local bookkeeping with one broker snapshot without mutating either.
 * Duplicate broker IDs fail closed: the report is inconsistent and contains
 * no apparently matched positions.
 */
class BrokerPositionReconciler {
    fun reconcile(
        localBook: PositionBook,
        brokerPositions: List<BrokerPositionSnapshot>
    ): PositionReconciliationReport {
        val brokerIds = brokerPositions.map { it.positionId }
        if (brokerIds.size != brokerIds.toSet().size) {
            return PositionReconciliationReport(
                items = listOf(
                    PositionReconciliationItem(
                        positionId = "*",
                        status = PositionReconciliationStatus.DATA_MISMATCH,
                        details = "Duplicate broker position IDs"
                    )
                ),
                isConsistent = false
            )
        }

        val local = localBook.openPositions.associateBy { it.id }
        val broker = brokerPositions.associateBy { it.positionId }
        val items = mutableListOf<PositionReconciliationItem>()

        (local.keys + broker.keys).sorted().forEach { id ->
            val localPosition = local[id]
            val brokerPosition = broker[id]
            val item = when {
                localPosition == null -> PositionReconciliationItem(
                    id, PositionReconciliationStatus.BROKER_ONLY,
                    "Position exists at broker but not in local ledger"
                )
                brokerPosition == null -> PositionReconciliationItem(
                    id, PositionReconciliationStatus.LOCAL_ONLY,
                    "Position exists locally but not in broker snapshot"
                )
                localPosition.symbol.isNullOrBlank() -> PositionReconciliationItem(
                    id, PositionReconciliationStatus.DATA_MISMATCH,
                    "Local position has no symbol; reliable comparison is impossible"
                )
                localPosition.symbol != brokerPosition.symbol.trim().uppercase() ||
                    localPosition.side != brokerPosition.side ||
                    localPosition.remainingVolume.compareTo(brokerPosition.volume) != 0 ||
                    localPosition.entryPrice.compareTo(brokerPosition.entryPrice) != 0 ||
                    (localPosition.brokerTicket != null &&
                        brokerPosition.brokerTicket != null &&
                        localPosition.brokerTicket != brokerPosition.brokerTicket) ->
                    PositionReconciliationItem(
                        id, PositionReconciliationStatus.DATA_MISMATCH,
                        "Symbol, side, volume, entry price, or broker ticket differs"
                    )
                else -> PositionReconciliationItem(
                    id, PositionReconciliationStatus.MATCHED,
                    "Local position matches broker snapshot"
                )
            }
            items += item
        }
        return PositionReconciliationReport(
            items = items,
            isConsistent = items.all { it.status == PositionReconciliationStatus.MATCHED }
        )
    }
}
