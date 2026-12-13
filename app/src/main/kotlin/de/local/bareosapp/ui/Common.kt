package de.local.bareosapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.local.bareos.core.api.Job
import java.util.Locale

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB", "PB")
    var v = bytes / 1024.0
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return String.format(Locale.GERMANY, "%.1f %s", v, units[i])
}

fun formatCount(n: Long): String = String.format(Locale.GERMANY, "%,d", n)

fun statusText(s: Char) = when (s) {
    'T' -> "OK"
    'W' -> "Warnungen"
    'f' -> "Fatal"
    'E' -> "Fehler"
    'e' -> "Fehler"
    'A' -> "Abgebrochen"
    'R' -> "Läuft"
    'C' -> "Wartet"
    'F', 'S', 'm', 'M', 's', 'j', 'c', 'd', 't', 'p' -> "Wartet"
    'I' -> "Unvollständig"
    'D' -> "Abweichungen"
    'B' -> "Blockiert"
    'a', 'i' -> "Schreibt Daten"
    else -> "Status $s"
}

fun statusColor(s: Char): Color = when (s) {
    'T' -> StatusColors.ok
    'W', 'D', 'I' -> StatusColors.warning
    'f', 'E', 'e' -> StatusColors.failed
    'A' -> StatusColors.canceled
    else -> StatusColors.running
}

fun levelText(l: String) = when (l) {
    "F" -> "Full"
    "I" -> "Inkr."
    "D" -> "Diff."
    "f" -> "VFull"
    else -> l
}

@Composable
fun StatusChip(status: Char) {
    Text(
        statusText(status),
        color = Color.White,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        modifier = Modifier.background(statusColor(status), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
fun JobCard(job: Job, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(job.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(8.dp))
                StatusChip(job.status)
            }
            Text(
                "#${job.id} · ${job.client} · ${levelText(job.level)}",
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${job.start ?: "noch nicht gestartet"} · ${formatBytes(job.bytes)} · ${formatCount(job.files)} Dateien",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
            },
            actions = actions,
            windowInsets = WindowInsets(0),
        )
        content()
    }
}

@Composable
fun ErrorBanner(message: String, onRetry: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onRetry) { Text("Erneut") }
        }
    }
}

/** Ladeanzeige, Fehlerseite, Offline-Hinweis und Wischen zum Aktualisieren. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> LoadView(loader: Loader<T>, content: @Composable (T) -> Unit) {
    val state by loader.state.collectAsStateWithLifecycle()
    when (val s = state) {
        Load.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        is Load.Failed -> Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(s.error.userMessage())
            Spacer(Modifier.height(16.dp))
            Button(loader::refresh) { Text("Erneut versuchen") }
        }
        is Load.Data -> Column(Modifier.fillMaxSize()) {
            s.error?.let { ErrorBanner("Offline, alter Stand. ${it.userMessage()}", loader::refresh) }
            PullToRefreshBox(s.refreshing, loader::refresh, Modifier.fillMaxSize()) { content(s.value) }
        }
    }
}

@Composable
fun TextList(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), content = content)
}

/** Ergebnis oder Fehler einer Aktion als Dialog. */
@Composable
fun ActionDialog(runner: ActionRunner, onDone: () -> Unit = {}) {
    val state by runner.state.collectAsStateWithLifecycle()
    when (val s = state) {
        ActionState.Idle -> {}
        ActionState.Running -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(); Spacer(Modifier.width(16.dp)); Text("Wird ausgeführt …") } },
        )
        is ActionState.Done -> AlertDialog(
            onDismissRequest = { runner.reset(); onDone() },
            confirmButton = { TextButton({ runner.reset(); onDone() }) { Text("OK") } },
            text = { Text(s.message) },
        )
        is ActionState.Failed -> AlertDialog(
            onDismissRequest = runner::reset,
            confirmButton = { TextButton(runner::reset) { Text("OK") } },
            title = { Text("Nicht ausgeführt".takeIf { s.error !is de.local.bareos.core.session.BareosError.OutcomeUnknown } ?: "Ergebnis unbekannt") },
            text = { Text(s.error.userMessage()) },
        )
    }
}

@Composable
fun Confirm(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } },
    )
}

/** Auswahlfeld; null bedeutet "Vorgabe". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Choice(label: String, value: String?, options: List<String>, none: String? = null, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }, Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        OutlinedTextField(
            value = value ?: none.orEmpty(),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(open, { open = false }) {
            if (none != null) DropdownMenuItem({ Text(none) }, { onSelect(null); open = false })
            options.forEach { o -> DropdownMenuItem({ Text(o) }, { onSelect(o); open = false }) }
        }
    }
}
