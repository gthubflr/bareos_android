package de.local.bareosapp.ui.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.local.bareos.core.api.*
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*
import de.local.bareosapp.ui.dashboard.Section
import de.local.bareosapp.ui.resources.ResourceScreen
import de.local.bareosapp.ui.resources.holder

private val PALETTE = listOf(
    Color(0xFF0F5C8E), Color(0xFF2E7D32), Color(0xFF8E4B0F), Color(0xFF6A3D9A),
    Color(0xFFB03060), Color(0xFF00796B), Color(0xFF5D6D1E), Color(0xFF455A64),
)

@Composable
fun AnalyticsScreen(onBack: () -> Unit) {
    val h = holder("analytics") {
        val jobs = AppGraph.jobs().jobs(JobFilter(days = null))
        AppGraph.session().compute { summarize(jobs) }
    }
    var byFiles by remember { mutableStateOf(false) }
    ResourceScreen("Analyse", h, onBack) { a ->
        TextList {
            item {
                Text(
                    "${formatCount(a.jobs.toLong())} Jobs · ${formatBytes(a.bytes)} · ${formatCount(a.files)} Dateien",
                    Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium,
                )
            }
            item { Section("Gespeicherte Daten je Job") }
            item {
                Row(Modifier.padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
                    FilterChip(!byFiles, { byFiles = false }, { Text("Bytes") })
                    FilterChip(byFiles, { byFiles = true }, { Text("Dateien") })
                }
            }
            item { Treemap(a.perJob, byFiles) }
            item { Section("Job-Status") }
            val status = listOf(StatusColors.ok, StatusColors.warning, StatusColors.failed, StatusColors.canceled, StatusColors.running)
            item {
                a.byStatus.entries.forEachIndexed { i, (label, n) -> Bar(label, n.toLong(), a.byStatus.values.max().toLong(), formatCount(n.toLong()), status[i]) }
            }
            item { Section("Job-Level") }
            item {
                a.byLevel.entries.forEachIndexed { i, (label, n) -> Bar(label, n.toLong(), a.byLevel.values.max().toLong(), formatCount(n.toLong()), PALETTE[i]) }
            }
            item { Section("Bytes je Client") }
            items(a.bytesPerClient.size) { i ->
                val (client, bytes) = a.bytesPerClient[i]
                Bar(client, bytes, a.bytesPerClient.first().second, formatBytes(bytes), PALETTE[i % PALETTE.size])
            }
        }
    }
}

@Composable
private fun Bar(label: String, value: Long, max: Long, text: String, color: Color) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row {
            Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text)
        }
        Box(Modifier.fillMaxWidth().height(10.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp))) {
            if (value > 0 && max > 0) {
                Box(Modifier.fillMaxWidth((value.toFloat() / max).coerceIn(0.02f, 1f)).fillMaxHeight().background(color, RoundedCornerShape(5.dp)))
            }
        }
    }
}

@Composable
private fun Treemap(jobs: List<JobSum>, byFiles: Boolean) {
    val values = jobs.map { if (byFiles) it.files else it.bytes }
    var selected by remember(jobs, byFiles) { mutableStateOf<Int?>(null) }
    val measurer = rememberTextMeasurer()
    var tiles by remember { mutableStateOf(listOf<Tile?>()) }
    fun describe(i: Int) = "${jobs[i].name}: ${formatBytes(jobs[i].bytes)} · ${formatCount(jobs[i].files)} Dateien"
    if (values.sum() <= 0) {
        Text("Keine Daten.", Modifier.padding(12.dp))
        return
    }
    Canvas(
        Modifier.fillMaxWidth().height(240.dp).padding(horizontal = 12.dp).pointerInput(jobs, byFiles) {
            detectTapGestures { p ->
                selected = tiles.indexOfFirst { t -> t != null && p.x >= t.x && p.x < t.x + t.w && p.y >= t.y && p.y < t.y + t.h }.takeIf { it >= 0 }
            }
        }
    ) {
        tiles = squarify(values, size.width, size.height)
        tiles.forEachIndexed { i, t ->
            if (t == null) return@forEachIndexed
            drawRect(PALETTE[i % PALETTE.size].copy(alpha = if (selected == null || selected == i) 1f else 0.45f), Offset(t.x, t.y), Size((t.w - 2).coerceAtLeast(1f), (t.h - 2).coerceAtLeast(1f)))
            if (t.w > 56.dp.toPx() && t.h > 20.dp.toPx()) {
                drawText(
                    measurer, jobs[i].name, Offset(t.x + 6, t.y + 4), TextStyle(color = Color.White, fontSize = 11.sp),
                    overflow = TextOverflow.Ellipsis, maxLines = 1,
                    size = Size(t.w - 12, 18.dp.toPx()),
                )
            }
        }
    }
    Text(selected?.let(::describe) ?: "Fläche antippen für Details.", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
}
