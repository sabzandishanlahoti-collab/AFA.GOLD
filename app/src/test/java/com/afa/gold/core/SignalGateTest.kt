package com.afa.gold.core

import com.afa.gold.broker.Quote
import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class SignalGateTest {
    private val gate = SignalGate()
    private val reports = EngineName.entries.map {
        EngineReport(it, "${it.name} confirms setup", isValid = true, approval = EngineApproval.APPROVE)
    }
    private val quote = Quote("XAUUSD", 2000.0, 2000.2, 10_000L)

    private fun candidate(
        side: PositionSide = PositionSide.LONG,
        entry: String = "2000.2",
        stop: String = "1998.2",
        target: String = "2004.2",
        created: Long = 10_000L,
        expires: Long = 40_000L
    ) = SignalCandidate(
        "XAUUSD", side, BigDecimal(entry), BigDecimal(stop), BigDecimal(target),
        created, expires, "Test strategy rationale"
    )

    @Test fun unanimousFreshLongCandidateIsPublished() {
        val result = gate.evaluate(reports, candidate(), quote, nowMillis = 12_000L)
        assertTrue(result.accepted)
        assertEquals(0, result.rewardToRisk!!.compareTo(BigDecimal("2")) )
    }

    @Test fun missingEngineApprovalBlocksSignal() {
        val result = gate.evaluate(reports.dropLast(1), candidate(), quote, nowMillis = 12_000L)
        assertEquals(SignalRejection.ENGINE_CONSENSUS_FAILED, result.rejection)
    }

    @Test fun rejectedEngineBlocksSignal() {
        val changed = reports.toMutableList().also {
            it[0] = it[0].copy(approval = EngineApproval.REJECT)
        }
        val result = gate.evaluate(changed, candidate(), quote, nowMillis = 12_000L)
        assertEquals(SignalRejection.ENGINE_CONSENSUS_FAILED, result.rejection)
    }

    @Test fun staleQuoteBlocksSignal() {
        val stale = quote.copy(timestampMillis = 1L)
        val result = gate.evaluate(reports, candidate(), stale, nowMillis = 12_000L)
        assertEquals(SignalRejection.INVALID_MARKET_QUOTE, result.rejection)
    }

    @Test fun longMustUseCurrentAsk() {
        val result = gate.evaluate(reports, candidate(entry = "2000.0"), quote, nowMillis = 12_000L)
        assertEquals(SignalRejection.ENTRY_NOT_CURRENT_EXECUTABLE_PRICE, result.rejection)
    }

    @Test fun expiredSignalIsRejected() {
        val result = gate.evaluate(reports, candidate(expires = 11_000L), quote, nowMillis = 12_000L)
        assertEquals(SignalRejection.SIGNAL_EXPIRED, result.rejection)
    }

    @Test fun poorRewardRiskIsRejected() {
        val result = gate.evaluate(
            reports, candidate(stop = "1998.2", target = "2001.0"), quote, nowMillis = 12_000L
        )
        assertEquals(SignalRejection.INSUFFICIENT_REWARD_TO_RISK, result.rejection)
    }

    @Test fun shortUsesBidAndDirectionalLevels() {
        val result = gate.evaluate(
            reports,
            candidate(PositionSide.SHORT, entry = "2000.0", stop = "2002.0", target = "1996.0"),
            quote,
            nowMillis = 12_000L
        )
        assertTrue(result.accepted)
    }

    @Test fun noCandidateNeverCreatesSignal() {
        val result = gate.evaluate(reports, null, quote, nowMillis = 12_000L)
        assertEquals(SignalRejection.NO_CANDIDATE, result.rejection)
    }
}
