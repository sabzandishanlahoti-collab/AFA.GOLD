package com.afa.gold.core

import java.math.BigDecimal

/**
 * Deterministic paper-trading account. It never connects to a broker or sends
 * orders. The caller must supply a quote; prices are never generated here.
 */
data class PaperTradingConfig(
    val startingBalance: BigDecimal,
    val currency: String,
    val contractMultiplier: BigDecimal,
    val commissionPerLotPerSide: BigDecimal = BigDecimal.ZERO,
    val feesPerLotPerSide: BigDecimal = BigDecimal.ZERO,
    val maxOpenPositions: Int = 20,
    val maxAggregateVolume: BigDecimal = BigDecimal("100"),
    val instrumentSpec: PaperInstrumentSpec? = null
) {
    init {
        require(startingBalance > BigDecimal.ZERO)
        require(currency.isNotBlank())
        require(contractMultiplier > BigDecimal.ZERO)
        require(commissionPerLotPerSide >= BigDecimal.ZERO)
        require(feesPerLotPerSide >= BigDecimal.ZERO)
        require(maxOpenPositions > 0)
        require(maxAggregateVolume > BigDecimal.ZERO)
        instrumentSpec?.let {
            require(it.contractMultiplier.compareTo(contractMultiplier) == 0) {
                "Configured contract multiplier must match instrument metadata"
            }
            require(
                it.tickValuePerLot.divide(it.tickSize, java.math.MathContext.DECIMAL128)
                    .compareTo(contractMultiplier) == 0
            ) { "Tick value / tick size must match the configured price multiplier" }
            require(currency.trim().equals(it.quoteCurrency.trim(), ignoreCase = true)) {
                "Account currency must match quote currency until FX conversion is configured"
            }
        }
    }
}

data class PaperAccountSnapshot(
    val balance: BigDecimal,
    val floatingNetProfitLoss: BigDecimal,
    val equity: BigDecimal,
    val currency: String,
    val openPositionCount: Int
)

enum class PaperTradingError {
    INVALID_INPUT,
    POSITION_BOOK_REJECTED,
    POSITION_NOT_FOUND,
    INVALID_QUOTE
}

data class PaperTradingResult(
    val accepted: Boolean,
    val error: PaperTradingError? = null,
    val state: PaperTradingSnapshot
)

data class PaperTradingCloseAllResult(
    val accepted: Boolean,
    val closedPositionIds: List<String>,
    val error: PaperTradingError? = null,
    val state: PaperTradingSnapshot
)

data class PaperTradingSnapshot(
    val balance: BigDecimal,
    val book: PositionBook,
    val history: TradeHistory
)

data class PaperProtectionResult(
    val accepted: Boolean,
    val triggeredPositionIds: List<String>,
    val error: PaperTradingError? = null,
    val state: PaperTradingSnapshot
)

/**
 * In-memory paper account with explicit bid/ask fills and per-side costs.
 * Long opens at ask/closes at bid; short opens at bid/closes at ask.
 * A completed close moves net realized P/L into virtual balance.
 */
class PaperTradingEngine(
    private val config: PaperTradingConfig,
    private val profitCalculator: PositionProfitCalculator = PositionProfitCalculator(),
    initialSnapshot: PaperTradingSnapshot? = null
) {
    val instrumentSpec: PaperInstrumentSpec? get() = config.instrumentSpec

    // Restore the whole account ledger when the caller has loaded a persisted snapshot.
    private var balance: BigDecimal = initialSnapshot?.balance ?: config.startingBalance
    private var book: PositionBook = initialSnapshot?.book ?: PositionBook()
    private var deals: TradeHistory = initialSnapshot?.history ?: TradeHistory()

    @Synchronized
    fun snapshot(): PaperTradingSnapshot = PaperTradingSnapshot(balance, book, deals)

    @Synchronized
    fun open(
        positionId: String,
        symbol: String,
        side: PositionSide,
        volume: BigDecimal,
        quote: PositionMarketQuote,
        timestampMillis: Long,
        stopLoss: BigDecimal? = null,
        takeProfit: BigDecimal? = null
    ): PaperTradingResult {
        if (positionId.isBlank() || symbol.isBlank() || volume <= BigDecimal.ZERO ||
            timestampMillis < 0 || !validQuote(quote)
        ) return result(PaperTradingError.INVALID_INPUT)
        val spec = config.instrumentSpec
        if (spec != null &&
            (!symbol.trim().equals(spec.symbol.trim(), ignoreCase = true) ||
                !spec.acceptsVolume(volume))
        ) return result(PaperTradingError.INVALID_INPUT)

        val fillPrice = if (side == PositionSide.LONG) quote.ask else quote.bid
        val protectionValid = when (side) {
            PositionSide.LONG ->
                (stopLoss == null || stopLoss < fillPrice) &&
                    (takeProfit == null || takeProfit > fillPrice)
            PositionSide.SHORT ->
                (stopLoss == null || stopLoss > fillPrice) &&
                    (takeProfit == null || takeProfit < fillPrice)
        }
        if (!protectionValid || stopLoss?.let { it <= BigDecimal.ZERO } == true ||
            takeProfit?.let { it <= BigDecimal.ZERO } == true
        ) return result(PaperTradingError.INVALID_INPUT)
        val commission = config.commissionPerLotPerSide.multiply(volume)
        val fees = config.feesPerLotPerSide.multiply(volume)
        val operation = if (side == PositionSide.LONG) TradeOperation.OPEN_LONG else TradeOperation.OPEN_SHORT
        val mutation = book.execute(
            PositionCommand(
                operation = operation,
                positionId = positionId,
                side = side,
                volume = volume,
                entryPrice = fillPrice,
                costs = commission + fees,
                stopLoss = stopLoss,
                takeProfit = takeProfit,
                timestampMillis = timestampMillis,
                symbol = symbol
            ),
            accountMode = AccountMode.HEDGING,
            maxOpenPositions = config.maxOpenPositions,
            maxAggregateVolume = config.maxAggregateVolume
        )
        if (!mutation.accepted) return result(PaperTradingError.POSITION_BOOK_REJECTED)

        val deal = TradeDeal(
            dealId = "PAPER-$positionId-IN",
            orderId = null,
            positionId = positionId,
            symbol = symbol.trim().uppercase(),
            side = side,
            entry = DealEntry.IN,
            volume = volume,
            price = fillPrice,
            commission = commission,
            fees = fees,
            timestampMillis = timestampMillis,
            reason = DealReason.CLIENT
        )
        book = mutation.book
        deals = deals.append(deal)
        return result()
    }

    @Synchronized
    fun close(
        positionId: String,
        quote: PositionMarketQuote,
        timestampMillis: Long,
        reason: DealReason = DealReason.CLIENT
    ): PaperTradingResult {
        if (!validQuote(quote) || timestampMillis < 0) return result(PaperTradingError.INVALID_QUOTE)
        val position = book.openPositions.firstOrNull { it.id == positionId }
            ?: return result(PaperTradingError.POSITION_NOT_FOUND)
        val valuation = calculateProfit(position, quote)
            ?: return result(PaperTradingError.INVALID_QUOTE)

        val exitCommission = config.commissionPerLotPerSide.multiply(position.remainingVolume)
        val exitFees = config.feesPerLotPerSide.multiply(position.remainingVolume)
        val realizedBeforeOpeningCosts = valuation.grossProfitLoss - exitCommission - exitFees
        val mutation = book.execute(
            PositionCommand(
                operation = TradeOperation.CLOSE_POSITION,
                positionId = position.id,
                side = position.side,
                volume = position.remainingVolume,
                timestampMillis = timestampMillis,
                realizedProfitLoss = realizedBeforeOpeningCosts
            ),
            accountMode = AccountMode.HEDGING
        )
        if (!mutation.accepted) return result(PaperTradingError.POSITION_BOOK_REJECTED)

        val closed = mutation.book.positions.first { it.id == positionId }
        val exitPrice = valuation.exitPrice
        val deal = TradeDeal(
            dealId = "PAPER-$positionId-OUT-$timestampMillis",
            orderId = null,
            positionId = positionId,
            symbol = position.symbol ?: "UNKNOWN",
            side = position.side,
            entry = DealEntry.OUT,
            volume = position.remainingVolume,
            price = exitPrice,
            grossProfitLoss = valuation.grossProfitLoss,
            commission = exitCommission,
            fees = exitFees,
            timestampMillis = timestampMillis,
            reason = reason
        )
        book = mutation.book
        deals = deals.append(deal)
        balance += closed.netProfitLoss
        return result()
    }

    /**
     * Closes every open paper position using a verified quote for its own symbol.
     * Quotes are prevalidated before any position is changed, preventing a
     * missing/stale-symbol quote from silently producing a partial close-all.
     */
    @Synchronized
    fun closeAll(
        quoteBySymbol: Map<String, PositionMarketQuote>,
        timestampMillis: Long
    ): PaperTradingCloseAllResult {
        if (timestampMillis < 0) {
            return PaperTradingCloseAllResult(false, emptyList(), PaperTradingError.INVALID_QUOTE, snapshot())
        }
        val open = book.openPositions
        if (open.isEmpty()) return PaperTradingCloseAllResult(true, emptyList(), state = snapshot())

        val quotes = open.associate { position ->
            val symbol = position.symbol
                ?: return PaperTradingCloseAllResult(false, emptyList(), PaperTradingError.INVALID_QUOTE, snapshot())
            val quote = quoteBySymbol[symbol]
                ?: return PaperTradingCloseAllResult(false, emptyList(), PaperTradingError.INVALID_QUOTE, snapshot())
            if (!validQuote(quote)) {
                return PaperTradingCloseAllResult(false, emptyList(), PaperTradingError.INVALID_QUOTE, snapshot())
            }
            position.id to quote
        }

        val closedIds = mutableListOf<String>()
        for (position in open) {
            val result = close(position.id, quotes.getValue(position.id), timestampMillis)
            if (!result.accepted) {
                return PaperTradingCloseAllResult(false, closedIds, result.error, snapshot())
            }
            closedIds += position.id
        }
        return PaperTradingCloseAllResult(true, closedIds, state = snapshot())
    }

    /**
     * Evaluates broker-supplied quotes against stored protective levels.
     * Long positions trigger on bid; short positions trigger on ask.
     * All required quotes are validated before any triggered position is closed.
     */
    @Synchronized
    fun processProtection(
        quoteBySymbol: Map<String, PositionMarketQuote>,
        timestampMillis: Long
    ): PaperProtectionResult {
        if (timestampMillis < 0) {
            return PaperProtectionResult(false, emptyList(), PaperTradingError.INVALID_QUOTE, snapshot())
        }
        val protected = book.openPositions.filter { it.stopLoss != null || it.takeProfit != null }
        if (protected.isEmpty()) return PaperProtectionResult(true, emptyList(), state = snapshot())

        val quotes = protected.associate { position ->
            val symbol = position.symbol
                ?: return PaperProtectionResult(false, emptyList(), PaperTradingError.INVALID_QUOTE, snapshot())
            val quote = quoteBySymbol[symbol]
                ?: return PaperProtectionResult(false, emptyList(), PaperTradingError.INVALID_QUOTE, snapshot())
            if (!validQuote(quote)) {
                return PaperProtectionResult(false, emptyList(), PaperTradingError.INVALID_QUOTE, snapshot())
            }
            position.id to quote
        }
        val triggered = protected.mapNotNull { position ->
            val quote = quotes.getValue(position.id)
            val reason = when (position.side) {
                PositionSide.LONG -> when {
                    position.stopLoss != null && quote.bid <= position.stopLoss -> DealReason.STOP_LOSS
                    position.takeProfit != null && quote.bid >= position.takeProfit -> DealReason.TAKE_PROFIT
                    else -> null
                }
                PositionSide.SHORT -> when {
                    position.stopLoss != null && quote.ask >= position.stopLoss -> DealReason.STOP_LOSS
                    position.takeProfit != null && quote.ask <= position.takeProfit -> DealReason.TAKE_PROFIT
                    else -> null
                }
            }
            reason?.let { position to it }
        }
        val closed = mutableListOf<String>()
        for ((position, reason) in triggered) {
            val result = close(position.id, quotes.getValue(position.id), timestampMillis, reason)
            if (!result.accepted) {
                return PaperProtectionResult(false, closed, result.error, snapshot())
            }
            closed += position.id
        }
        return PaperProtectionResult(true, closed, state = snapshot())
    }

    @Synchronized
    fun accountSnapshot(quoteBySymbol: Map<String, PositionMarketQuote>): PaperAccountSnapshot {
        val floating = book.openPositions.fold(BigDecimal.ZERO) { total, position ->
            val symbol = position.symbol
            val quote = symbol?.let(quoteBySymbol::get)
            val valuation = quote?.let {
                calculateProfit(position, it)
            }
            val closingCosts = if (valuation != null) {
                config.commissionPerLotPerSide.multiply(position.remainingVolume) +
                    config.feesPerLotPerSide.multiply(position.remainingVolume)
            } else BigDecimal.ZERO
            total + (valuation?.netProfitLoss ?: BigDecimal.ZERO) - closingCosts
        }
        return PaperAccountSnapshot(
            balance = balance,
            floatingNetProfitLoss = floating,
            equity = balance + floating,
            currency = config.currency.trim().uppercase(),
            openPositionCount = book.openPositions.size
        )
    }

    private fun calculateProfit(position: Position, quote: PositionMarketQuote): PositionProfitResult? =
        config.instrumentSpec?.let { profitCalculator.calculate(position, quote, it) }
            ?: profitCalculator.calculate(position, quote, config.contractMultiplier)

    private fun validQuote(quote: PositionMarketQuote): Boolean =
        quote.bid > BigDecimal.ZERO && quote.ask >= quote.bid

    private fun result(error: PaperTradingError? = null) =
        PaperTradingResult(error == null, error, snapshot())
}
