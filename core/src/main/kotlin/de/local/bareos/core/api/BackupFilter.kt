package de.local.bareos.core.api

/** Suchmaske der Backup-Liste im Restore. Leere Felder filtern nicht. Daten als JJJJ-MM-TT. */
data class BackupFilter(
    val jobId: String = "",
    val levels: Set<String> = emptySet(),
    val from: String? = null,
    val to: String? = null,
    val storage: String? = null,
) {
    val active get() = this != BackupFilter()
    val jobIds: Set<Long> get() = jobId.split(',', ' ').mapNotNull { it.trim().toLongOrNull() }.toSet()
}

fun filterBackups(backups: List<Job>, f: BackupFilter, storages: Map<Long, Set<String>>): List<Job> {
    val ids = f.jobIds
    return backups.filter { job ->
        val day = job.start?.take(10)
        // VirtualFull ("f") zaehlt als Full
        val level = if (job.level == "f") "F" else job.level
        (ids.isEmpty() || job.id in ids) &&
            (f.levels.isEmpty() || level in f.levels) &&
            (f.from == null || (day != null && day >= f.from)) &&
            (f.to == null || (day != null && day <= f.to)) &&
            (f.storage == null || f.storage in storages[job.id].orEmpty())
    }
}
