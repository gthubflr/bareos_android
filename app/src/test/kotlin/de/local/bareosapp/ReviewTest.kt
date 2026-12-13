package de.local.bareosapp

import de.local.bareos.core.api.JobsApi
import de.local.bareos.core.api.LogLine
import de.local.bareos.core.protocol.Connection
import de.local.bareos.core.session.DirectorSession
import de.local.bareosapp.ui.Load
import de.local.bareosapp.ui.Loader
import de.local.bareosapp.ui.dashboard.loadDashboard
import de.local.bareosapp.ui.jobs.LogPager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewTest {
    @Test fun parallelLoadingNeverDuplicatesLogLines() = runTest {
        val all = (1..1200).map { LogLine("t", "$it") }
        val pager = LogPager { limit, offset -> delay(10); all.drop(offset).take(limit) }
        // jeder Tastendruck in der Suche stoesst das Laden erneut an
        repeat(5) { launch { pager.loadAll() } }
        launch { pager.loadMore() }
        advanceUntilIdle()
        assertEquals(all, pager.lines)
    }

    @Test fun lateResultForAnOldQueryIsDropped() = runTest {
        var value = 1
        val loader = Loader(this) { value }
        loader.refresh(); advanceUntilIdle()
        val stamp = loader.generation
        value = 2
        loader.reload(); advanceUntilIdle()
        loader.set(99, stamp)
        assertEquals(2, (loader.state.value as Load.Data).value)
        loader.set(3, loader.generation)
        assertEquals(3, (loader.state.value as Load.Data).value)
    }

    @Test fun dashboardWorksWithoutOptionalRights() = runBlocking {
        val session = DirectorSession {
            object : Connection {
                override fun exec(command: String) = when {
                    command.startsWith("list jobtotals") || command.startsWith("llist jobs last") -> "${command.substringBefore(' ')}: is an invalid command.\n"
                    command.startsWith(".api") -> ""
                    else -> """{"result":{"jobs":[{"jobid":"1","jobstatus":"T"}]}}"""
                }
                override fun close() {}
            }
        }
        val d = loadDashboard(JobsApi(session))
        assertNull(d.totals)
        assertTrue(d.lastPerJob.isEmpty())
        assertEquals(1, d.lastDay.ok)
    }
}
