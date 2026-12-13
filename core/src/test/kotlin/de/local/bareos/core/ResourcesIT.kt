package de.local.bareos.core

import de.local.bareos.core.api.*
import de.local.bareos.core.session.BareosError
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class ResourcesIT {
    private fun live(block: suspend () -> Unit): Unit = runBlocking {
        if (itVersion != null) block() else println("uebersprungen (BAREOS_IT)")
    }

    @Test fun everyListDeliversData() = live {
        val api = ResourcesApi(itSession())
        assertEquals("bareos-fd", api.clients().single().name)
        assertContains(api.clientStatus("bareos-fd"), "bareos-fd")
        val schedules = api.schedules()
        assertTrue(schedules.any { it.runs.isNotEmpty() })
        api.scheduleStatus(schedules.first().name)
        assertTrue(api.jobResources().any { it.name == "slow-job" })
        val fileset = api.filesets().first { it.name == "TestData" }
        assertContains(fileset.text, "/srv/testdata")
        assertTrue(api.pools().any { it.name == "Full" })
        val volume = api.volumes(null).first()
        assertEquals(volume.name, api.volume(volume.name)!!.name)
        assertTrue(api.volumes(volume.pool).isNotEmpty())
        assertTrue(api.volumeJobs(volume.name).isNotEmpty())
        assertTrue(api.storages().any { it.name == "File" })
        assertContains(api.storageStatus("File"), "bareos-sd")
        api.slots("File")
        assertContains(api.directorStatus(), "bareos-dir")
        assertTrue(api.messages(limit = 5).size == 5)
        api.subscriptions()
    }

    @Test fun disableAndEnable() = live {
        val api = ResourcesApi(itSession())
        for ((kind, name, state) in listOf(
            Triple(EnableKind.JOB, "slow-job", suspend { api.jobResources().first { it.name == "slow-job" }.enabled }),
            Triple(EnableKind.CLIENT, "bareos-fd", suspend { api.clients().single().enabled }),
            Triple(EnableKind.SCHEDULE, "WeeklyCycle", suspend { api.schedules().first { it.name == "WeeklyCycle" }.enabled }),
        )) {
            api.setEnabled(kind, name, false)
            assertFalse(state(), "$kind")
            api.setEnabled(kind, name, true)
            assertTrue(state(), "$kind")
        }
    }

    @Test fun consolePromptCanBeCancelled() = live {
        val s = itSession()
        val reply = s.console("run")
        assertTrue(reply.awaitingInput, reply.text)
        s.console(".")
        assertContains(s.console("version").text, "Version: ")
    }
}
