package de.local.bareosapp.ui.search

import androidx.compose.runtime.*
import de.local.bareos.core.api.*
import de.local.bareos.core.session.BareosError
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.asBareosError
import de.local.bareosapp.ui.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job as CoroutineJob
import kotlinx.coroutines.launch

const val HIT_CAP = 1000

/** Sucht nacheinander in mehreren Jobs; Treffer erscheinen schon waehrend der Suche. */
class FileSearcher(private val scope: CoroutineScope) {
    var hits by mutableStateOf<List<FileHit>>(emptyList())
        private set
    var running by mutableStateOf(false)
        private set
    var done by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    var capped by mutableStateOf(false)
        private set
    var problems by mutableStateOf<List<String>>(emptyList())
        private set
    var finished by mutableStateOf(false)
        private set
    private var job: CoroutineJob? = null

    fun clear() {
        cancel()
        hits = emptyList(); done = 0; total = 0; capped = false; problems = emptyList(); finished = false
    }

    fun cancel() { job?.cancel(); job = null; running = false }

    fun start(jobIds: List<Long>, pattern: String) {
        clear()
        val matcher = FileMatcher(pattern)
        total = jobIds.size
        running = true
        job = scope.launch {
            val api = AppGraph.files()
            try {
                for (id in jobIds) {
                    try {
                        val found = api.search(id, matcher, HIT_CAP - hits.size)
                        hits = hits + found
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        val error = e.asBareosError()
                        // Netzfehler beenden die Suche; ein einzelner zu grosser Job nicht.
                        if (error is BareosError.CommandFailed) problems = problems + "Job #$id: ${error.userMessage()}"
                        else { problems = problems + error.userMessage(); break }
                    }
                    done++
                    if (hits.size >= HIT_CAP) { capped = true; break }
                }
                finished = true
            } finally {
                running = false
            }
        }
    }
}
