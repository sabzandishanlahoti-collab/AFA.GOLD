package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class BrokerPositionReconcilerTest {
    private fun amount(value: String) = BigDecimal(value)

    private fun localBook(): PositionBook = PositionBook().execute(
        PositionCommand(
            operation = TradeOperation.OPEN_LONG,
            positionId = "P1",
            volume = amount("0.20"),
            entryPrice = amount("2650.50"),
            timestampMillis = 100L,
            brokerTicket = "T1",
            symbol = "XAUUSD"
        ),
        AccountMode.HEDGING
    ).book

    private fun brokerPosition(
        id: String = "P1",
        symbol: String = "XAUUSD",
        volume: String = "0.20",
        price: String = "2650.500",
        side: PositionSide = PositionSide.LONG,
        ticket: String = "T1"
    ) = BrokerPositionSnapshot(
        positionId = id,
        symbol = symbol,
        side = side,
        volume = amount(volume),
        entryPrice = amount(price),
        brokerTicket = ticket
    )

    @Test fun exactBrokerSnapshotMatchesWithoutChangingLocalBook() {
        val local = localBook()
        val report = BrokerPositionReconciler().reconcile(local, listOf(brokerPosition()))
        assertTrue(report.isConsistent)
        assertEquals(PositionReconciliationStatus.MATCHED, report.items.single().status)
        assertEquals(1, local.openPositions.size)
    }

    @Test fun missingOrUnexpectedBrokerPositionsAreReported() {
        val reconciler = BrokerPositionReconciler()
        val localOnly = reconciler.reconcile(localBook(), emptyList())
        assertFalse(localOnly.isConsistent)
        assertEquals(PositionReconciliationStatus.LOCAL_ONLY, localOnly.items.single().status)

        val brokerOnly = reconciler.reconcile(PositionBook(), listOf(brokerPosition()))
        assertEquals(PositionReconciliationStatus.BROKER_ONLY, brokerOnly.items.single().status)
    }

    @Test fun differencesInSymbolSideVolumePriceOrTicketAreRejected() {
        val reconciler = BrokerPositionReconciler()
        val variants = listOf(
            brokerPosition(symbol = "EURUSD"),
            brokerPosition(side = PositionSide.SHORT),
            brokerPosition(volume = "0.10"),
            brokerPosition(price = "2651"),
            brokerPosition(ticket = "T2")
        )
        variants.forEach { snapshot ->
            val report = reconciler.reconcile(localBook(), listOf(snapshot))
            assertFalse(report.isConsistent)
            assertEquals(PositionReconciliationStatus.DATA_MISMATCH, report.items.single().status)
        }
    }

    @Test fun duplicateBrokerPositionIdsFailClosed() {
        val report = BrokerPositionReconciler().reconcile(
            localBook(),
            listOf(brokerPosition(), brokerPosition())
        )
        assertFalse(report.isConsistent)
        assertEquals(PositionReconciliationStatus.DATA_MISMATCH, report.items.single().status)
    }

    @Test fun legacyLocalPositionWithoutSymbolCannotBeDeclaredMatched() {
        val legacy = PositionBook().execute(
            PositionCommand(
                operation = TradeOperation.OPEN_SHORT,
                positionId = "P1",
                volume = amount("0.20"),
                entryPrice = amount("2650"),
                timestampMillis = 100L
            ),
            AccountMode.HEDGING
        ).book
        val report = BrokerPositionReconciler().reconcile(legacy, listOf(brokerPosition(side = PositionSide.SHORT)))
        assertFalse(report.isConsistent)
        assertEquals(PositionReconciliationStatus.DATA_MISMATCH, report.items.single().status)
    }
}
