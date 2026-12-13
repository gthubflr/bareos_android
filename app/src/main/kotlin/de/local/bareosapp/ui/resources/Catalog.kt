package de.local.bareosapp.ui.resources

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.local.bareos.core.api.Volume
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*

private fun days(seconds: Long) = "${seconds / 86400} Tage"

private fun Volume.info() = listOfNotNull(
    "$status · ${formatBytes(bytes)} · $jobs Jobs", pool.ifBlank { null }?.let { "Pool $it" },
    lastWritten.ifBlank { null }?.let { "zuletzt $it" },
).joinToString("\n")

@Composable
fun PoolsScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    ResourceScreen("Pools", holder("pools") { AppGraph.resources().pools() }, onBack) { list ->
        TextList {
            items(list.size) { i ->
                val p = list[i]
                Item(p.name, "${p.type} · ${p.volumes} Volumes (max. ${if (p.maxVolumes == 0L) "∞" else p.maxVolumes}) · ${days(p.retentionSeconds)}", onClick = { onOpen(p.name) })
            }
        }
    }
}

@Composable
fun VolumesScreen(pool: String?, onBack: () -> Unit, onOpen: (String) -> Unit) {
    ResourceScreen(pool?.let { "Pool $it" } ?: "Volumes", holder("volumes-$pool") { AppGraph.resources().volumes(pool) }, onBack) { list ->
        TextList {
            if (list.isEmpty()) item { Text("Keine Volumes.", Modifier.padding(16.dp)) }
            items(list.size) { i -> Item(list[i].name, list[i].info(), onClick = { onOpen(list[i].name) }) }
        }
    }
}

@Composable
fun VolumeScreen(name: String, onBack: () -> Unit, onJob: (Long) -> Unit) {
    val h = holder("volume-$name") { AppGraph.resources().volume(name) to AppGraph.resources().volumeJobs(name) }
    ResourceScreen(name, h, onBack) { (v, jobs) ->
        TextList {
            if (v != null) item {
                Item(
                    v.status,
                    listOf(
                        "Pool: ${v.pool}", "Medientyp: ${v.mediaType}", "Belegt: ${formatBytes(v.bytes)}", "Jobs: ${v.jobs}",
                        "Zuletzt beschrieben: ${v.lastWritten.ifBlank { "nie" }}", "Aufbewahrung: ${days(v.retentionSeconds)}",
                        "Slot: ${v.slot}" + if (v.inChanger) " (im Wechsler)" else "", if (v.enabled) "aktiv" else "deaktiviert",
                    ).joinToString("\n"),
                )
            }
            items(jobs.size) { i -> JobCard(jobs[i]) { onJob(jobs[i].id) } }
        }
    }
}

@Composable
fun FilesetsScreen(onBack: () -> Unit) {
    var open by remember { mutableStateOf<Long?>(null) }
    val h = holder("filesets") { AppGraph.resources().filesets() }
    ResourceScreen("FileSets", h, onBack) { list ->
        val chosen = list.firstOrNull { it.id == open }
        if (chosen != null) {
            androidx.activity.compose.BackHandler { open = null }
            MonoText("${chosen.name} (${chosen.created})\n\n${chosen.text}")
        } else TextList {
            items(list.size) { i -> Item(list[i].name, "Stand ${list[i].created}", onClick = { open = list[i].id }) }
        }
    }
}
