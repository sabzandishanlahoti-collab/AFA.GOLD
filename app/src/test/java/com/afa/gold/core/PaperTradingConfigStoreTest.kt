package com.afa.gold.core

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.io.File
import java.nio.file.Files

class PaperTradingConfigStoreTest {
    @Test fun savesAndRestoresExplicitSettings() {
        val dir = Files.createTempDirectory("afa-config").toFile()
        try {
            val file = File(dir, "paper-config.properties")
            val store = PaperTradingConfigStore(file)
            val spec = PaperInstrumentSpec("TEST", BigDecimal("100"), BigDecimal("0.1"),
                BigDecimal("5"), BigDecimal("0.1"), BigDecimal("0.01"),
                BigDecimal("1"), "USD")
            val config = PaperTradingConfig(BigDecimal("2500"), "USD", BigDecimal("100"),
                BigDecimal("0.2"), BigDecimal("0.05"), 7, BigDecimal("3"), spec)
            store.save(config)
            val loaded = store.load()!!
            assertEquals(config.startingBalance, loaded.startingBalance)
            assertEquals(config.currency, loaded.currency)
            assertEquals(config.maxOpenPositions, loaded.maxOpenPositions)
            assertEquals(config.maxAggregateVolume, loaded.maxAggregateVolume)
            assertEquals(config.instrumentSpec, loaded.instrumentSpec)
            assertEquals(config.commissionPerLotPerSide, loaded.commissionPerLotPerSide)
            assertEquals(config.feesPerLotPerSide, loaded.feesPerLotPerSide)
        } finally { dir.deleteRecursively() }
    }

    @Test fun returnsNullWhenNoSettingsExist() {
        val dir = Files.createTempDirectory("afa-config-empty").toFile()
        try { assertNull(PaperTradingConfigStore(File(dir, "missing")).load()) }
        finally { dir.deleteRecursively() }
    }
}
