package com.afa.gold.core

import java.math.BigDecimal
import java.math.RoundingMode

enum class PositionSide { LONG, SHORT }
enum class AccountMode { UNKNOWN, NETTING, HEDGING }
enum class PositionStatus { OPEN, CLOSED }
enum class TradeOperation { OPEN_LONG, OPEN_SHORT, REDUCE_LONG, REDUCE_SHORT, CLOSE_POSITION, CLOSE_ALL }

data class Position(
    val id: String,
    val side: PositionSide,
    val initialVolume: BigDecimal,
    val remainingVolume: BigDecimal,
    val entryPrice: BigDecimal,
    // Unallocated opening commission/fees for the remaining volume.
    val costs: BigDecimal = BigDecimal.ZERO,
    val stopLoss: BigDecimal? = null,
    val takeProfit: BigDecimal? = null,
    val netProfitLoss: BigDecimal = BigDecimal.ZERO,
    val status: PositionStatus = PositionStatus.OPEN,
    val openedAtMillis: Long,
    val brokerTicket: String? = null,
    val realizedProfitLoss: BigDecimal = BigDecimal.ZERO,
    val symbol: String? = null
) {
    init {
        require(id.isNotBlank())
        require(initialVolume > BigDecimal.ZERO)
        require(remainingVolume >= BigDecimal.ZERO && remainingVolume <= initialVolume)
        require(entryPrice > BigDecimal.ZERO)
        require(costs >= BigDecimal.ZERO)
        require(openedAtMillis >= 0)
        require((status == PositionStatus.OPEN) == (remainingVolume > BigDecimal.ZERO))
    }
}

data class PositionCommand(
    val operation: TradeOperation,
    val positionId: String? = null,
    val side: PositionSide? = null,
    val volume: BigDecimal? = null,
    val entryPrice: BigDecimal? = null,
    val costs: BigDecimal = BigDecimal.ZERO,
    val stopLoss: BigDecimal? = null,
    val takeProfit: BigDecimal? = null,
    val timestampMillis: Long = 0,
    val brokerTicket: String? = null,
    val realizedProfitLoss: BigDecimal = BigDecimal.ZERO,
    val symbol: String? = null
)

enum class PositionBookError {
    INVALID_COMMAND,
    DUPLICATE_POSITION_ID,
    POSITION_NOT_FOUND,
    SIDE_MISMATCH,
    INVALID_REDUCTION_VOLUME,
    HEDGING_NOT_VERIFIED,
    NETTING_ACCOUNT_CANNOT_HOLD_INDEPENDENT_POSITIONS,
    MAX_OPEN_POSITIONS_REACHED,
    MAX_AGGREGATE_VOLUME_EXCEEDED
}

data class PositionBookResult(
    val book: PositionBook,
    val error: PositionBookError? = null,
    val affectedPositionIds: List<String> = emptyList()
) {
    val accepted: Boolean get() = error == null
}

/**
 * Deterministic local position ledger. It does not submit broker orders.
 * A broker adapter must confirm execution before its result is applied here.
 */
data class PositionBook(val positions: List<Position> = emptyList()) {
    val openPositions: List<Position> get() = positions.filter { it.status == PositionStatus.OPEN }

    fun execute(
        command: PositionCommand,
        accountMode: AccountMode,
        maxOpenPositions: Int = 20,
        maxAggregateVolume: BigDecimal = BigDecimal("100")
    ): PositionBookResult {
        if (maxOpenPositions < 1 || maxAggregateVolume <= BigDecimal.ZERO) {
            return reject(PositionBookError.INVALID_COMMAND)
        }

        return when (command.operation) {
            TradeOperation.OPEN_LONG -> open(command, PositionSide.LONG, accountMode, maxOpenPositions, maxAggregateVolume)
            TradeOperation.OPEN_SHORT -> open(command, PositionSide.SHORT, accountMode, maxOpenPositions, maxAggregateVolume)
            TradeOperation.REDUCE_LONG -> reduce(command, PositionSide.LONG)
            TradeOperation.REDUCE_SHORT -> reduce(command, PositionSide.SHORT)
            TradeOperation.CLOSE_POSITION -> close(command)
            TradeOperation.CLOSE_ALL -> closeAll()
        }
    }

    private fun open(
        command: PositionCommand,
        side: PositionSide,
        accountMode: AccountMode,
        maxOpenPositions: Int,
        maxAggregateVolume: BigDecimal
    ): PositionBookResult {
        val id = command.positionId ?: return reject(PositionBookError.INVALID_COMMAND)
        val volume = command.volume ?: return reject(PositionBookError.INVALID_COMMAND)
        val entry = command.entryPrice ?: return reject(PositionBookError.INVALID_COMMAND)
        if (id.isBlank() || volume <= BigDecimal.ZERO || entry <= BigDecimal.ZERO ||
            command.costs < BigDecimal.ZERO || command.timestampMillis < 0
        ) return reject(PositionBookError.INVALID_COMMAND)
        if (positions.any { it.id == id }) return reject(PositionBookError.DUPLICATE_POSITION_ID)

        val active = openPositions
        if (accountMode == AccountMode.UNKNOWN) {
            return reject(PositionBookError.HEDGING_NOT_VERIFIED)
        }
        if (accountMode == AccountMode.NETTING && active.isNotEmpty()) {
            return reject(PositionBookError.NETTING_ACCOUNT_CANNOT_HOLD_INDEPENDENT_POSITIONS)
        }
        if (accountMode != AccountMode.HEDGING && active.any { it.side != side }) {
            return reject(PositionBookError.HEDGING_NOT_VERIFIED)
        }
        if (active.size >= maxOpenPositions) return reject(PositionBookError.MAX_OPEN_POSITIONS_REACHED)
        val aggregate = active.fold(volume) { total, position -> total + position.remainingVolume }
        if (aggregate > maxAggregateVolume) return reject(PositionBookError.MAX_AGGREGATE_VOLUME_EXCEEDED)

        val position = Position(
            id = id,
            side = side,
            initialVolume = volume,
            remainingVolume = volume,
            entryPrice = entry,
            costs = command.costs,
            stopLoss = command.stopLoss,
            takeProfit = command.takeProfit,
            openedAtMillis = command.timestampMillis,
            brokerTicket = command.brokerTicket,
            symbol = command.symbol?.trim()?.uppercase()
        )
        return PositionBookResult(copy(positions = positions + position), affectedPositionIds = listOf(id))
    }

    private fun reduce(command: PositionCommand, expectedSide: PositionSide): PositionBookResult {
        val id = command.positionId ?: return reject(PositionBookError.INVALID_COMMAND)
        val amount = command.volume ?: return reject(PositionBookError.INVALID_COMMAND)
        if (amount <= BigDecimal.ZERO) return reject(PositionBookError.INVALID_REDUCTION_VOLUME)
        val index = positions.indexOfFirst { it.id == id }
        if (index < 0) return reject(PositionBookError.POSITION_NOT_FOUND)
        val current = positions[index]
        if (current.status != PositionStatus.OPEN) return reject(PositionBookError.POSITION_NOT_FOUND)
        if (current.side != expectedSide) return reject(PositionBookError.SIDE_MISMATCH)
        if (amount > current.remainingVolume) return reject(PositionBookError.INVALID_REDUCTION_VOLUME)
        val remaining = current.remainingVolume - amount
        val allocatedEntryCosts = if (remaining.compareTo(BigDecimal.ZERO) == 0) {
            current.costs
        } else {
            current.costs.multiply(amount).divide(current.remainingVolume, 18, RoundingMode.HALF_UP)
        }
        val updated = current.copy(
            remainingVolume = remaining,
            costs = current.costs - allocatedEntryCosts,
            status = if (remaining.compareTo(BigDecimal.ZERO) == 0) PositionStatus.CLOSED else PositionStatus.OPEN,
            netProfitLoss = current.netProfitLoss + command.realizedProfitLoss - allocatedEntryCosts
        )
        return replace(index, updated, id)
    }

    private fun close(command: PositionCommand): PositionBookResult {
        val id = command.positionId ?: return reject(PositionBookError.INVALID_COMMAND)
        val index = positions.indexOfFirst { it.id == id && it.status == PositionStatus.OPEN }
        if (index < 0) return reject(PositionBookError.POSITION_NOT_FOUND)
        val current = positions[index]
        return replace(
            index,
            current.copy(
                remainingVolume = BigDecimal.ZERO,
                costs = BigDecimal.ZERO,
                status = PositionStatus.CLOSED,
                netProfitLoss = current.netProfitLoss + command.realizedProfitLoss - current.costs
            ),
            id
        )
    }

    private fun closeAll(): PositionBookResult {
        val ids = openPositions.map { it.id }
        if (ids.isEmpty()) return PositionBookResult(this)
        val closed = positions.map {
            if (it.status == PositionStatus.OPEN) it.copy(
                remainingVolume = BigDecimal.ZERO,
                status = PositionStatus.CLOSED
            ) else it
        }
        return PositionBookResult(copy(positions = closed), affectedPositionIds = ids)
    }

    private fun replace(index: Int, position: Position, id: String): PositionBookResult {
        val updated = positions.toMutableList()
        updated[index] = position
        return PositionBookResult(copy(positions = updated), affectedPositionIds = listOf(id))
    }

    private fun reject(error: PositionBookError) = PositionBookResult(this, error)
}
