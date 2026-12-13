package de.local.bareos.core.api

data class JobSum(val name: String, val bytes: Long, val files: Long)

data class Analytics(
    val jobs: Int,
    val bytes: Long,
    val files: Long,
    val byStatus: Map<String, Int>,
    val byLevel: Map<String, Int>,
    val bytesPerClient: List<Pair<String, Long>>,
    val perJob: List<JobSum>,
)

/** Auswertung wie die Analytics-Seite der Weboberflaeche. */
fun summarize(jobs: List<Job>): Analytics {
    fun count(chars: String) = jobs.count { it.status in chars }
    return Analytics(
        jobs = jobs.size,
        bytes = jobs.sumOf { it.bytes },
        files = jobs.sumOf { it.files },
        byStatus = linkedMapOf(
            "Erfolgreich" to count("T"), "Warnung" to count("W"), "Fehler" to count("fEe"),
            "Abgebrochen" to count("A"), "Läuft" to count("R"),
        ),
        byLevel = linkedMapOf(
            "Full" to jobs.count { it.level == "F" }, "Inkrementell" to jobs.count { it.level == "I" },
            "Differentiell" to jobs.count { it.level == "D" },
        ),
        bytesPerClient = jobs.groupBy { it.client }.map { (c, list) -> c to list.sumOf { it.bytes } }.sortedByDescending { it.second },
        perJob = jobs.groupBy { it.name }.map { (n, list) -> JobSum(n, list.sumOf { it.bytes }, list.sumOf { it.files }) }
            .sortedByDescending { it.bytes },
    )
}

data class Tile(val x: Float, val y: Float, val w: Float, val h: Float)

/** Squarified Treemap. Ergebnis in Reihenfolge der Eingabe; Werte <= 0 erhalten keine Flaeche. */
fun squarify(values: List<Long>, width: Float, height: Float): List<Tile?> {
    val result = arrayOfNulls<Tile>(values.size)
    val total = values.filter { it > 0 }.sumOf { it.toDouble() }
    if (total <= 0 || width <= 0 || height <= 0) return result.toList()
    val scale = width.toDouble() * height / total
    val items = values.indices.filter { values[it] > 0 }.sortedByDescending { values[it] }.map { it to values[it] * scale }

    var x = 0.0
    var y = 0.0
    var w = width.toDouble()
    var h = height.toDouble()
    var start = 0
    fun worst(row: List<Pair<Int, Double>>, side: Double): Double {
        val sum = row.sumOf { it.second }
        val max = row.maxOf { it.second }
        val min = row.minOf { it.second }
        return maxOf(side * side * max / (sum * sum), sum * sum / (side * side * min))
    }
    while (start < items.size) {
        val side = minOf(w, h)
        var end = start + 1
        while (end < items.size && worst(items.subList(start, end + 1), side) <= worst(items.subList(start, end), side)) end++
        val row = items.subList(start, end)
        val thickness = row.sumOf { it.second } / side
        var along = 0.0
        for ((index, area) in row) {
            val length = area / thickness
            result[index] = if (w >= h) {
                Tile(x.toFloat(), (y + along).toFloat(), thickness.toFloat(), length.toFloat())
            } else {
                Tile((x + along).toFloat(), y.toFloat(), length.toFloat(), thickness.toFloat())
            }
            along += length
        }
        if (w >= h) { x += thickness; w -= thickness } else { y += thickness; h -= thickness }
        start = end
    }
    return result.toList()
}
