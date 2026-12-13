package de.local.bareosapp

import de.local.bareos.core.api.Job
import de.local.bareos.core.api.LogLine
import de.local.bareos.core.session.BareosError
import de.local.bareosapp.ui.*
import de.local.bareosapp.ui.dashboard.countByState
import de.local.bareosapp.ui.jobs.LogPager
import de.local.bareosapp.ui.jobs.isProblem
import de.local.bareosapp.ui.restore.Selection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LogicTest {
    private fun job(status: Char) = Job(1, "a", "c", "B", "F", status, null, null, 0, 0, 0)

    @Test fun failedReloadKeepsOldData() = runTest {
        var fail = false
        val loader = Loader(this) { if (fail) throw BareosError.Unreachable() else 42 }
        loader.refresh(); advanceUntilIdle()
        fail = true
        loader.refresh(); advanceUntilIdle()
        val s = loader.state.value as Load.Data
        assertEquals(42, s.value)
        assertTrue(s.error is BareosError.Unreachable)
    }

    @Test fun unexpectedExceptionNeverEscapes() = runTest {
        val loader = Loader<Int>(this) { error("kaputt") }
        loader.refresh(); advanceUntilIdle()
        assertTrue((loader.state.value as Load.Failed).error is BareosError.BadResponse)
    }

    @Test fun secondStartWhileRunningIsIgnored() = runTest {
        val gate = CompletableDeferred<Unit>()
        var runs = 0
        val runner = ActionRunner(this)
        runner.start { runs++; gate.await(); "ok" }
        runner.start { runs++; "nochmal" }
        advanceUntilIdle()
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(1, runs)
        assertEquals(ActionState.Done("ok"), runner.state.value)
        // erst nach Bestaetigung der Meldung wieder moeglich
        runner.start { runs++; "x" }; advanceUntilIdle()
        assertEquals(1, runs)
        runner.reset(); runner.start { runs++; "y" }; advanceUntilIdle()
        assertEquals(2, runs)
    }

    @Test fun outcomeUnknownPointsToJobList() = runTest {
        val runner = ActionRunner(this)
        runner.start { throw BareosError.OutcomeUnknown("run job=x") }
        advanceUntilIdle()
        val message = (runner.state.value as ActionState.Failed).error.userMessage()
        assertTrue(message, message.contains("Jobliste"))
    }

    @Test fun dashboardCounts() {
        val c = countByState(listOf(job('T'), job('T'), job('W'), job('f'), job('E'), job('R'), job('C'), job('A')))
        assertEquals(2, c.ok); assertEquals(1, c.warning); assertEquals(2, c.failed)
        assertEquals(2, c.running); assertEquals(1, c.canceled)
    }

    @Test fun logLoadsInPagesAndCompletely() = runTest {
        val all = (1..1201).map { LogLine("t", "zeile $it") }
        val offsets = mutableListOf<Int>()
        val pager = LogPager { limit, offset -> offsets += offset; all.drop(offset).take(limit) }
        pager.loadMore()
        assertEquals(500, pager.lines.size); assertTrue(pager.hasMore)
        pager.loadAll()
        assertEquals(1201, pager.lines.size); assertFalse(pager.hasMore)
        assertEquals(listOf(0, 500, 1000), offsets)
    }

    @Test fun problemLines() {
        assertTrue(isProblem("bareos-dir JobId 1: Fatal error: x"))
        assertTrue(isProblem("Warning: y"))
        assertFalse(isProblem("  Non-fatal FD errors:    0\n  SD Errors:              0"))
        assertTrue(isProblem("Error: lib/bsock_tcp.cc"))
    }

    @Test fun selectionSurvivesFolderChangesAndVersionChoice() {
        var s = Selection()
        assertTrue(s.isEmpty)
        s = s.toggleFile("3/a", 10).toggleDir(7).toggleFile("4/a", 11)
        s = s.chooseVersion("3/a", 99)
        assertEquals(listOf(99L, 11L), s.fileIds)
        assertEquals(listOf(7L), s.dirIds)
        s = s.toggleFile("3/a", 10).toggleDir(7)
        assertEquals(listOf(11L), s.fileIds)
        assertTrue(s.dirIds.isEmpty())
    }
}
