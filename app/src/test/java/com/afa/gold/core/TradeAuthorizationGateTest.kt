package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class TradeAuthorizationGateTest {
    private val gate = TradeAuthorizationGate()
    private val reports = EngineName.entries.map {
        EngineReport(it, "${it.name} approved", true, EngineApproval.APPROVE)
    }
    private fun amount(value: String) = BigDecimal(value)
    private fun risk(
        mode: AccountMode = AccountMode.HEDGING,
        approved: Boolean = true,
        maxVolume: String = "0.20",
        maxPositions: Int = 4,
        maxAggregate: String = "0.50"
    ) = RiskApproval(approved, mode, amount(maxVolume), maxPositions, amount(maxAggregate))
    private fun proposal(id: String = "P1", side: PositionSide = PositionSide.LONG, volume: String = "0.10") =
        TradeProposal(side, amount(volume), id)

    @Test fun allSixEnginesAndRiskApprovalAuthorizeWithinApprovedSize() {
        val result = gate.evaluate(reports, proposal(), risk(), PositionBook())
        assertTrue(result.authorized)
        assertEquals(amount("0.10"), result.approvedVolume)
    }

    @Test fun missingOrInvalidEngineReportBlocksAuthorization() {
        val result = gate.evaluate(reports.dropLast(1), proposal(), risk(), PositionBook())
        assertFalse(result.authorized)
        assertEquals(AuthorizationRejection.ENGINE_REVIEW_FAILED, result.rejection)
    }

    @Test fun riskEngineMustExplicitlyApprove() {
        val result = gate.evaluate(reports, proposal(), risk(approved = false), PositionBook())
        assertEquals(AuthorizationRejection.RISK_NOT_APPROVED, result.rejection)
    }

    @Test fun requestedVolumeCannotExceedRiskEngineApprovedMaximum() {
        val result = gate.evaluate(reports, proposal(volume = "0.21"), risk(maxVolume = "0.20"), PositionBook())
        assertEquals(AuthorizationRejection.POSITION_VOLUME_EXCEEDED, result.rejection)
    }

    @Test fun totalPositionCountIsBoundedByRiskApproval() {
        var book = PositionBook()
        repeat(2) { index ->
            val command = PositionCommand(
                operation = TradeOperation.OPEN_LONG,
                positionId = "OLD$index",
                volume = amount("0.10"),
                entryPrice = amount("2650"),
                timestampMillis = index.toLong()
            )
            book = book.execute(command, AccountMode.HEDGING).book
        }
        val result = gate.evaluate(reports, proposal(), risk(maxPositions = 2), book)
        assertEquals(AuthorizationRejection.POSITION_LIMIT_REACHED, result.rejection)
    }

    @Test fun aggregateVolumeIsBoundedBeforeAuthorization() {
        val command = PositionCommand(
            operation = TradeOperation.OPEN_SHORT,
            positionId = "OLD",
            volume = amount("0.15"),
            entryPrice = amount("2650"),
            timestampMillis = 1L
        )
        val book = PositionBook().execute(command, AccountMode.HEDGING).book
        val result = gate.evaluate(reports, proposal(volume = "0.10"), risk(maxAggregate = "0.20"), book)
        assertEquals(AuthorizationRejection.AGGREGATE_VOLUME_EXCEEDED, result.rejection)
    }

    @Test fun hedgingMustBeVerifiedBeforeOppositeSideCanBeAuthorized() {
        val command = PositionCommand(
            operation = TradeOperation.OPEN_LONG,
            positionId = "OLD",
            volume = amount("0.10"),
            entryPrice = amount("2650"),
            timestampMillis = 1L
        )
        val book = PositionBook().execute(command, AccountMode.HEDGING).book
        val result = gate.evaluate(
            reports, proposal(side = PositionSide.SHORT),
            risk(mode = AccountMode.UNKNOWN), book
        )
        assertEquals(AuthorizationRejection.ACCOUNT_MODE_UNVERIFIED, result.rejection)
    }


    @Test fun unknownAccountModeBlocksFirstPositionUntilVerified() {
        val result = gate.evaluate(
            reports, proposal(), risk(mode = AccountMode.UNKNOWN), PositionBook()
        )
        assertFalse(result.authorized)
        assertEquals(AuthorizationRejection.ACCOUNT_MODE_UNVERIFIED, result.rejection)
    }

    @Test fun nettingAccountCannotAuthorizeIndependentSecondPosition() {
        val command = PositionCommand(
            operation = TradeOperation.OPEN_LONG,
            positionId = "OLD",
            volume = amount("0.10"),
            entryPrice = amount("2650"),
            timestampMillis = 1L
        )
        val book = PositionBook().execute(command, AccountMode.NETTING).book
        val result = gate.evaluate(reports, proposal(), risk(mode = AccountMode.NETTING), book)
        assertEquals(AuthorizationRejection.NETTING_MODE_REQUIRES_SINGLE_POSITION, result.rejection)
    }

    @Test fun rejectedAuthorizationDoesNotMutatePositionBook() {
        val book = PositionBook()
        gate.evaluate(reports, proposal(volume = "0.30"), risk(maxVolume = "0.20"), book)
        assertTrue(book.openPositions.isEmpty())
    }

    @Test fun sizedAuthorizationUsesCalculatedVolumeAndRiskBudget() {
        val sizing = VolumeSizingRequest(
            riskBudget = amount("100"),
            lossPerLotAtStop = amount("250"),
            volumeStep = amount("0.01"),
            minimumVolume = amount("0.01"),
            maximumVolume = amount("1.00")
        )
        val result = gate.evaluateSized(
            reports, PositionSide.LONG, "SIZED1", sizing,
            risk(maxVolume = "0.20"), PositionBook()
        )
        assertTrue(result.authorized)
        assertEquals(amount("0.2"), result.approvedVolume)
    }

    @Test fun sizedAuthorizationRejectsBudgetBelowMinimumVolume() {
        val sizing = VolumeSizingRequest(
            riskBudget = amount("1"),
            lossPerLotAtStop = amount("250"),
            volumeStep = amount("0.01"),
            minimumVolume = amount("0.01"),
            maximumVolume = amount("1.00")
        )
        val result = gate.evaluateSized(
            reports, PositionSide.LONG, "SIZED2", sizing, risk(), PositionBook()
        )
        assertFalse(result.authorized)
        assertEquals(AuthorizationRejection.VOLUME_SIZING_REJECTED, result.rejection)
        assertEquals(VolumeSizingRejection.RISK_BUDGET_TOO_SMALL, result.sizingRejection)
    }

    @Test fun sizedAuthorizationCannotExceedRiskApprovalMaximum() {
        val sizing = VolumeSizingRequest(
            riskBudget = amount("1000"),
            lossPerLotAtStop = amount("100"),
            volumeStep = amount("0.01"),
            minimumVolume = amount("0.01"),
            maximumVolume = amount("2.00")
        )
        val result = gate.evaluateSized(
            reports, PositionSide.SHORT, "SIZED3", sizing,
            risk(maxVolume = "0.15"), PositionBook()
        )
        assertTrue(result.authorized)
        assertEquals(amount("0.15"), result.approvedVolume)
    }


    @Test fun sizedAuthorizationChecksEngineConsensusBeforeVolumeCalculation() {
        val pendingReports = reports.mapIndexed { index, report ->
            if (index == 0) report.copy(approval = EngineApproval.PENDING) else report
        }
        val invalidSizing = VolumeSizingRequest(
            riskBudget = amount("0"),
            lossPerLotAtStop = amount("0"),
            volumeStep = amount("0"),
            minimumVolume = amount("0"),
            maximumVolume = amount("0")
        )
        val result = gate.evaluateSized(
            pendingReports, PositionSide.LONG, "PENDING1", invalidSizing,
            risk(), PositionBook()
        )
        assertFalse(result.authorized)
        assertEquals(AuthorizationRejection.ENGINE_REVIEW_FAILED, result.rejection)
    }

    @Test fun sizedAuthorizationRejectsInvalidRiskLimitsBeforeSizing() {
        val sizing = VolumeSizingRequest(
            riskBudget = amount("100"),
            lossPerLotAtStop = amount("250"),
            volumeStep = amount("0.01"),
            minimumVolume = amount("0.01"),
            maximumVolume = amount("1.00")
        )
        val result = gate.evaluateSized(
            reports, PositionSide.LONG, "BADRISK1", sizing,
            risk(maxVolume = "0"), PositionBook()
        )
        assertFalse(result.authorized)
        assertEquals(AuthorizationRejection.RISK_NOT_APPROVED, result.rejection)
    }

}
