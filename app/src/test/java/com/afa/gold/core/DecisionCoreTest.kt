package com.afa.gold.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DecisionCoreTest {
    private val core = DecisionCore()
    private val validReports = EngineName.entries.map {
        EngineReport(it, "${it.name} report valid", true)
    }

    @Test
    fun completeUniqueValidReportsRequireManualReview() {
        assertEquals(Decision.REVIEW_REQUIRED, core.evaluate(validReports))
    }

    @Test
    fun missingEngineFailsClosed() {
        assertEquals(Decision.WAIT, core.evaluate(validReports.dropLast(1)))
    }

    @Test
    fun duplicateEngineFailsClosed() {
        val duplicate = validReports.dropLast(1) + validReports.first()
        assertEquals(Decision.WAIT, core.evaluate(duplicate))
    }

    @Test
    fun invalidEngineFailsClosed() {
        val invalid = validReports.toMutableList()
        invalid[2] = invalid[2].copy(isValid = false)
        assertEquals(Decision.WAIT, core.evaluate(invalid))
    }

    @Test
    fun blankSummaryFailsClosed() {
        val blank = validReports.toMutableList()
        blank[1] = blank[1].copy(summary = " ")
        assertEquals(Decision.WAIT, core.evaluate(blank))
    }
}
