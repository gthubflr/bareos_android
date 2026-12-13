package de.local.bareosapp.ui.resources

import androidx.compose.material3.*
import androidx.compose.runtime.*
import de.local.bareos.core.api.EnableKind
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.Confirm
import de.local.bareosapp.ui.TextList

private data class Toggle(val name: String, val enabled: Boolean, val info: String)

/** Liste mit Schalter; Umschalten fragt immer nach. */
@Composable
private fun ToggleScreen(title: String, kind: EnableKind, onBack: () -> Unit, onOpen: ((String) -> Unit)?, load: suspend () -> List<Toggle>) {
    val h = holder("toggle-$kind", load)
    var pending by remember { mutableStateOf<Toggle?>(null) }
    ResourceScreen(title, h, onBack) { list ->
        TextList {
            items(list.size) { i ->
                val t = list[i]
                Item(
                    t.name,
                    (if (t.enabled) "aktiv" else "deaktiviert") + if (t.info.isBlank()) "" else "\n${t.info}",
                    trailing = { Switch(t.enabled, { pending = t }) },
                    onClick = onOpen?.let { open -> { open(t.name) } },
                )
            }
        }
    }
    pending?.let { t ->
        val verb = if (t.enabled) "Deaktivieren" else "Aktivieren"
        Confirm(
            "$verb?", t.name, verb,
            onConfirm = {
                h.runner.start {
                    AppGraph.resources().setEnabled(kind, t.name, !t.enabled)
                    "${t.name}: ${if (t.enabled) "deaktiviert" else "aktiviert"}.\nGilt bis zum Neuladen der Director-Konfiguration."
                }
            },
            onDismiss = { pending = null },
        )
    }
}

@Composable
fun ClientsScreen(onBack: () -> Unit, onOpen: (String) -> Unit) = ToggleScreen("Clients", EnableKind.CLIENT, onBack, onOpen) {
    AppGraph.resources().clients().map { Toggle(it.name, it.enabled, it.uname) }
}

@Composable
fun SchedulesScreen(onBack: () -> Unit, onOpen: (String) -> Unit) = ToggleScreen("Zeitpläne", EnableKind.SCHEDULE, onBack, onOpen) {
    AppGraph.resources().schedules().map { Toggle(it.name, it.enabled, it.runs.joinToString("\n")) }
}

@Composable
fun JobDefinitionsScreen(onBack: () -> Unit) = ToggleScreen("Job-Definitionen", EnableKind.JOB, onBack, null) {
    AppGraph.resources().jobResources().map { Toggle(it.name, it.enabled, "") }
}
