package com.afa.gold.core

import java.math.BigDecimal

enum class BrokerExecutionError {
    INVALID_DEAL_COMMAND_MAPPING,
    POSITION_BOOK_REJECTED,
    DEAL_ID_CONFLICT,
    DUPLICATE_EXECUTION
}

data class BrokerExecutionResult(
    val book: PositionBook,
    val recordingResult: DealRecordingResult? = null,
    val error: BrokerExecutionError? = null
) {
    val accepted: Boolean get() = error == null
}

/**
 * Applies a broker-confirmed fill to the local position ledger and journals it.
 * This is not an order router: callers must provide an actual broker execution
 * confirmation, never a signal or a merely submitted order.
 */
class BrokerExecutionProcessor(
    private val recorder: ConfirmedDealRecorder
) {
    @Synchronized
    fun apply(
        book: PositionBook,
        accountMode: AccountMode,
        confirmation: BrokerDealConfirmation,
        command: PositionCommand
    ): BrokerExecutionResult {
        val deal = confirmation.deal
        if (!matches(deal, command)) {
            return BrokerExecutionResult(book, error = BrokerExecutionError.INVALID_DEAL_COMMAND_MAPPING)
        }
        if (command.operation == TradeOperation.CLOSE_POSITION) {
            val current = book.openPositions.firstOrNull { it.id == deal.positionId }
            if (current == null ||
                current.side != deal.side ||
                current.remainingVolume.compareTo(deal.volume) != 0
            ) {
                return BrokerExecutionResult(book, error = BrokerExecutionError.INVALID_DEAL_COMMAND_MAPPING)
            }
        }

        val normalized = when (command.operation) {
            TradeOperation.OPEN_LONG, TradeOperation.OPEN_SHORT -> command.copy(
                entryPrice = deal.price,
                costs = deal.commission + deal.fees,
                brokerTicket = deal.orderId,
                symbol = deal.symbol
            )
            TradeOperation.REDUCE_LONG, TradeOperation.REDUCE_SHORT, TradeOperation.CLOSE_POSITION ->
                command.copy(realizedProfitLoss = deal.netProfitLoss)
            TradeOperation.CLOSE_ALL -> return BrokerExecutionResult(
                book,
                error = BrokerExecutionError.INVALID_DEAL_COMMAND_MAPPING
            )
        }

        val mutation = book.execute(normalized, accountMode)
        if (!mutation.accepted) {
            return BrokerExecutionResult(book, error = BrokerExecutionError.POSITION_BOOK_REJECTED)
        }

        return when (recorder.record(confirmation)) {
            DealRecordingResult.STORED -> BrokerExecutionResult(
                mutation.book,
                recordingResult = DealRecordingResult.STORED
            )
            DealRecordingResult.ALREADY_RECORDED -> BrokerExecutionResult(
                book,
                recordingResult = DealRecordingResult.ALREADY_RECORDED,
                error = BrokerExecutionError.DUPLICATE_EXECUTION
            )
            DealRecordingResult.CONFLICTING_DEAL_ID -> BrokerExecutionResult(
                book,
                recordingResult = DealRecordingResult.CONFLICTING_DEAL_ID,
                error = BrokerExecutionError.DEAL_ID_CONFLICT
            )
        }
    }

    private fun matches(deal: TradeDeal, command: PositionCommand): Boolean {
        if (command.positionId != deal.positionId ||
            command.timestampMillis != deal.timestampMillis ||
            command.volume?.compareTo(deal.volume) != 0
        ) return false

        return when (command.operation) {
            TradeOperation.OPEN_LONG ->
                deal.entry == DealEntry.IN && deal.side == PositionSide.LONG
            TradeOperation.OPEN_SHORT ->
                deal.entry == DealEntry.IN && deal.side == PositionSide.SHORT
            TradeOperation.REDUCE_LONG ->
                deal.entry in setOf(DealEntry.OUT, DealEntry.OUT_BY) && deal.side == PositionSide.LONG
            TradeOperation.REDUCE_SHORT ->
                deal.entry in setOf(DealEntry.OUT, DealEntry.OUT_BY) && deal.side == PositionSide.SHORT
            TradeOperation.CLOSE_POSITION ->
                deal.entry in setOf(DealEntry.OUT, DealEntry.OUT_BY)
            TradeOperation.CLOSE_ALL -> false
        }
    }
}
