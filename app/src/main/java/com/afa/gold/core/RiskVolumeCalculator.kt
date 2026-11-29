package com.afa.gold.core

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Calculates a conservative position size from a monetary loss estimate supplied
 * by a trusted instrument/account adapter. This class does not guess contract size,
 * tick value, currency conversion, or broker volume rules.
 */
data class VolumeSizingRequest(
    val riskBudget: BigDecimal,
    val lossPerLotAtStop: BigDecimal,
    val volumeStep: BigDecimal,
    val minimumVolume: BigDecimal,
    val maximumVolume: BigDecimal
)

enum class VolumeSizingRejection {
    INVALID_INPUT,
    RISK_BUDGET_TOO_SMALL
}

data class VolumeSizingResult(
    val volume: BigDecimal? = null,
    val rejection: VolumeSizingRejection? = null
) {
    val accepted: Boolean get() = volume != null && rejection == null
}

class RiskVolumeCalculator {
    fun calculate(request: VolumeSizingRequest): VolumeSizingResult {
        val zero = BigDecimal.ZERO
        if (request.riskBudget <= zero ||
            request.lossPerLotAtStop <= zero ||
            request.volumeStep <= zero ||
            request.minimumVolume <= zero ||
            request.maximumVolume < request.minimumVolume
        ) return VolumeSizingResult(rejection = VolumeSizingRejection.INVALID_INPUT)

        val rawVolume = request.riskBudget.divide(request.lossPerLotAtStop, 16, RoundingMode.DOWN)
        val cappedVolume = rawVolume.min(request.maximumVolume)
        val stepCount = cappedVolume.divide(request.volumeStep, 0, RoundingMode.DOWN)
        val steppedVolume = stepCount.multiply(request.volumeStep)
        if (steppedVolume < request.minimumVolume) {
            return VolumeSizingResult(rejection = VolumeSizingRejection.RISK_BUDGET_TOO_SMALL)
        }
        return VolumeSizingResult(volume = steppedVolume.stripTrailingZeros())
    }
}
