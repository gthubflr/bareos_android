package de.local.bareosapp.ui.resources

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.local.bareos.core.api.ChangerOp
import de.local.bareos.core.api.Slot
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*

@Composable
fun StoragesScreen(onBack: () -> Unit, onStatus: (String) -> Unit, onChanger: (String) -> Unit) {
    ResourceScreen("Storages", holder("storages") { AppGraph.resources().storages() }, onBack) { list ->
        TextList {
            items(list.size) { i ->
                val s = list[i]
                Item(
                    s.name,
                    (if (s.autochanger) "Autochanger" else "Einzellaufwerk") + if (s.enabled) "" else " · deaktiviert",
                    trailing = if (s.autochanger) ({ TextButton({ onChanger(s.name) }) { Text("Wechsler") } }) else null,
                    onClick = { onStatus(s.name) },
                )
            }
        }
    }
}

private enum class Op(val title: String) {
    MOUNT("Einlegen (mount)"), UNMOUNT("Auswerfen (unmount)"), RELEASE("Freigeben (release)"), LABEL("Beschriften (label barcodes)"),
    IMPORT("Importieren"), EXPORT("Exportieren"), MOVE("Verschieben"), UPDATE("Slots neu einlesen"),
}

@Composable
fun ChangerScreen(storage: String, onBack: () -> Unit) {
    val h = holder("changer-$storage") { AppGraph.resources().slots(storage) to AppGraph.resources().poolNames() }
    var op by remember { mutableStateOf<Op?>(null) }
    var menu by remember { mutableStateOf(false) }
    ResourceScreen("Wechsler $storage", h, onBack) { (slots, pools) ->
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(horizontal = 12.dp)) {
                Button({ menu = true }, Modifier.fillMaxWidth()) { Text("Aktion …") }
                DropdownMenu(menu, { menu = false }) {
                    Op.entries.forEach { o -> DropdownMenuItem({ Text(o.title) }, { menu = false; op = o }) }
                }
            }
            TextList { items(slots.size) { i -> SlotItem(slots[i]) } }
        }
        op?.let { chosen ->
            OperationDialog(chosen, pools, { op = null }) { command ->
                h.runner.start { AppGraph.resources().changer(storage, command).trim().ifBlank { "Befehl ausgeführt." }.take(2000) }
            }
        }
    }
}

@Composable
private fun SlotItem(s: Slot) {
    val kind = when (s.type) { "drive" -> "Laufwerk"; "import_slot" -> "Import/Export"; else -> "Slot" }
    val info = if (!s.full) "leer" else listOfNotNull(
        s.volume.ifBlank { null }, s.status.ifBlank { null }, s.pool.ifBlank { null }?.let { "Pool $it" },
        s.loaded.takeIf { s.type == "drive" && it > 0 }?.let { "aus Slot $it" },
    ).joinToString(" · ")
    Item("$kind ${s.number}", info)
}

@Composable
private fun OperationDialog(op: Op, pools: List<String>, onDismiss: () -> Unit, run: (ChangerOp) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var drive by remember { mutableStateOf("0") }
    var pool by remember { mutableStateOf<String?>(null) }
    var encrypt by remember { mutableStateOf(false) }
    val list = Regex("""\d+([,-]\d+)*""")
    val d = drive.toIntOrNull()
    val command: ChangerOp? = when (op) {
        Op.MOUNT -> first.toIntOrNull()?.let { slot -> d?.let { ChangerOp.Mount(slot, it) } }
        Op.UNMOUNT -> d?.let { ChangerOp.Unmount(it) }
        Op.RELEASE -> d?.let { ChangerOp.Release(it) }
        Op.LABEL -> pool?.let { p -> d?.takeIf { first.isBlank() || list.matches(first) }?.let { ChangerOp.Label(p, it, first.ifBlank { null }, encrypt) } }
        Op.IMPORT -> if ((first.isBlank() || list.matches(first)) && (second.isBlank() || list.matches(second))) ChangerOp.Import(first.ifBlank { null }, second.ifBlank { null }) else null
        Op.EXPORT -> if (list.matches(first)) ChangerOp.Export(first) else null
        Op.MOVE -> if (list.matches(first) && list.matches(second)) ChangerOp.Move(first, second) else null
        Op.UPDATE -> ChangerOp.UpdateSlots
    }
    @Composable fun field(label: String, value: String, change: (String) -> Unit) =
        OutlinedTextField(value, change, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(op.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when (op) {
                    Op.MOUNT -> { field("Slot", first) { first = it }; field("Laufwerk", drive) { drive = it } }
                    Op.UNMOUNT, Op.RELEASE -> field("Laufwerk", drive) { drive = it }
                    Op.LABEL -> {
                        Choice("Pool", pool, pools) { pool = it }
                        field("Laufwerk", drive) { drive = it }
                        field("Slots (leer = alle)", first) { first = it }
                        Row { Checkbox(encrypt, { encrypt = it }); Text("Verschlüsseln", Modifier.padding(top = 12.dp)) }
                    }
                    Op.IMPORT -> { field("Import-Slots (optional)", first) { first = it }; field("Ziel-Slots (optional)", second) { second = it } }
                    Op.EXPORT -> field("Slots (z.B. 1,3-5)", first) { first = it }
                    Op.MOVE -> { field("Von Slot", first) { first = it }; field("Nach Slot", second) { second = it } }
                    Op.UPDATE -> Text("Der Director liest den Inhalt aller Slots neu ein.")
                }
            }
        },
        confirmButton = { TextButton({ command?.let(run); onDismiss() }, enabled = command != null) { Text("Ausführen") } },
        dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } },
    )
}
