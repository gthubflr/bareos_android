package de.local.bareosapp.ui.jobs

import de.local.bareos.core.api.LogLine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val LOG_PAGE = 500

class LogPager(private val fetch: suspend (limit: Int, offset: Int) -> List<LogLine>) {
    var lines: List<LogLine> = emptyList()
        private set
    var hasMore = true
        private set

    // Suche und "Mehr laden" koennen gleichzeitig laden: nacheinander, sonst doppelte Zeilen.
    private val mutex = Mutex()

    suspend fun loadMore() = mutex.withLock {
        if (hasMore) {
            val page = fetch(LOG_PAGE, lines.size)
            lines = lines + page
            hasMore = page.size >= LOG_PAGE
        }
    }

    suspend fun loadAll() {
        while (hasMore) loadMore()
    }
}

private val PROBLEM = Regex("""(fatal error|\berror:|\bwarning:|\bfehler|\*\*\* .*error)""", RegexOption.IGNORE_CASE)

fun isProblem(text: String) = PROBLEM.containsMatchIn(text)
