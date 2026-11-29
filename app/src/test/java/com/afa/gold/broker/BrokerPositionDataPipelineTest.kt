package com.afa.gold.broker

import com.afa.gold.core.*
import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class BrokerPositionDataPipelineTest {
    private fun amount(value: String) = BigDecimal(value)

    private fun localBook() = PositionBook().execute(
        PositionCommand(
            operation = TradeOperation.OPEN_LONG,
            positionId = "P1",
            volume = amount("0.10"),
            entryPrice = amount("2650"),
            timestampMillis = 100L,
            brokerTicket = "T1",
            symbol = "XAUUSD"
        ),
        AccountMode.HEDGING
    ).book

    private fun snapshot(asOf: Long = 9_990L) = BrokerPositionsSnapshot(
        asOfMillis = asOf,
        positions = listOf(
            BrokerPositionSnapshot(
                positionId = "P1",
                symbol = "XAUUSD",
                side = PositionSide.LONG,
                volume = amount("0.10"),
                entryPrice = amount("2650"),
                brokerTicket = "T1"
            )
        )
    )

    @Test fun matchingFreshSnapshotIsVerified() {
        val state = BrokerPositionDataPipeline().evaluate(snapshot(), localBook(), 10_000L)
        assertTrue(state is BrokerPositionDataState.Verified)
        assertEquals(9_990L, (state as BrokerPositionDataState.Verified).asOfMillis)
    }

    @Test fun missingSnapshotIsDisconnected() {
        assertEquals(
            BrokerPositionDataState.Disconnected,
            BrokerPositionDataPipeline().evaluate(null, localBook(), 10_000L)
        )
    }

    @Test fun staleAndFutureSnapshotsAreRejected() {
        val pipeline = BrokerPositionDataPipeline(maxAgeMillis = 1_000L)
        assertEquals(
            BrokerPositionSnapshotRejection.STALE_SNAPSHOT,
            (pipeline.evaluate(snapshot(8_999L), localBook(), 10_000L) as BrokerPositionDataState.Rejected).reason
        )
        assertEquals(
            BrokerPositionSnapshotRejection.FUTURE_SNAPSHOT,
            (pipeline.evaluate(snapshot(10_001L), localBook(), 10_000L) as BrokerPositionDataState.Rejected).reason
        )
    }

    @Test fun mismatchAndInvalidClockFailClosed() {
        val mismatch = snapshot().copy(positions = emptyList())
        val pipeline = BrokerPositionDataPipeline()
        assertEquals(
            BrokerPositionSnapshotRejection.RECONCILIATION_FAILED,
            (pipeline.evaluate(mismatch, localBook(), 10_000L) as BrokerPositionDataState.Rejected).reason
        )
        assertEquals(
            BrokerPositionSnapshotRejection.INVALID_TIME,
            (pipeline.evaluate(snapshot(), localBook(), -1L) as BrokerPositionDataState.Rejected).reason
        )
    }

    @Test fun verifiedSnapshotNeverMutatesLocalLedger() {
        val local = localBook()
        val before = local
        BrokerPositionDataPipeline().evaluate(snapshot(), local, 10_000L)
        assertEquals(before, local)
    }
}
