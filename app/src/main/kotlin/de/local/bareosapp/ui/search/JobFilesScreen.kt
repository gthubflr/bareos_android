package de.local.bareosapp.ui.search

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.local.bareos.core.api.FileMatcher
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*

class JobFilesViewModel : ViewModel() {
    var id = 0L
    var pattern by mutableStateOf("")
    val files = Loader(viewModelScope) { AppGraph.files().listAll(id) }
}

private const val SHOWN = 500

/** Alle Dateien, die dieser eine Job gesichert hat, mit Filter. */
@Composable
fun JobFilesScreen(id: Long, onBack: () -> Unit, vm: JobFilesViewModel = viewModel(key = "jobfiles$id")) {
    vm.id = id
    LaunchedEffect(id) { vm.files.refresh() }
    Screen("Dateien in Job #$id", onBack) {
        OutlinedTextField(
            vm.pattern, { vm.pattern = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true,
            label = { Text("Filtern (z. B. *.log oder /etc/*)") },
        )
        LoadView(vm.files) { all ->
            val matched = remember(all, vm.pattern) { val m = FileMatcher(vm.pattern); all.filter(m::matches) }
            Column(Modifier.fillMaxSize()) {
            Text(
                "${formatCount(matched.size.toLong())} von ${formatCount(all.size.toLong())} Dateien" +
                    if (matched.size > SHOWN) " (die ersten $SHOWN werden gezeigt, bitte weiter eingrenzen)" else "",
                Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall,
            )
            Box(Modifier.weight(1f)) { SelectionContainer {
                TextList {
                    val shown = matched.take(SHOWN)
                    items(shown.size) { i ->
                        Text(shown[i], Modifier.padding(horizontal = 12.dp, vertical = 2.dp), fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                    if (all.isEmpty()) item { Text("Dieser Job hat keine Dateien gesichert.", Modifier.padding(16.dp)) }
                }
            } }
            }
        }
    }
}
