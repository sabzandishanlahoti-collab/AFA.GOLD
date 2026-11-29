package com.afa.gold.core

import java.math.BigDecimal

/**
 * Explicit broker-supplied instrument metadata for paper simulation.
 * No defaults are provided because contract and volume rules vary by broker.
 */
data class PaperInstrumentSpec(
    val symbol: String,
    val contractMultiplier: BigDecimal,
    val volumeMinimum: BigDecimal,
    val volumeMaximum: BigDecimal,
    val volumeStep: BigDecimal,
    val tickSize: BigDecimal,
    val tickValuePerLot: BigDecimal,
    val quoteCurrency: String
) {
    init {
        require(symbol.isNotBlank()) { "Instrument symbol is required" }
        require(contractMultiplier > BigDecimal.ZERO) { "Contract multiplier must be positive" }
        require(volumeMinimum > BigDecimal.ZERO) { "Minimum volume must be positive" }
        require(volumeMaximum >= volumeMinimum) { "Maximum volume must be at least minimum volume" }
        require(volumeStep > BigDecimal.ZERO) { "Volume step must be positive" }
        require(tickSize > BigDecimal.ZERO) { "Tick size must be positive" }
        require(tickValuePerLot > BigDecimal.ZERO) { "Tick value must be positive" }
        require(quoteCurrency.isNotBlank()) { "Quote currency is required" }
    }

    fun acceptsVolume(volume: BigDecimal): Boolean {
        if (volume < volumeMinimum || volume > volumeMaximum) return false
        val stepsFromMinimum = volume.subtract(volumeMinimum).divideToIntegralValue(volumeStep)
        val aligned = volumeMinimum.add(stepsFromMinimum.multiply(volumeStep))
        return aligned.compareTo(volume) == 0
    }

    fun validateVolume(volume: BigDecimal): BigDecimal {
        require(acceptsVolume(volume)) {
            "Volume must be between $volumeMinimum and $volumeMaximum in steps of $volumeStep"
        }
        return volume
    }
}
