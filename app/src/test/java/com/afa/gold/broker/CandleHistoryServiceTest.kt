package com.afa.gold.broker

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class CandleHistoryServiceTest {
    private val request = CandleHistoryRequest("XAUUSD", "M1", 1_000L, 121_000L, 100)
    private val candle = MarketCandle("XAUUSD", 1_000L, 61_000L, 2700.0, 2705.0, 2698.0, 2703.0, 125.0)

    private fun <T> runSuspend(block: suspend () -> T): T {
        var result: Result<T>? = null
        block.startCoroutine(object : Continuation<T> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(resumeResult: Result<T>) {
                result = resumeResult
            }
        })
        return requireNotNull(result).getOrThrow()
    }

    @Test
    fun returnsOnlyVerifiedBrokerHistory() {
        val service = CandleHistoryService(CandleHistoryPort { listOf(candle) })
        val result = runSuspend { service.load(request) }
        assertEquals(CandleHistoryState.Verified(listOf(candle)), result)
    }

    @Test
    fun rejectsInvalidRequestBeforeCallingSource() {
        var called = false
        val service = CandleHistoryService(CandleHistoryPort {
            called = true
            listOf(candle)
        })
        val result = runSuspend { service.load(request.copy(limit = 0)) }
        assertEquals(CandleHistoryState.Rejected(CandleRejection.INVALID_REQUEST), result)
        assertTrue(!called)
    }

    @Test
    fun rejectsUnsupportedTimeframeBeforeCallingSource() {
        var called = false
        val service = CandleHistoryService(CandleHistoryPort {
            called = true
            listOf(candle)
        })
        val result = runSuspend { service.load(request.copy(timeframe = "M2")) }
        assertEquals(CandleHistoryState.Rejected(CandleRejection.INVALID_REQUEST), result)
        assertTrue(!called)
    }

    @Test
    fun rejectsHistoryLimitAboveHardCapBeforeCallingSource() {
        var called = false
        val service = CandleHistoryService(CandleHistoryPort {
            called = true
            listOf(candle)
        })
        val result = runSuspend {
            service.load(request.copy(limit = CandleHistoryRequest.MAX_LIMIT + 1))
        }
        assertEquals(CandleHistoryState.Rejected(CandleRejection.INVALID_REQUEST), result)
        assertTrue(!called)
    }

    @Test
    fun acceptsCaseInsensitiveSupportedTimeframe() {
        val service = CandleHistoryService(CandleHistoryPort { listOf(candle) })
        assertEquals(
            CandleHistoryState.Verified(listOf(candle)),
            runSuspend { service.load(request.copy(timeframe = "m1")) }
        )
    }

    @Test
    fun nullSourceHistoryRemainsDisconnected() {
        val service = CandleHistoryService(CandleHistoryPort { null })
        assertEquals(CandleHistoryState.Disconnected, runSuspend { service.load(request) })
    }

    @Test
    fun rejectsInvalidBrokerCandle() {
        val service = CandleHistoryService(CandleHistoryPort { listOf(candle.copy(close = Double.NaN)) })
        assertEquals(
            CandleHistoryState.Rejected(CandleRejection.INVALID_PRICE),
            runSuspend { service.load(request) }
        )
    }

    @Test
    fun rejectsCandlesOutsideRequestedTimeWindow() {
        val outside = candle.copy(openTimeMillis = request.toMillis, closeTimeMillis = request.toMillis + 60_000L)
        val service = CandleHistoryService(CandleHistoryPort { listOf(outside) })
        assertEquals(
            CandleHistoryState.Rejected(CandleRejection.INVALID_TIME_RANGE),
            runSuspend { service.load(request) }
        )
    }

    @Test
    fun rejectsMoreCandlesThanRequestedLimit() {
        val service = CandleHistoryService(CandleHistoryPort { listOf(candle, candle.copy(
            openTimeMillis = 61_000L,
            closeTimeMillis = 121_000L
        )) })
        assertEquals(
            CandleHistoryState.Rejected(CandleRejection.INVALID_RESPONSE),
            runSuspend { service.load(request.copy(limit = 1)) }
        )
    }

    @Test
    fun convertsSourceFailureToRejectedState() {
        val service = CandleHistoryService(CandleHistoryPort { throw IllegalStateException("offline") })
        assertEquals(
            CandleHistoryState.Rejected(CandleRejection.SOURCE_FAILURE),
            runSuspend { service.load(request) }
        )
    }

    @Test(expected = CancellationException::class)
    fun propagatesCoroutineCancellation() {
        val service = CandleHistoryService(CandleHistoryPort { throw CancellationException("cancelled") })
        runSuspend { service.load(request) }
    }
}

    @Test
    fun acceptsAllNineSupportedMt5Timeframes() {
        val supported = listOf("M1", "M5", "M15", "M30", "H1", "H4", "D1", "W1", "MN1")
        supported.forEach { timeframe ->
            val result = runSuspend { CandleHistoryService(CandleHistoryPort { listOf(candle) }).load(request.copy(timeframe = timeframe)) }
            assertEquals("timeframe $timeframe", CandleHistoryState.Verified(listOf(candle)), result)
        }
    }

    @Test
    fun acceptsRequestAtMaximumHistoryLimit() {
        val result = runSuspend { CandleHistoryService(CandleHistoryPort { listOf(candle) }).load(request.copy(limit = CandleHistoryRequest.MAX_LIMIT)) }
        assertEquals(CandleHistoryState.Verified(listOf(candle)), result)
    }
