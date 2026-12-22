package de.local.bareos.core.api

/** Ein Eintrag eines Include- oder Exclude-Blocks, zum Beispiel File = "/etc" oder Plugin = "...". */
data class FilesetEntry(val kind: String, val value: String) {
    /** Liste aus Datei ("<pfad") oder Programm ("|befehl"); mit vorangestelltem "\\" liest der Client, sonst der Director. */
    val listFile: ListFile? get() {
        if (kind != "File") return null
        val backslashes = value.takeWhile { it == '\\' }.length
        val rest = value.drop(backslashes)
        return when {
            rest.startsWith("<") -> ListFile(onClient = backslashes > 0, path = rest.drop(1), program = false)
            rest.startsWith("|") -> ListFile(onClient = backslashes > 0, path = rest.drop(1), program = true)
            else -> null
        }
    }
}
data class ListFile(val onClient: Boolean, val path: String, val program: Boolean = false)

/** "show" schreibt "\\" und "<" mit vorangestelltem Backslash. */
internal fun unescapeShow(v: String): String = buildString {
    var i = 0
    while (i < v.length) {
        if (v[i] == '\\' && i + 1 < v.length && (v[i + 1] == '\\' || v[i + 1] == '<')) { append(v[i + 1]); i += 2 }
        else { append(v[i]); i++ }
    }
}
data class FilesetOptions(val settings: List<String>)
data class FilesetBlock(val entries: List<FilesetEntry>, val options: List<FilesetOptions>)
data class FilesetConfig(val description: String?, val includes: List<FilesetBlock>, val excludes: List<FilesetBlock>, val raw: String) {
    val includedPaths get() = includes.flatMap { it.entries }
    val excludedPaths get() = excludes.flatMap { it.entries }
}

/** Liest die Ausgabe von "show fileset=NAME". Unbekannte Zeilen bleiben im Rohtext erhalten. */
fun parseFileset(raw: String): FilesetConfig {
    var description: String? = null
    val includes = ArrayList<FilesetBlock>()
    val excludes = ArrayList<FilesetBlock>()
    var block: String? = null          // "Include" / "Exclude"
    var entries = ArrayList<FilesetEntry>()
    var options = ArrayList<FilesetOptions>()
    var optionLines: ArrayList<String>? = null
    for (line in raw.lines().map { it.trim() }) {
        when {
            optionLines != null -> if (line == "}") { options += FilesetOptions(optionLines); optionLines = null }
                else if (line.isNotEmpty()) optionLines.add(line)
            line == "Include {" || line == "Exclude {" -> { block = line.removeSuffix(" {"); entries = ArrayList(); options = ArrayList() }
            line == "Options {" && block != null -> optionLines = ArrayList()
            line == "}" && block != null -> {
                val b = FilesetBlock(entries, options)
                if (block == "Include") includes += b else excludes += b
                block = null
            }
            block != null && line.contains(" = ") -> {
                val (k, v) = line.split(" = ", limit = 2)
                entries += FilesetEntry(k.trim(), unescapeShow(v.trim().removeSurrounding("\"")))
            }
            block == null && line.startsWith("Description = ") -> description = line.removePrefix("Description = ").trim().removeSurrounding("\"")
        }
    }
    return FilesetConfig(description, includes, excludes, raw.trim())
}
