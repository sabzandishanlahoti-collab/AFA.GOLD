package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class PositionBookTest {
    private fun amount(value: String) = BigDecimal(value)
    private fun open(id: String, side: PositionSide, volume: String = "0.10") = PositionCommand(
        operation = if (side == PositionSide.LONG) TradeOperation.OPEN_LONG else TradeOperation.OPEN_SHORT,
        positionId = id,
        side = side,
        volume = amount(volume),
        entryPrice = amount("2650.50"),
        timestampMillis = 100L
    )

    @Test fun hedgeAccountKeepsLongAndShortAsIndependentPositions() {
        val first = PositionBook().execute(open("L1", PositionSide.LONG), AccountMode.HEDGING)
        val second = first.book.execute(open("S1", PositionSide.SHORT), AccountMode.HEDGING)
        assertTrue(second.accepted)
        assertEquals(listOf(PositionSide.LONG, PositionSide.SHORT), second.book.openPositions.map { it.side })
    }

    @Test fun unknownAccountModeBlocksOppositeSideUntilHedgingIsVerified() {
        val first = PositionBook().execute(open("L1", PositionSide.LONG), AccountMode.HEDGING)
        val rejected = first.book.execute(open("S1", PositionSide.SHORT), AccountMode.UNKNOWN)
        assertEquals(PositionBookError.HEDGING_NOT_VERIFIED, rejected.error)
        assertEquals(1, rejected.book.openPositions.size)
    }


    @Test fun unknownAccountModeBlocksEvenTheFirstPosition() {
        val result = PositionBook().execute(open("L1", PositionSide.LONG), AccountMode.UNKNOWN)
        assertEquals(PositionBookError.HEDGING_NOT_VERIFIED, result.error)
        assertTrue(result.book.openPositions.isEmpty())
    }

    @Test fun nettingModeDoesNotPretendIndependentTicketsAreSupported() {
        val first = PositionBook().execute(open("L1", PositionSide.LONG), AccountMode.NETTING)
        val rejected = first.book.execute(open("L2", PositionSide.LONG), AccountMode.NETTING)
        assertEquals(PositionBookError.NETTING_ACCOUNT_CANNOT_HOLD_INDEPENDENT_POSITIONS, rejected.error)
    }

    @Test fun closingOnePositionDoesNotTouchOtherPositions() {
        var book = PositionBook()
        book = book.execute(open("L1", PositionSide.LONG), AccountMode.HEDGING).book
        book = book.execute(open("S1", PositionSide.SHORT), AccountMode.HEDGING).book
        val result = book.execute(PositionCommand(TradeOperation.CLOSE_POSITION, positionId = "L1"), AccountMode.HEDGING)
        assertEquals(PositionStatus.CLOSED, result.book.positions.first { it.id == "L1" }.status)
        assertEquals(PositionStatus.OPEN, result.book.positions.first { it.id == "S1" }.status)
    }

    @Test fun partialReductionOnlyChangesTheSelectedPosition() {
        var book = PositionBook()
        book = book.execute(open("L1", PositionSide.LONG, "0.20"), AccountMode.HEDGING).book
        book = book.execute(open("L2", PositionSide.LONG, "0.15"), AccountMode.HEDGING).book
        val result = book.execute(
            PositionCommand(TradeOperation.REDUCE_LONG, positionId = "L1", volume = amount("0.05")),
            AccountMode.HEDGING
        )
        assertEquals(amount("0.15"), result.book.positions.first { it.id == "L1" }.remainingVolume)
        assertEquals(amount("0.15"), result.book.positions.first { it.id == "L2" }.remainingVolume)
    }

    @Test fun closeAllClosesLongAndShortAndIsIdempotent() {
        var book = PositionBook()
        book = book.execute(open("L1", PositionSide.LONG), AccountMode.HEDGING).book
        book = book.execute(open("S1", PositionSide.SHORT), AccountMode.HEDGING).book
        val result = book.execute(PositionCommand(TradeOperation.CLOSE_ALL), AccountMode.HEDGING)
        assertTrue(result.book.openPositions.isEmpty())
        assertEquals(2, result.affectedPositionIds.size)
        val repeated = result.book.execute(PositionCommand(TradeOperation.CLOSE_ALL), AccountMode.HEDGING)
        assertTrue(repeated.accepted)
        assertTrue(repeated.affectedPositionIds.isEmpty())
    }

    @Test fun openingCostsAreAllocatedProportionallyAcrossPartialExits() {
        val opened = PositionBook().execute(
            open("L1", PositionSide.LONG, "0.20").copy(costs = amount("0.10")),
            AccountMode.HEDGING
        ).book
        val first = opened.execute(
            PositionCommand(TradeOperation.REDUCE_LONG, positionId = "L1", volume = amount("0.05"), realizedProfitLoss = amount("5.00")),
            AccountMode.HEDGING
        )
        val afterFirst = first.book.openPositions.single()
        assertEquals(0, amount("0.075").compareTo(afterFirst.costs))
        assertEquals(0, amount("4.975").compareTo(afterFirst.netProfitLoss))
        val second = first.book.execute(
            PositionCommand(TradeOperation.REDUCE_LONG, positionId = "L1", volume = amount("0.05"), realizedProfitLoss = amount("5.00")),
            AccountMode.HEDGING
        )
        assertEquals(0, amount("0.05").compareTo(second.book.openPositions.single().costs))
        assertEquals(0, amount("9.95").compareTo(second.book.openPositions.single().netProfitLoss))
    }

    @Test fun finalCloseAllocatesAllRemainingOpeningCosts() {
        val opened = PositionBook().execute(
            open("L1", PositionSide.LONG).copy(costs = amount("0.10")),
            AccountMode.HEDGING
        ).book
        val closed = opened.execute(
            PositionCommand(TradeOperation.CLOSE_POSITION, positionId = "L1", realizedProfitLoss = amount("2.90")),
            AccountMode.HEDGING
        )
        val position = closed.book.positions.single()
        assertEquals(PositionStatus.CLOSED, position.status)
        assertEquals(0, BigDecimal.ZERO.compareTo(position.costs))
        assertEquals(0, amount("2.80").compareTo(position.netProfitLoss))
    }

    @Test fun reducingBeyondRemainingVolumeIsRejectedWithoutMutation() {
        val initial = PositionBook().execute(open("L1", PositionSide.LONG), AccountMode.HEDGING).book
        val rejected = initial.execute(
            PositionCommand(TradeOperation.REDUCE_LONG, positionId = "L1", volume = amount("0.11")),
            AccountMode.HEDGING
        )
        assertEquals(PositionBookError.INVALID_REDUCTION_VOLUME, rejected.error)
        assertEquals(initial, rejected.book)
    }

    @Test fun aggregateVolumeLimitIsEnforcedBeforeAcceptingNewPosition() {
        val initial = PositionBook().execute(open("L1", PositionSide.LONG, "0.08"), AccountMode.HEDGING).book
        val rejected = initial.execute(
            open("L2", PositionSide.SHORT, "0.05"),
            AccountMode.HEDGING,
            maxAggregateVolume = amount("0.10")
        )
        assertEquals(PositionBookError.MAX_AGGREGATE_VOLUME_EXCEEDED, rejected.error)
    }

    @Test fun multipleLongAndShortPositionsRemainIndependentAndCloseOneAtATime() {
        var book = PositionBook()
        book = book.execute(open("L1", PositionSide.LONG, "0.10"), AccountMode.HEDGING).book
        book = book.execute(open("L2", PositionSide.LONG, "0.20"), AccountMode.HEDGING).book
        book = book.execute(open("S1", PositionSide.SHORT, "0.15"), AccountMode.HEDGING).book
        book = book.execute(open("S2", PositionSide.SHORT, "0.05"), AccountMode.HEDGING).book

        assertEquals(4, book.openPositions.size)

        val closeFirstShort = book.execute(
            PositionCommand(TradeOperation.CLOSE_POSITION, positionId = "S1"),
            AccountMode.HEDGING
        )
        assertTrue(closeFirstShort.accepted)
        assertEquals(
            setOf("L1", "L2", "S2"),
            closeFirstShort.book.openPositions.map { it.id }.toSet()
        )
        assertEquals(
            PositionStatus.OPEN,
            closeFirstShort.book.positions.first { it.id == "S2" }.status
        )
    }

    @Test fun openPositionLimitRejectsNewPositionWithoutChangingExistingOnes() {
        val first = PositionBook().execute(
            open("L1", PositionSide.LONG),
            AccountMode.HEDGING,
            maxOpenPositions = 1
        )
        val rejected = first.book.execute(
            open("L2", PositionSide.LONG),
            AccountMode.HEDGING,
            maxOpenPositions = 1
        )
        assertEquals(PositionBookError.MAX_OPEN_POSITIONS_REACHED, rejected.error)
        assertEquals(listOf("L1"), rejected.book.openPositions.map { it.id })
    }
}
