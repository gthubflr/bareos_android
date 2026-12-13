package de.local.bareos.core.api

/** Wert als Befehlsargument. Steuerzeichen koennten den Befehl zerlegen und werden abgelehnt. */
fun quote(value: String): String {
    require(value.none { it.isISOControl() }) { "Steuerzeichen sind nicht erlaubt" }
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
