package de.local.bareosapp.ui.resources

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import de.local.bareos.core.api.FilesetConfig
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
    var open by remember { mutableStateOf<String?>(null) }
    val names = holder("filesetnames") { AppGraph.resources().filesetNames() }
    val name = open
    if (name != null) {
        androidx.activity.compose.BackHandler { open = null }
        var catalog by remember(name) { mutableStateOf(false) }
        if (catalog) FilesetCatalogScreen(name, { catalog = false }) else {
            val config = holder("fileset-$name") { AppGraph.resources().filesetConfig(name) }
            ResourceScreen("FileSet $name", config, { open = null }) { FilesetView(it) { catalog = true } }
        }
    } else ResourceScreen("FileSets", names, onBack) { list ->
        TextList {
            items(list.size) { i -> Item(list[i], "Include- und Exclude-Pfade anzeigen", onClick = { open = list[i] }) }
            if (list.isEmpty()) item { Text("Keine FileSets sichtbar.", Modifier.padding(16.dp)) }
        }
    }
}

@Composable
private fun FilesetView(c: FilesetConfig, onCatalog: () -> Unit) {
    var raw by remember { mutableStateOf(false) }
    TextList {
        c.description?.takeIf { it.isNotBlank() }?.let { item { Text(it, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall) } }
        item { Text("Wird gesichert (${c.includedPaths.size})", Modifier.padding(12.dp, 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        if (c.includedPaths.isEmpty()) item { Text("Keine Include-Einträge.", Modifier.padding(horizontal = 12.dp)) }
        c.includes.forEachIndexed { n, block ->
            if (c.includes.size > 1) item { Text("Include-Block ${n + 1}", Modifier.padding(12.dp, 6.dp), style = MaterialTheme.typography.labelMedium) }
            items(block.entries.size) { i ->
                val e = block.entries[i]
                val list = e.listFile
                ListItem(
                    headlineContent = { Text(list?.path ?: e.value, fontFamily = FontFamily.Monospace, fontSize = 13.sp) },
                    supportingContent = when {
                        list != null -> ({ Text(
                            (if (list.program) "Programm, dessen Ausgabe die Pfade liefert" else "Liste mit Pfaden") +
                                ", ausgeführt/gelesen auf dem ${if (list.onClient) "Client" else "Director-Server"}. Den Inhalt kann die App nicht lesen.",
                        ) })
                        e.kind == "File" -> null
                        else -> ({ Text(e.kind) })
                    },
                )
                HorizontalDivider()
            }
            if (block.options.isNotEmpty()) item {
                Text(
                    "Optionen: " + block.options.joinToString(" | ") { it.settings.joinToString(", ") },
                    Modifier.padding(12.dp, 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (c.includedPaths.any { it.listFile != null }) item {
            OutlinedButton(onCatalog, Modifier.padding(horizontal = 12.dp)) { Text("Zuletzt gesichert (Katalog)") }
        }
        item { Text("Wird nicht gesichert (${c.excludedPaths.size})", Modifier.padding(12.dp, 12.dp, 12.dp, 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        if (c.excludedPaths.isEmpty()) item { Text("Keine Exclude-Liste. Ausnahmen können aber in den Optionen stehen (Exclude = yes, Wildcards).", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall) }
        items(c.excludedPaths.size) { i -> ListItem(headlineContent = { Text(c.excludedPaths[i].value, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }); HorizontalDivider() }
        item { TextButton({ raw = !raw }) { Text(if (raw) "Originaltext ausblenden" else "Originaltext anzeigen") } }
        if (raw) item { SelectionContainer { Text(c.raw, Modifier.padding(12.dp), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp) } }
    }
}
