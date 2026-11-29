package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class RiskVolumeCalculatorTest {
    private val calculator = RiskVolumeCalculator()
    private fun d(value: String) = BigDecimal(value)
    private fun request(
        budget: String = "100",
        lossPerLot: String = "250",
        step: String = "0.01",
        min: String = "0.01",
        max: String = "5.00"
    ) = VolumeSizingRequest(d(budget), d(lossPerLot), d(step), d(min), d(max))

    @Test fun sizesDownToBrokerVolumeStep() {
        val result = calculator.calculate(request())
        assertTrue(result.accepted)
        assertEquals(d("0.4"), result.volume)
    }

    @Test fun neverExceedsRiskBudgetWhenRoundedToStep() {
        val result = calculator.calculate(request(budget = "99", lossPerLot = "260"))
        assertTrue(result.accepted)
        assertEquals(d("0.38"), result.volume)
        assertTrue(result.volume!!.multiply(d("260")) <= d("99"))
    }

    @Test fun capsVolumeAtInstrumentMaximum() {
        val result = calculator.calculate(request(budget = "10000", lossPerLot = "100"))
        assertEquals(d("5"), result.volume)
    }

    @Test fun rejectsWhenRiskBudgetCannotFundMinimumVolume() {
        val result = calculator.calculate(request(budget = "1", lossPerLot = "250"))
        assertFalse(result.accepted)
        assertEquals(VolumeSizingRejection.RISK_BUDGET_TOO_SMALL, result.rejection)
    }

    @Test fun rejectsInvalidInstrumentOrRiskInputs() {
        val result = calculator.calculate(request(step = "0", budget = "100"))
        assertEquals(VolumeSizingRejection.INVALID_INPUT, result.rejection)
    }
}
