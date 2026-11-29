package com.afa.gold.core

import java.io.File
import java.io.IOException
import java.util.Properties

/** Small atomic persistence store for explicitly entered paper-account settings. */
class PaperTradingConfigStore(private val file: File) {
    fun save(config: PaperTradingConfig) {
        val p = config.instrumentSpec ?: throw IllegalArgumentException("Instrument metadata is required")
        val values = Properties().apply {
            setProperty("balance", config.startingBalance.toPlainString())
            setProperty("currency", config.currency)
            setProperty("multiplier", config.contractMultiplier.toPlainString())
            setProperty("commission", config.commissionPerLotPerSide.toPlainString())
            setProperty("fees", config.feesPerLotPerSide.toPlainString())
            setProperty("maxPositions", config.maxOpenPositions.toString())
            setProperty("maxVolume", config.maxAggregateVolume.toPlainString())
            setProperty("symbol", p.symbol)
            setProperty("minimum", p.volumeMinimum.toPlainString())
            setProperty("maximum", p.volumeMaximum.toPlainString())
            setProperty("step", p.volumeStep.toPlainString())
            setProperty("tickSize", p.tickSize.toPlainString())
            setProperty("tickValue", p.tickValuePerLot.toPlainString())
            setProperty("quoteCurrency", p.quoteCurrency)
        }
        val parent = file.absoluteFile.parentFile ?: throw IOException("Missing configuration directory")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("Cannot create configuration directory")
        val temp = File(parent, file.name + ".tmp")
        try {
            temp.outputStream().use { values.store(it, "AFA paper-account settings") }
            try {
                java.nio.file.Files.move(temp.toPath(), file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                java.nio.file.Files.move(temp.toPath(), file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
        } finally { if (temp.exists()) temp.delete() }
    }

    fun load(): PaperTradingConfig? {
        if (!file.exists()) return null
        val values = Properties()
        return try {
            file.inputStream().use(values::load)
            fun required(key: String) = values.getProperty(key) ?: throw IOException("Missing setting: $key")
            val multiplier = required("multiplier").toBigDecimal()
            val spec = PaperInstrumentSpec(
                symbol = required("symbol"), contractMultiplier = multiplier,
                volumeMinimum = required("minimum").toBigDecimal(),
                volumeMaximum = required("maximum").toBigDecimal(),
                volumeStep = required("step").toBigDecimal(),
                tickSize = required("tickSize").toBigDecimal(),
                tickValuePerLot = required("tickValue").toBigDecimal(),
                quoteCurrency = required("quoteCurrency")
            )
            PaperTradingConfig(
                startingBalance = required("balance").toBigDecimal(),
                currency = required("currency"), contractMultiplier = multiplier,
                commissionPerLotPerSide = required("commission").toBigDecimal(),
                feesPerLotPerSide = required("fees").toBigDecimal(),
                maxOpenPositions = required("maxPositions").toInt(),
                maxAggregateVolume = required("maxVolume").toBigDecimal(),
                instrumentSpec = spec
            )
        } catch (e: Exception) {
            throw IOException("Invalid paper-account configuration", e)
        }
    }

    fun clear() { if (file.exists() && !file.delete()) throw IOException("Cannot remove configuration") }
}
