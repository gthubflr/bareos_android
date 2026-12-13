package de.local.bareos.core

import de.local.bareos.core.api.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class BackupFilterIT {
    @Test fun storageOfRealBackups(): Unit = runBlocking {
        if (itVersion == null) return@runBlocking println("uebersprungen")
        val api = RestoreApi(itSession())
        val backups = api.backups("bareos-fd")
        val storages = api.storagesByJob()
        // Backups ohne eigene Daten (z.B. leeres Inkrement) liegen auf keinem Volume.
        val withData = backups.filter { it.files > 0 }
        assertEquals(setOf("File"), storages[withData.first().id])
        assertEquals(withData.map { it.id }, filterBackups(backups, BackupFilter(storage = "File"), storages).map { it.id })
        val full = filterBackups(backups, BackupFilter(levels = setOf("F")), storages)
        assertTrue(full.isNotEmpty() && full.all { it.level == "F" })
        assertEquals(1, filterBackups(backups, BackupFilter(jobId = "1"), storages).size)
        val day = backups.first().start!!.take(10)
        assertTrue(filterBackups(backups, BackupFilter(from = day, to = day), storages).isNotEmpty())
    }
}
