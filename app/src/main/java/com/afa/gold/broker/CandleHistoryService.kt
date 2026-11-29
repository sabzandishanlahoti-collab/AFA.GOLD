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
            when (val state = pipeline.evaluate(source.fetchHistory(request))) {
                is CandleHistoryState.Verified -> {
                    val candles = state.candles
                    when {
                        candles.size > request.limit ->
                            CandleHistoryState.Rejected(CandleRejection.INVALID_RESPONSE)
                        candles.any {
                            it.openTimeMillis < request.fromMillis ||
                                it.openTimeMillis >= request.toMillis
                        } -> CandleHistoryState.Rejected(CandleRejection.INVALID_TIME_RANGE)
                        else -> state
                    }
                }
                else -> state
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CandleHistoryState.Rejected(CandleRejection.SOURCE_FAILURE)
        }
    }
}
