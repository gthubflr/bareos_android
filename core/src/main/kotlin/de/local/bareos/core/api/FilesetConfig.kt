package de.local.bareos.core.api

/** Ein Eintrag eines Include- oder Exclude-Blocks, zum Beispiel File = "/etc" oder Plugin = "...". */
data class FilesetEntry(val kind: String, val value: String)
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
                entries += FilesetEntry(k.trim(), v.trim().removeSurrounding("\""))
            }
            block == null && line.startsWith("Description = ") -> description = line.removePrefix("Description = ").trim().removeSurrounding("\"")
        }
    }
    return FilesetConfig(description, includes, excludes, raw.trim())
}
