package com.afa.gold.core

import org.junit.Assert.*
import org.junit.Test

class EngineApprovalBoardTest {
    private val board = EngineApprovalBoard()
    private fun report(engine: EngineName, approval: EngineApproval = EngineApproval.APPROVE) =
        EngineReport(engine, "${engine.name} cycle report", true, approval)

    @Test
    fun cycleStartsEmptyAndWaitsForAllSixEngines() {
        assertTrue(board.beginCycle("CYCLE-1"))
        val first = board.submit("CYCLE-1", report(EngineName.FLOW))
        assertEquals(EngineSubmissionStatus.ACCEPTED, first)

        val snapshot = board.snapshot("CYCLE-1")!!
        assertEquals(5, snapshot.missingEngines.size)
        assertEquals(Decision.WAIT, snapshot.decision)
    }

    @Test
    fun allSixExplicitApprovalsProduceRiskCheckDecision() {
        board.beginCycle("CYCLE-2")
        EngineName.entries.forEach { engine ->
            assertEquals(
                EngineSubmissionStatus.ACCEPTED,
                board.submit("CYCLE-2", report(engine))
            )
        }

        val snapshot = board.snapshot("CYCLE-2")!!
        assertTrue(snapshot.missingEngines.isEmpty())
        assertEquals(Decision.APPROVED_FOR_RISK_CHECK, snapshot.decision)
    }

    @Test
    fun duplicateEngineCannotReplaceItsFirstReport() {
        board.beginCycle("CYCLE-3")
        board.submit("CYCLE-3", report(EngineName.RISK, EngineApproval.REJECT))

        val duplicate = board.submit("CYCLE-3", report(EngineName.RISK, EngineApproval.APPROVE))
        assertEquals(EngineSubmissionStatus.DUPLICATE_ENGINE, duplicate)
        assertEquals(Decision.WAIT, board.snapshot("CYCLE-3")!!.decision)
    }

    @Test
    fun reportsFromPreviousCycleAreRejected() {
        board.beginCycle("CYCLE-OLD")
        board.submit("CYCLE-OLD", report(EngineName.FLOW))
        board.beginCycle("CYCLE-NEW")

        assertEquals(
            EngineSubmissionStatus.WRONG_CYCLE,
            board.submit("CYCLE-OLD", report(EngineName.LIQUIDITY))
        )
        assertEquals(6, board.snapshot("CYCLE-NEW")!!.missingEngines.size)
    }

    @Test
    fun startingNewCycleClearsAllPriorEngineReports() {
        board.beginCycle("CYCLE-A")
        EngineName.entries.forEach { board.submit("CYCLE-A", report(it)) }
        assertEquals(Decision.APPROVED_FOR_RISK_CHECK, board.snapshot("CYCLE-A")!!.decision)

        board.beginCycle("CYCLE-B")
        val snapshot = board.snapshot("CYCLE-B")!!
        assertEquals(6, snapshot.missingEngines.size)
        assertEquals(Decision.WAIT, snapshot.decision)
    }

    @Test
    fun blankCycleIdCannotStart() {
        assertFalse(board.beginCycle("  "))
        assertNull(board.snapshot("  "))
    }

    @Test
    fun completedCycleIsSealedAgainstFurtherReports() {
        board.beginCycle("CYCLE-SEALED")
        EngineName.entries.forEach { board.submit("CYCLE-SEALED", report(it)) }

        assertEquals(
            EngineSubmissionStatus.CYCLE_SEALED,
            board.submit("CYCLE-SEALED", report(EngineName.FLOW))
        )
        assertEquals(Decision.APPROVED_FOR_RISK_CHECK, board.snapshot("CYCLE-SEALED")!!.decision)
    }

    @Test
    fun rejectedCompleteCycleCannotBeChangedByLateApproval() {
        board.beginCycle("CYCLE-REJECT")
        EngineName.entries.forEach { engine ->
            board.submit(
                "CYCLE-REJECT",
                report(engine, if (engine == EngineName.RISK) EngineApproval.REJECT else EngineApproval.APPROVE)
            )
        }

        assertEquals(
            EngineSubmissionStatus.CYCLE_SEALED,
            board.submit("CYCLE-REJECT", report(EngineName.RISK, EngineApproval.APPROVE))
        )
        assertEquals(Decision.WAIT, board.snapshot("CYCLE-REJECT")!!.decision)
    }


    @Test
    fun sealedCycleIdCannotBeReusedToResetEngineApprovals() {
        val board = EngineApprovalBoard()
        assertTrue(board.beginCycle("ONE-TIME-CYCLE"))
        EngineName.entries.forEach { engine ->
            assertEquals(
                EngineSubmissionStatus.ACCEPTED,
                board.submit("ONE-TIME-CYCLE", report(engine, EngineApproval.APPROVE))
            )
        }

        assertFalse(board.beginCycle("ONE-TIME-CYCLE"))
        val snapshot = board.snapshot("ONE-TIME-CYCLE")
        assertNotNull(snapshot)
        assertTrue(snapshot!!.missingEngines.isEmpty())
        assertEquals(Decision.APPROVED_FOR_RISK_CHECK, snapshot.decision)
    }

    @Test
    fun previouslyUsedCycleIdCannotBeReplayedAfterStartingAnotherCycle() {
        val board = EngineApprovalBoard()
        assertTrue(board.beginCycle("CYCLE-A"))
        assertTrue(board.beginCycle("CYCLE-B"))

        assertFalse(board.beginCycle("CYCLE-A"))
        assertNull(board.snapshot("CYCLE-A"))
        assertNotNull(board.snapshot("CYCLE-B"))
    }
}
