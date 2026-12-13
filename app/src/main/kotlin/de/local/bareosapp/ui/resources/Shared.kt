package de.local.bareosapp.ui.resources

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.local.bareosapp.ui.*

class Holder<T>(block: suspend () -> T) : ViewModel() {
    val loader = Loader(viewModelScope, block)
    val runner = ActionRunner(viewModelScope)
}

/** Laedt beim Oeffnen und beim Zurueckkehren. */
@Composable
fun <T> holder(key: String, block: suspend () -> T): Holder<T> {
    val h: Holder<T> = viewModel(key = key) { Holder(block) }
    LaunchedEffect(key) { h.loader.refresh() }
    return h
}

@Composable
fun <T> ResourceScreen(title: String, h: Holder<T>, onBack: () -> Unit, content: @Composable (T) -> Unit) {
    Screen(title, onBack, actions = { IconButton(h.loader::refresh) { Icon(Icons.Default.Refresh, "Aktualisieren") } }) {
        LoadView(h.loader, content)
    }
    ActionDialog(h.runner) { h.loader.refresh() }
}

/** Textausgabe des Directors, umgebrochen statt seitlich verschoben. */
@Composable
fun MonoText(text: String) {
    val lines = remember(text) { text.trim('\n').lines() }
    SelectionContainer {
        TextList {
            items(lines.size) { i ->
                Text(lines[i], Modifier.padding(horizontal = 8.dp), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
            }
        }
    }
}

@Composable
fun TextScreen(title: String, key: String, onBack: () -> Unit, load: suspend () -> String) {
    ResourceScreen(title, holder(key, load), onBack) { MonoText(it) }
}

@Composable
fun Item(title: String, info: String? = null, trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = info?.takeIf { it.isNotBlank() }?.let { { Text(it) } },
        trailingContent = trailing,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
    HorizontalDivider()
}
