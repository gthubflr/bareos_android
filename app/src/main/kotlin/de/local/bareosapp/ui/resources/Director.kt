package de.local.bareosapp.ui.resources

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*
import de.local.bareosapp.ui.jobs.LogEntry

private const val PAGE = 100

@Composable
fun DirectorScreen(onBack: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var limit by remember { mutableIntStateOf(PAGE) }
    Screen("Director", onBack) {
        PrimaryTabRow(tab) {
            listOf("Status", "Meldungen", "Abonnement").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t, maxLines = 1) }) }
        }
        when (tab) {
            0 -> LoadView(holder("director-status") { AppGraph.resources().directorStatus() }.loader) { MonoText(it) }
            1 -> LoadView(holder("director-log-$limit") { AppGraph.resources().messages(limit) }.loader) { lines ->
                TextList {
                    items(lines.size) { LogEntry(lines[it]) }
                    if (lines.size >= limit) item { TextButton({ limit += PAGE }, Modifier.fillMaxWidth()) { Text("Ältere laden") } }
                }
            }
            else -> LoadView(holder("director-subs") { AppGraph.resources().subscriptions() }.loader) { MonoText(it) }
        }
    }
}

/** Eigene Verbindung, damit Rueckfragen nicht von anderen Abfragen beantwortet werden. */
class ConsoleViewModel : ViewModel() {
    private val session = AppGraph.newSession()
    var lines by mutableStateOf(listOf<String>())
        private set
    var busy by mutableStateOf(false)
        private set
    var prompting by mutableStateOf(false)
        private set

    private fun add(text: String) {
        lines = (lines + text.trimEnd().lines()).takeLast(3000)
    }

    fun send(line: String) {
        if (busy || line.isBlank()) return
        busy = true
        add("> $line")
        viewModelScope.launchSafe({ add(it.userMessage()); prompting = false; busy = false }) {
            val reply = session.console(line)
            add(reply.text)
            prompting = reply.awaitingInput
            busy = false
        }
    }

    override fun onCleared() = session.close()
}

private val DESTRUCTIVE = Regex("""^\s*(del|pur|pru|tru)\w*""", RegexOption.IGNORE_CASE)

@Composable
fun ConsoleScreen(onBack: () -> Unit, vm: ConsoleViewModel = viewModel()) {
    var input by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<String?>(null) }
    val state = rememberLazyListState()
    LaunchedEffect(vm.lines.size) { if (vm.lines.isNotEmpty()) state.scrollToItem(vm.lines.size - 1) }
    fun submit() {
        val line = input.trim()
        if (line.isEmpty() || vm.busy) return
        if (!vm.prompting && DESTRUCTIVE.containsMatchIn(line)) confirm = line else { vm.send(line); input = "" }
    }
    Screen("Konsole", onBack) {
        SelectionContainer(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), state) {
                if (vm.lines.isEmpty()) item { Text("Befehl eingeben, z.B. help oder status director.", Modifier.padding(12.dp)) }
                items(vm.lines.size) { i ->
                    Text(vm.lines[i], Modifier.padding(horizontal = 8.dp), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
                }
            }
        }
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (vm.prompting) Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Der Director wartet auf eine Eingabe.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton({ vm.send(".") }) { Text("Abbrechen") }
        }
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                input, { input = it }, Modifier.weight(1f), singleLine = true, label = { Text(if (vm.prompting) "Antwort" else "Befehl") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onSend = { submit() }),
            )
            TextButton({ submit() }, enabled = !vm.busy) { Text("Senden") }
        }
    }
    confirm?.let { line ->
        Confirm("Wirklich ausführen?", "„$line“ löscht möglicherweise Daten.", "Ausführen", { vm.send(line); input = "" }, { confirm = null })
    }
}
