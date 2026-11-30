package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TickerAllTickDataPortTest {
    @Test fun parsesFreshBrokerTickWithoutInventingVolume() {
        val tick = parseTickerAllTick(
            """{"type":"tick","accountId":"acc_123456","symbol":"XAUUSD","bid":2000.1,"ask":2000.3,"timestamp":"2026-11-30T10:00:00.000Z","stale":false}""",
            "XAUUSD", "acc_123456"
        )
        requireNotNull(tick)
        assertEquals(2000.1, tick.price, 0.000001)
        assertEquals(2000.3, tick.ask ?: 0.0, 0.000001)
        assertEquals(0.0, tick.volume, 0.0)
        assertEquals(TickPriceBasis.BID, tick.priceBasis)
    }

    @Test fun rejectsWrongAccountSymbolStaleAndInvalidSpread() {
        val base = """{"type":"tick","accountId":"acc_123456","symbol":"XAUUSD","bid":2000.1,"ask":2000.3,"timestamp":"2026-11-30T10:00:00.000Z","stale":false}"""
        assertNull(parseTickerAllTick(base.replace("acc_123456", "acc_654321"), "XAUUSD", "acc_123456"))
        assertNull(parseTickerAllTick(base, "EURUSD", "acc_123456"))
        assertNull(parseTickerAllTick(base.replace("\"stale\":false", "\"stale\":true"), "XAUUSD", "acc_123456"))
        assertNull(parseTickerAllTick(base.replace("\"ask\":2000.3", "\"ask\":1999.0"), "XAUUSD", "acc_123456"))
    }
}
