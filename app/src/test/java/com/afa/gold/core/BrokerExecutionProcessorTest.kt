package com.afa.gold.core

import java.io.File
import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BrokerExecutionProcessorTest {
    @get:Rule val folder = TemporaryFolder()

    private fun amount(value: String) = BigDecimal(value)
    private fun deal(
        id: String,
        entry: DealEntry,
        side: PositionSide,
        volume: String,
        gross: String = "0",
        commission: String = "0.10"
    ) = TradeDeal(
        dealId = id,
        orderId = "order-$id",
        positionId = "P1",
        symbol = "XAUUSD",
        side = side,
        entry = entry,
        volume = amount(volume),
        price = amount(if (entry == DealEntry.IN) "2650" else "2660"),
        grossProfitLoss = amount(gross),
        commission = amount(commission),
        timestampMillis = if (entry == DealEntry.IN) 100L else 200L,
        reason = DealReason.CLIENT
    )

    private fun processor() = BrokerExecutionProcessor(
        ConfirmedDealRecorder(TradeHistoryStore(File(folder.root, "history.afa")))
    )

    @Test
    fun confirmedEntryAndPartialExitUpdatePositionAndHistoryTogether() {
        val processor = processor()
        val entry = deal("D1", DealEntry.IN, PositionSide.LONG, "0.20")
        val opened = processor.apply(
            PositionBook(), AccountMode.HEDGING, BrokerDealConfirmation(entry),
            PositionCommand(TradeOperation.OPEN_LONG, "P1", volume = amount("0.20"), timestampMillis = 100L)
        )
        assertTrue(opened.accepted)
        assertEquals(amount("0.20"), opened.book.openPositions.single().remainingVolume)

        val exit = deal("D2", DealEntry.OUT, PositionSide.LONG, "0.05", gross = "5.00")
        val reduced = processor.apply(
            opened.book, AccountMode.HEDGING, BrokerDealConfirmation(exit),
            PositionCommand(TradeOperation.REDUCE_LONG, "P1", volume = amount("0.05"), timestampMillis = 200L)
        )
        assertTrue(reduced.accepted)
        assertEquals(amount("0.15"), reduced.book.openPositions.single().remainingVolume)
        assertEquals(0, amount("4.875").compareTo(reduced.book.openPositions.single().netProfitLoss))
        assertEquals(0, amount("0.075").compareTo(reduced.book.openPositions.single().costs))
    }

    @Test
    fun replayedExecutionDoesNotReducePositionTwice() {
        val processor = processor()
        val entry = deal("D1", DealEntry.IN, PositionSide.LONG, "0.20")
        val opened = processor.apply(
            PositionBook(), AccountMode.HEDGING, BrokerDealConfirmation(entry),
            PositionCommand(TradeOperation.OPEN_LONG, "P1", volume = amount("0.20"), timestampMillis = 100L)
        )
        val exit = deal("D2", DealEntry.OUT, PositionSide.LONG, "0.05", gross = "5.00")
        val command = PositionCommand(TradeOperation.REDUCE_LONG, "P1", volume = amount("0.05"), timestampMillis = 200L)
        val first = processor.apply(opened.book, AccountMode.HEDGING, BrokerDealConfirmation(exit), command)
        val replay = processor.apply(first.book, AccountMode.HEDGING, BrokerDealConfirmation(exit), command)

        assertTrue(first.accepted)
        assertEquals(BrokerExecutionError.DUPLICATE_EXECUTION, replay.error)
        assertEquals(amount("0.15"), replay.book.openPositions.single().remainingVolume)
        assertEquals(0, amount("4.875").compareTo(replay.book.openPositions.single().netProfitLoss))
    }

    @Test
    fun mismatchedSideOrFillTypeCannotMutateLedgerOrJournal() {
        val processor = processor()
        val badDeal = deal("D1", DealEntry.OUT, PositionSide.SHORT, "0.10")
        val result = processor.apply(
            PositionBook(), AccountMode.HEDGING, BrokerDealConfirmation(badDeal),
            PositionCommand(TradeOperation.OPEN_LONG, "P1", volume = amount("0.10"), timestampMillis = 100L)
        )
        assertEquals(BrokerExecutionError.INVALID_DEAL_COMMAND_MAPPING, result.error)
        assertTrue(result.book.openPositions.isEmpty())
    }

    @Test
    fun closePositionRequiresMatchingFullFillVolumeAndAccumulatesRealizedNet() {
        val processor = processor()
        val entry = deal("D1", DealEntry.IN, PositionSide.SHORT, "0.10")
        val opened = processor.apply(
            PositionBook(), AccountMode.HEDGING, BrokerDealConfirmation(entry),
            PositionCommand(TradeOperation.OPEN_SHORT, "P1", volume = amount("0.10"), timestampMillis = 100L)
        )
        val exit = deal("D2", DealEntry.OUT, PositionSide.SHORT, "0.10", gross = "3.00")
        val closed = processor.apply(
            opened.book, AccountMode.HEDGING, BrokerDealConfirmation(exit),
            PositionCommand(TradeOperation.CLOSE_POSITION, "P1", volume = amount("0.10"), timestampMillis = 200L)
        )
        assertTrue(closed.accepted)
        assertTrue(closed.book.openPositions.isEmpty())
        assertEquals(0, amount("2.80").compareTo(closed.book.positions.single().netProfitLoss))
        assertEquals(0, BigDecimal.ZERO.compareTo(closed.book.positions.single().costs))
    }
    @Test
    fun fullCloseRejectsPartialFillAndWrongSideWithoutMutatingBook() {
        val processor = processor()
        val entry = deal("D1", DealEntry.IN, PositionSide.LONG, "0.20")
        val opened = processor.apply(
            PositionBook(), AccountMode.HEDGING, BrokerDealConfirmation(entry),
            PositionCommand(TradeOperation.OPEN_LONG, "P1", volume = amount("0.20"), timestampMillis = 100L)
        )
        val partialFill = deal("D2", DealEntry.OUT, PositionSide.LONG, "0.10", gross = "2.00")
        val partialClose = processor.apply(
            opened.book, AccountMode.HEDGING, BrokerDealConfirmation(partialFill),
            PositionCommand(TradeOperation.CLOSE_POSITION, "P1", volume = amount("0.10"), timestampMillis = 200L)
        )
        assertEquals(BrokerExecutionError.INVALID_DEAL_COMMAND_MAPPING, partialClose.error)
        assertEquals(amount("0.20"), partialClose.book.openPositions.single().remainingVolume)

        val wrongSide = partialFill.copy(dealId = "D3", side = PositionSide.SHORT, volume = amount("0.20"))
        val wrongSideClose = processor.apply(
            opened.book, AccountMode.HEDGING, BrokerDealConfirmation(wrongSide),
            PositionCommand(TradeOperation.CLOSE_POSITION, "P1", volume = amount("0.20"), timestampMillis = 200L)
        )
        assertEquals(BrokerExecutionError.INVALID_DEAL_COMMAND_MAPPING, wrongSideClose.error)
        assertEquals(amount("0.20"), wrongSideClose.book.openPositions.single().remainingVolume)
    }

}
