package de.local.bareos.core

import de.local.bareos.core.api.*
import de.local.bareos.core.session.DirectorSession
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class BackupFilterTest {
    private fun job(id: Long, level: String, start: String?) = Job(id, "j", "c", "B", level, 'T', start, null, 0, 0, 0)

    private val backups = listOf(
        job(12, "F", "2026-12-10 23:59:59"), job(11, "I", "2026-12-09 00:00:00"),
        job(7, "D", "2026-11-30 12:00:00"), job(3, "f", "2026-11-01 01:00:00"), job(1, "I", null),
    )
    private val storages = mapOf(12L to setOf("File"), 11L to setOf("File", "Tape"), 7L to setOf("Tape"))
    private fun ids(f: BackupFilter) = filterBackups(backups, f, storages).map { it.id }

    @Test fun emptyFilterKeepsEverything() = assertEquals(listOf(12L, 11L, 7L, 3L, 1L), ids(BackupFilter()))

    @Test fun byJobId() {
        assertEquals(listOf(7L), ids(BackupFilter(jobId = "7")))
        assertEquals(listOf(7L), ids(BackupFilter(jobId = " 7 ")))
        assertEquals(listOf(12L, 3L), ids(BackupFilter(jobId = "12, 3")))
        assertEquals(emptyList(), ids(BackupFilter(jobId = "999")))
    }

    @Test fun byLevelVirtualFullCountsAsFull() {
        assertEquals(listOf(12L, 3L), ids(BackupFilter(levels = setOf("F"))))
        assertEquals(listOf(11L, 7L, 1L), ids(BackupFilter(levels = setOf("I", "D"))))
    }

    @Test fun dateRangeIncludesBothDays() {
        assertEquals(listOf(12L, 11L), ids(BackupFilter(from = "2026-12-09", to = "2026-12-10")))
        assertEquals(listOf(11L, 7L, 3L), ids(BackupFilter(to = "2026-12-09")))
        assertEquals(listOf(12L), ids(BackupFilter(from = "2026-12-10")))
    }

    @Test fun byStorageAndCombined() {
        assertEquals(listOf(11L, 7L), ids(BackupFilter(storage = "Tape")))
        assertEquals(listOf(11L), ids(BackupFilter(storage = "Tape", levels = setOf("I"), from = "2026-12-01")))
    }

    @Test fun storagePerJobFromVolumes() = runBlocking {
        val s = DirectorSession {
            FakeConnection { cmd ->
                when (cmd) {
                    "list volumes" -> """{"result":{"volumes":{"full":[{"volumename":"A","storage":"File"}],"inc":[{"volumename":"B","storage":"Tape"},{"volumename":"C","storage":""}]}}}"""
                    "list jobmedia" -> """{"result":{"jobmedia":[{"jobid":"1","volumename":"A"},{"jobid":"1","volumename":"B"},{"jobid":"1","volumename":"B"},{"jobid":"2","volumename":"C"},{"jobid":"3","volumename":"weg"}]}}"""
                    else -> ""
                }
            }
        }
        assertEquals(mapOf(1L to setOf("File", "Tape")), RestoreApi(s).storagesByJob())
    }
}
