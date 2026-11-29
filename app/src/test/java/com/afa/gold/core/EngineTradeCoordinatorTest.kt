package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class EngineTradeCoordinatorTest {
    private val coordinator = EngineTradeCoordinator()
    private fun amount(value: String) = BigDecimal(value)
    private fun report(engine: EngineName, approval: EngineApproval = EngineApproval.APPROVE) =
        EngineReport(engine, "${engine.name} approved", true, approval)
    private fun sizing() = VolumeSizingRequest(
        riskBudget = amount("100"),
        lossPerLotAtStop = amount("250"),
        volumeStep = amount("0.01"),
        minimumVolume = amount("0.01"),
        maximumVolume = amount("1.00")
    )
    private fun risk() = RiskApproval(
        approved = true,
        accountMode = AccountMode.HEDGING,
        maxVolumePerPosition = amount("0.20"),
        maxOpenPositions = 4,
        maxAggregateVolume = amount("0.50")
    )
    private fun completeCycle(id: String, rejected: EngineName? = null) {
        assertTrue(coordinator.beginCycle(id))
        EngineName.entries.forEach { engine ->
            val approval = if (engine == rejected) EngineApproval.REJECT else EngineApproval.APPROVE
            assertEquals(
                EngineSubmissionStatus.ACCEPTED,
                coordinator.submitReport(id, report(engine, approval))
            )
        }
    }

    @Test
    fun completeUnanimousCycleCanReachSizedRiskAuthorization() {
        completeCycle("COORD-APPROVED")
        val result = coordinator.authorize(
            "COORD-APPROVED", PositionSide.LONG, "COORD-P1",
            sizing(), risk(), PositionBook()
        )
        assertTrue(result.authorized)
        assertEquals(amount("0.2"), result.approvedVolume)
    }

    @Test
    fun incompleteCycleCannotReachRiskAuthorization() {
        assertTrue(coordinator.beginCycle("COORD-INCOMPLETE"))
        EngineName.entries.take(5).forEach {
            coordinator.submitReport("COORD-INCOMPLETE", report(it))
        }

        val result = coordinator.authorize(
            "COORD-INCOMPLETE", PositionSide.LONG, "COORD-P2",
            sizing(), risk(), PositionBook()
        )
        assertFalse(result.authorized)
        assertEquals(AuthorizationRejection.ENGINE_REVIEW_FAILED, result.rejection)
    }

    @Test
    fun rejectedSealedCycleCannotReachRiskAuthorization() {
        completeCycle("COORD-REJECTED", EngineName.SNIPER)
        val result = coordinator.authorize(
            "COORD-REJECTED", PositionSide.SHORT, "COORD-P3",
            sizing(), risk(), PositionBook()
        )
        assertFalse(result.authorized)
        assertEquals(AuthorizationRejection.ENGINE_REVIEW_FAILED, result.rejection)
    }

    @Test
    fun unknownCycleCannotReachRiskAuthorization() {
        val result = coordinator.authorize(
            "NO-SUCH-CYCLE", PositionSide.LONG, "COORD-P4",
            sizing(), risk(), PositionBook()
        )
        assertFalse(result.authorized)
        assertEquals(AuthorizationRejection.ENGINE_REVIEW_FAILED, result.rejection)
    }

    @Test
    fun engineApprovalDoesNotBypassRiskGateOrMutatePositionBook() {
        completeCycle("COORD-RISK")
        val book = PositionBook()
        val result = coordinator.authorize(
            "COORD-RISK", PositionSide.LONG, "COORD-P5",
            sizing(), risk().copy(approved = false), book
        )
        assertFalse(result.authorized)
        assertEquals(AuthorizationRejection.RISK_NOT_APPROVED, result.rejection)
        assertTrue(book.openPositions.isEmpty())
    }

    @Test
    fun sealedCycleRejectsLateEngineSubmission() {
        completeCycle("COORD-SEALED")
        assertEquals(
            EngineSubmissionStatus.CYCLE_SEALED,
            coordinator.submitReport("COORD-SEALED", report(EngineName.FLOW))
        )
    }
}
