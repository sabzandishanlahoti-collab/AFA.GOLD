package com.afa.gold.core

import java.io.File
import java.io.DataOutputStream
import java.io.IOException
import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class TradeHistoryStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private fun deal(id: String, time: Long = 100) = TradeDeal(
        dealId = id,
        orderId = null,
        positionId = "P-$id",
        symbol = "XAUUSD",
        side = PositionSide.SHORT,
        entry = DealEntry.OUT,
        volume = BigDecimal("0.25"),
        price = BigDecimal("2012.40"),
        grossProfitLoss = BigDecimal("12.75"),
        commission = BigDecimal("1.25"),
        swap = BigDecimal("-0.50"),
        fees = BigDecimal("0.25"),
        timestampMillis = time,
        reason = DealReason.TAKE_PROFIT
    )

    @Test fun appendsAndRestoresEveryDealFieldAndNetProfit() {
        val file = File(folder.root, "history.afa")
        val store = TradeHistoryStore(file)
        store.append(deal("D1"))
        store.append(deal("D2", 200))

        val restored = TradeHistoryStore(file).load()
        assertEquals(listOf("D2", "D1"), restored.all().map { it.dealId })
        val restoredDeal = restored.all().last()
        assertNull(restoredDeal.orderId)
        assertEquals(PositionSide.SHORT, restoredDeal.side)
        assertEquals(DealReason.TAKE_PROFIT, restoredDeal.reason)
        assertEquals(0, BigDecimal("10.75").compareTo(restoredDeal.netProfitLoss))
    }

    @Test(expected = IllegalArgumentException::class)
    fun duplicateDealCannotBeAppendedToJournal() {
        val store = TradeHistoryStore(File(folder.root, "history.afa"))
        store.append(deal("D1"))
        store.append(deal("D1"))
    }

    @Test fun missingJournalLoadsAsEmptyHistory() {
        assertEquals(0, TradeHistoryStore(File(folder.root, "missing.afa")).load().all().size)
    }

    @Test(expected = IOException::class)
    fun corruptJournalIsRejectedRatherThanSilentlyDiscarded() {
        val file = File(folder.root, "corrupt.afa")
        file.writeBytes(byteArrayOf(1, 2, 3, 4))
        TradeHistoryStore(file).load()
    }

    @Test fun invalidEnumJournalIsNormalizedToIOException() {
        val file = File(folder.root, "bad-enum.afa")
        DataOutputStream(file.outputStream()).use { out ->
            out.writeInt(0x41464148); out.writeInt(1); out.writeInt(1)
            out.writeUTF("D1"); out.writeBoolean(false); out.writeUTF("P1"); out.writeUTF("XAUUSD")
            out.writeUTF("NOT_A_SIDE")
        }
        try { TradeHistoryStore(file).load(); fail("bad enum should be rejected") }
        catch (_: IOException) { }
    }

    @Test fun replacePersistsAnEmptyHistory() {
        val file = File(folder.root, "history.afa")
        val store = TradeHistoryStore(file)
        store.append(deal("D1"))
        store.replace(TradeHistory())
        assertTrue(TradeHistoryStore(file).load().all().isEmpty())
    }
}
