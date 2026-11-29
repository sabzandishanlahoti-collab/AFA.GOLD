package com.afa.gold.core

import java.io.File
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ConfirmedDealRecorderTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun deal(
        id: String = "broker-deal-1",
        gross: String = "12.50"
    ) = TradeDeal(
        dealId = id,
        orderId = "order-7",
        positionId = "position-2",
        symbol = "XAUUSD",
        side = PositionSide.LONG,
        entry = DealEntry.OUT,
        volume = BigDecimal("0.10"),
        price = BigDecimal("2675.20"),
        grossProfitLoss = BigDecimal(gross),
        commission = BigDecimal("1.00"),
        swap = BigDecimal("0.25"),
        fees = BigDecimal("0.10"),
        timestampMillis = 1_700_000_000_000L,
        reason = DealReason.CLIENT
    )

    @Test
    fun confirmedDealIsPersistedAndCanBeLoadedAfterRecorderRecreation() {
        val file = File(temporaryFolder.root, "history.afa")
        val recorder = ConfirmedDealRecorder(TradeHistoryStore(file))

        assertEquals(
            DealRecordingResult.STORED,
            recorder.record(BrokerDealConfirmation(deal()))
        )
        assertEquals(listOf(deal()), TradeHistoryStore(file).load().all())
    }

    @Test
    fun identicalBrokerReplayIsIdempotent() {
        val store = TradeHistoryStore(File(temporaryFolder.root, "history.afa"))
        val recorder = ConfirmedDealRecorder(store)
        val confirmation = BrokerDealConfirmation(deal())

        assertEquals(DealRecordingResult.STORED, recorder.record(confirmation))
        assertEquals(DealRecordingResult.ALREADY_RECORDED, recorder.record(confirmation))
        assertEquals(1, store.load().all().size)
    }

    @Test
    fun reusedDealIdWithDifferentPayloadIsRejected() {
        val store = TradeHistoryStore(File(temporaryFolder.root, "history.afa"))
        val recorder = ConfirmedDealRecorder(store)

        assertEquals(
            DealRecordingResult.STORED,
            recorder.record(BrokerDealConfirmation(deal()))
        )
        assertEquals(
            DealRecordingResult.CONFLICTING_DEAL_ID,
            recorder.record(BrokerDealConfirmation(deal(gross = "99.00")))
        )
        assertEquals(BigDecimal("12.50"), store.load().all().single().grossProfitLoss)
    }
}
