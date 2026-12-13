package de.local.bareosapp.ui.more

import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.Screen
import de.local.bareosapp.ui.TextList

data class MoreEntry(val route: String, val title: String, val info: String)

@Composable
fun MoreScreen(entries: List<MoreEntry>, open: (String) -> Unit) {
    Screen("Mehr") {
        TextList {
            items(entries.size) { i ->
                val e = entries[i]
                ListItem(
                    headlineContent = { Text(e.title) },
                    supportingContent = { Text(e.info) },
                    modifier = Modifier.clickable { open(e.route) },
                )
                HorizontalDivider()
            }
            item {
                ListItem(
                    headlineContent = { Text("Servereinstellungen") },
                    supportingContent = { Text(AppGraph.config?.let { "${it.console} @ ${it.host}:${it.port}" } ?: "") },
                    modifier = Modifier.clickable { open("setup") },
                )
            }
        }
    }
}
