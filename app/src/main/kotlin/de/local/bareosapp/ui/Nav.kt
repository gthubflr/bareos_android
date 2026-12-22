package de.local.bareosapp.ui

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.analytics.AnalyticsScreen
import de.local.bareosapp.ui.dashboard.DashboardScreen
import de.local.bareosapp.ui.resources.*
import de.local.bareosapp.ui.jobs.JobDetailScreen
import de.local.bareosapp.ui.jobs.JobsScreen
import de.local.bareosapp.ui.more.MoreEntry
import de.local.bareosapp.ui.more.MoreScreen
import de.local.bareosapp.ui.restore.RestoreScreen
import de.local.bareosapp.ui.run.RunScreen
import de.local.bareosapp.ui.search.FileSearchScreen
import de.local.bareosapp.ui.search.JobFilesScreen
import de.local.bareosapp.ui.setup.SetupScreen

private val TABS = listOf(
    Triple("dashboard", "Übersicht", Icons.Default.Home),
    Triple("jobs", "Jobs", Icons.AutoMirrored.Filled.List),
    Triple("restore", "Restore", Icons.Default.Refresh),
    Triple("more", "Mehr", Icons.Default.Menu),
)

private val MORE = listOf(
    MoreEntry("filesearch", "Dateisuche", "Welche Datei wurde wann, auf welchem Client gesichert"),
    MoreEntry("analytics", "Analyse", "Diagramme zu Jobs und Datenmengen"),
    MoreEntry("clients", "Clients", "Status, aktivieren und deaktivieren"),
    MoreEntry("schedules", "Zeitpläne", "Läufe, aktivieren und deaktivieren"),
    MoreEntry("jobdefs", "Job-Definitionen", "Jobs aktivieren und deaktivieren"),
    MoreEntry("storages", "Storages", "Status und Autochanger"),
    MoreEntry("pools", "Pools", "Pools und ihre Volumes"),
    MoreEntry("volumes", "Volumes", "Alle Volumes"),
    MoreEntry("filesets", "FileSets", "Was gesichert wird"),
    MoreEntry("director", "Director", "Status, Meldungen, Abonnement"),
    MoreEntry("console", "Konsole", "Freie Befehle wie bconsole"),
)

/** Zu welchem Reiter der unteren Leiste eine Seite gehoert. */
private fun tabOf(route: String?) = when (route?.substringBefore('/')) {
    null -> null
    "dashboard" -> "dashboard"
    "jobs", "job", "run" -> "jobs"
    "restore" -> "restore"
    else -> "more"
}

private fun NavHostController.tab(route: String) = navigate(route) {
    popUpTo(graph.startDestinationId) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun AppNav() {
    // Zaehlt gespeicherte Einstellungen: danach darf nichts vom alten Server uebrig bleiben.
    var generation by rememberSaveable { mutableIntStateOf(0) }
    val saved = { generation++; Unit }
    key(generation) {
        if (AppGraph.config == null) {
            Scaffold { padding -> Box(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) { SetupScreen(saved, null) } }
        } else {
            MainNav(saved)
        }
    }
}

@Composable
private fun MainNav(onSettingsSaved: () -> Unit) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    var statusFilter by remember { mutableStateOf<Char?>(null) }

    Scaffold(bottomBar = {
        if (route != "setup") NavigationBar {
            TABS.forEach { (target, label, icon) ->
                NavigationBarItem(
                    selected = tabOf(route) == target,
                    onClick = { nav.tab(target) },
                    icon = { Icon(icon, null) },
                    label = { Text(label) },
                )
            }
        }
    }) { padding ->
        // imePadding: Eingabefelder bleiben ueber der Tastatur.
        Box(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
            NavHost(nav, startDestination = "dashboard") {
                composable("setup") {
                    SetupScreen(onSaved = onSettingsSaved, onBack = { nav.popBackStack() })
                }
                composable("dashboard") {
                    DashboardScreen(onJob = { nav.navigate("job/$it") }, onStatus = {
                        // Kachel zeigt immer die gefilterte Liste, nicht den zuletzt offenen Job.
                        statusFilter = it
                        nav.clearBackStack("jobs")
                        nav.navigate("jobs") {
                            popUpTo(nav.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                        }
                    })
                }
                composable("jobs") {
                    val initial = remember { statusFilter.also { statusFilter = null } }
                    JobsScreen(onJob = { nav.navigate("job/$it") }, onRun = { nav.navigate("run") }, initialStatus = initial)
                }
                composable("job/{id}") { entry ->
                    val jobId = entry.arguments?.getString("id")?.toLongOrNull() ?: 0
                    JobDetailScreen(jobId, { nav.popBackStack() }, { nav.navigate("jobfiles/$it") })
                }
                composable("jobfiles/{id}") { entry ->
                    JobFilesScreen(entry.arguments?.getString("id")?.toLongOrNull() ?: 0, onBack = { nav.popBackStack() })
                }
                composable("run") { RunScreen({ nav.popBackStack() }) }
                composable("restore") { RestoreScreen() }
                composable("more") { MoreScreen(MORE) { nav.navigate(it) } }
                val back: () -> Unit = { nav.popBackStack() }
                fun go(prefix: String, name: String) = nav.navigate("$prefix/${Uri.encode(name)}")
                fun NavBackStackEntry.name() = arguments?.getString("name").orEmpty()
                composable("filesearch") { FileSearchScreen(back, onJob = { nav.navigate("job/$it") }) }
                composable("analytics") { AnalyticsScreen(back) }
                composable("clients") { ClientsScreen(back) { go("client", it) } }
                composable("client/{name}") { e ->
                    TextScreen(e.name(), "client-${e.name()}", back) { AppGraph.resources().clientStatus(e.name()) }
                }
                composable("schedules") { SchedulesScreen(back) { go("schedule", it) } }
                composable("schedule/{name}") { e ->
                    TextScreen(e.name(), "schedule-${e.name()}", back) { AppGraph.resources().scheduleStatus(e.name()) }
                }
                composable("jobdefs") { JobDefinitionsScreen(back) }
                composable("storages") { StoragesScreen(back, { go("storage", it) }, { go("changer", it) }) }
                composable("storage/{name}") { e ->
                    TextScreen(e.name(), "storage-${e.name()}", back) { AppGraph.resources().storageStatus(e.name()) }
                }
                composable("changer/{name}") { e -> ChangerScreen(e.name(), back) }
                composable("pools") { PoolsScreen(back) { go("pool", it) } }
                composable("pool/{name}") { e -> VolumesScreen(e.name(), back) { go("volume", it) } }
                composable("volumes") { VolumesScreen(null, back) { go("volume", it) } }
                composable("volume/{name}") { e -> VolumeScreen(e.name(), back) { nav.navigate("job/$it") } }
                composable("filesets") { FilesetsScreen(back) }
                composable("director") { DirectorScreen(back) }
                composable("console") { ConsoleScreen(back) }
            }
        }
    }
}
