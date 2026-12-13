package de.local.bareos.core.api

import kotlinx.serialization.json.*

// Tolerant: Bareos liefert Zahlen mal als Text, Felder fehlen je nach Version.
internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
internal fun JsonObject.text(key: String): String = str(key).orEmpty()
internal fun JsonObject.long(key: String): Long = str(key)?.trim()?.replace(",", "")?.toLongOrNull() ?: 0
internal fun JsonObject.bool(key: String, default: Boolean = true): Boolean = when (str(key)?.lowercase()) {
    "1", "true", "yes" -> true
    "0", "false", "no" -> false
    else -> default
}
internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

/** Liste von Objekten; auch wenn Bareos sie nach Namen oder Pool gruppiert. */
internal fun JsonObject.list(key: String): List<JsonObject> = when (val v = this[key]) {
    is JsonArray -> v.filterIsInstance<JsonObject>()
    is JsonObject -> v.values.flatMap { inner ->
        when (inner) {
            is JsonArray -> inner.filterIsInstance<JsonObject>()
            is JsonObject -> listOf(inner)
            else -> emptyList()
        }
    }
    else -> emptyList()
}
internal fun JsonObject.names(key: String): List<String> = list(key).mapNotNull { it.str("name") }
