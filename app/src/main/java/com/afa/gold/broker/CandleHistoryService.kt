package com.afa.gold.broker

import kotlinx.coroutines.CancellationException

/**
 * Coordinates a broker history request and validates every returned candle
 * before exposing it to a chart or any downstream consumer.
 */
class CandleHistoryService(
    private val source: CandleHistoryPort,
    private val pipeline: CandleHistoryPipeline = CandleHistoryPipeline(),
    private val expectedSymbol: String = "XAUUSD"
) {
    suspend fun load(request: CandleHistoryRequest): CandleHistoryState {
        if (!request.isValid(expectedSymbol)) {
            return CandleHistoryState.Rejected(CandleRejection.INVALID_REQUEST)
        }

        return try {
            pipeline.evaluate(source.fetchHistory(request))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CandleHistoryState.Rejected(CandleRejection.SOURCE_FAILURE)
        }
    }
}
