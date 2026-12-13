package de.local.bareosapp.ui.restore

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.local.bareosapp.ui.Choice
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// Der Kalender rechnet in UTC.
private fun format(pattern: String) = SimpleDateFormat(pattern, Locale.GERMANY).apply { timeZone = TimeZone.getTimeZone("UTC") }
private fun toMillis(day: String?): Long? = day?.let { format("yyyy-MM-dd").parse(it)?.time }
private fun shown(day: String?) = toMillis(day)?.let { format("dd.MM.yyyy").format(Date(it)) } ?: "—"

private val LEVELS = listOf("F" to "Full", "D" to "Differential", "I" to "Incremental")

@Composable
fun BackupFilterPanel(vm: RestoreViewModel, found: Int, total: Int) {
    val f = vm.filter
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        OutlinedTextField(
            f.jobId, { text -> vm.filter = f.copy(jobId = text.filter { it.isDigit() || it == ',' || it == ' ' }) },
            Modifier.fillMaxWidth(), singleLine = true, label = { Text("JobId (mehrere mit Komma)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LEVELS.forEach { (code, label) ->
                FilterChip(
                    code in f.levels,
                    { vm.filter = f.copy(levels = if (code in f.levels) f.levels - code else f.levels + code) },
                    { Text(label, maxLines = 1) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DayButton("Von", f.from, Modifier.weight(1f)) { vm.filter = vm.filter.copy(from = it) }
            DayButton("Bis", f.to, Modifier.weight(1f)) { vm.filter = vm.filter.copy(to = it) }
        }
        val names = vm.storages?.values?.flatten()?.distinct()?.sorted().orEmpty()
        Choice("Storage", f.storage, names, if (vm.storages == null && vm.storageError == null) "wird geladen …" else "Alle") {
            vm.filter = vm.filter.copy(storage = it)
        }
        vm.storageError?.let { Text("Storages nicht verfügbar: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (f.storage != null) Text(
            "Backups ohne eigene Daten (0 Dateien) liegen auf keinem Storage und werden hier nicht gezeigt.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row {
            Text("$found von $total Backups", Modifier.weight(1f).padding(top = 14.dp), style = MaterialTheme.typography.bodySmall)
            TextButton({ vm.filter = vm.filter.copy(jobId = "", levels = emptySet(), from = null, to = null, storage = null) }, enabled = f.active) {
                Text("Zurücksetzen")
            }
        }
        HorizontalDivider()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayButton(label: String, day: String?, modifier: Modifier, onChange: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }, modifier) { Text("$label: ${shown(day)}", maxLines = 1) }
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = toMillis(day))
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({
                    onChange(state.selectedDateMillis?.let { format("yyyy-MM-dd").format(Date(it)) })
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton({ onChange(null); open = false }) { Text("Ohne") } },
        ) { DatePicker(state, title = { Text("$label-Datum", Modifier.padding(start = 24.dp, top = 16.dp)) }) }
    }
}
