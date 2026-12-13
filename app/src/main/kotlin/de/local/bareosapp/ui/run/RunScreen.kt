package de.local.bareosapp.ui.run

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.local.bareos.core.api.RunDefaults
import de.local.bareos.core.api.RunRequest
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*

private val LEVELS = listOf("Full", "Differential", "Incremental", "VirtualFull")
private val WHEN = Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}(:\d{2})?""")

class RunViewModel : ViewModel() {
    val options = Loader(viewModelScope) { AppGraph.jobs().runOptions() }
    val runner = ActionRunner(viewModelScope)

    var job by mutableStateOf<String?>(null)
        private set
    var defaults by mutableStateOf<RunDefaults?>(null)
        private set
    var error by mutableStateOf<String?>(null)
    var client by mutableStateOf<String?>(null)
    var level by mutableStateOf<String?>(null)
    var fileset by mutableStateOf<String?>(null)
    var pool by mutableStateOf<String?>(null)
    var storage by mutableStateOf<String?>(null)
    var priority by mutableStateOf("")
    var whenAt by mutableStateOf("")

    fun select(name: String) {
        job = name
        defaults = null
        error = null
        client = null; level = null; fileset = null; pool = null; storage = null
        viewModelScope.launchSafe({ error = it.userMessage() }) {
            val d = AppGraph.jobs().defaults(name)
            if (job == name) defaults = d
        }
    }

    val valid get() = job != null && (priority.isBlank() || priority.toIntOrNull()?.let { it > 0 } == true) &&
        (whenAt.isBlank() || WHEN.matches(whenAt.trim()))

    fun request() = RunRequest(
        job!!, client, level, fileset, pool, storage, priority.toIntOrNull(),
        whenAt.trim().ifEmpty { null }?.let { if (it.length == 16) "$it:00" else it },
    )

    fun start() {
        val request = request()
        runner.start { "Job #${AppGraph.jobs().run(request)} gestartet." }
    }
}

@Composable
fun RunScreen(onBack: () -> Unit, vm: RunViewModel = viewModel()) {
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.options.refresh() }
    Screen("Job starten", onBack) {
        LoadView(vm.options) { o ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Choice("Job", vm.job, o.jobs) { it?.let(vm::select) }
                vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                val d = vm.defaults
                fun preset(v: String?) = "Vorgabe" + (v?.let { " ($it)" } ?: "")
                Choice("Client", vm.client, o.clients, preset(d?.client)) { vm.client = it }
                Choice("Level", vm.level, LEVELS, preset(d?.level)) { vm.level = it }
                Choice("FileSet", vm.fileset, o.filesets, preset(d?.fileset)) { vm.fileset = it }
                Choice("Pool", vm.pool, o.pools, preset(d?.pool)) { vm.pool = it }
                Choice("Storage", vm.storage, o.storages, preset(d?.storage)) { vm.storage = it }
                OutlinedTextField(
                    vm.priority, { vm.priority = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Priorität (optional)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    vm.whenAt, { vm.whenAt = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Zeitpunkt (leer = sofort)") }, placeholder = { Text("JJJJ-MM-TT HH:MM") },
                    isError = vm.whenAt.isNotBlank() && !WHEN.matches(vm.whenAt.trim()),
                )
                Spacer(Modifier.height(16.dp))
                Button({ confirm = true }, Modifier.fillMaxWidth(), enabled = vm.valid) { Text("Starten …") }
            }
        }
    }
    if (confirm) {
        val r = vm.request()
        Confirm(
            "Job starten?",
            listOfNotNull(
                "Job: ${r.job}", r.client?.let { "Client: $it" }, r.level?.let { "Level: $it" }, r.fileset?.let { "FileSet: $it" },
                r.pool?.let { "Pool: $it" }, r.storage?.let { "Storage: $it" }, r.priority?.let { "Priorität: $it" },
                "Zeitpunkt: ${r.whenAt ?: "sofort"}",
            ).joinToString("\n"),
            "Starten", vm::start, { confirm = false },
        )
    }
    ActionDialog(vm.runner, onBack)
}
