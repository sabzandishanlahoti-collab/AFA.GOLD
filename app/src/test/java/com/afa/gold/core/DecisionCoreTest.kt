package com.afa.gold.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DecisionCoreTest {
    private val core = DecisionCore()
    private val validReports = EngineName.entries.map {
        EngineReport(it, "${it.name} report valid", true)
    }
    private val approvedReports = validReports.map {
        it.copy(approval = EngineApproval.APPROVE)
    }

    @Test
    fun completeValidReportsWithoutExplicitApprovalRequireReview() {
        assertEquals(Decision.REVIEW_REQUIRED, core.evaluate(validReports))
    }

    @Test
    fun everyEngineMustExplicitlyApproveBeforeRiskCheck() {
        assertEquals(Decision.APPROVED_FOR_RISK_CHECK, core.evaluate(approvedReports))
    }

    @Test
    fun oneRejectedEngineBlocksConsensus() {
        val rejected = approvedReports.toMutableList()
        rejected[2] = rejected[2].copy(approval = EngineApproval.REJECT)
        assertEquals(Decision.WAIT, core.evaluate(rejected))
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
        val invalid = approvedReports.toMutableList()
        invalid[2] = invalid[2].copy(isValid = false)
        assertEquals(Decision.WAIT, core.evaluate(invalid))
    }

    @Test
    fun blankSummaryFailsClosed() {
        val blank = approvedReports.toMutableList()
        blank[1] = blank[1].copy(summary = " ")
        assertEquals(Decision.WAIT, core.evaluate(blank))
    }

    @Test
    fun rejectionByAnyIndividualEngineBlocksConsensus() {
        EngineName.entries.forEach { engine ->
            val reports = approvedReports.map {
                if (it.engine == engine) it.copy(approval = EngineApproval.REJECT) else it
            }
            assertEquals("Rejected engine: $engine", Decision.WAIT, core.evaluate(reports))
        }
    }

    @Test
    fun pendingApprovalByAnyIndividualEnginePreventsRiskCheck() {
        EngineName.entries.forEach { engine ->
            val reports = approvedReports.map {
                if (it.engine == engine) it.copy(approval = EngineApproval.PENDING) else it
            }
            assertEquals("Pending engine: $engine", Decision.REVIEW_REQUIRED, core.evaluate(reports))
        }
    }

}
