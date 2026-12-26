package me.onvo.data.api

import kotlin.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.longOrNull

/** For answers that are read with `@Serializable` types. Unknown and null fields take their default. */
val ApiJson =
    Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

/** An answer that lacks something nothing works without. It costs this row and no other. */
class UnreadableRow(
    message: String,
) : IllegalArgumentException(message)

/**
 * One JSON object, read field by field.
 *
 * The server gains fields and values faster than installed apps are updated. A field this build
 * can not read therefore counts as missing, and never costs the whole post, message or list:
 *
 *     fun JsonRow.author() = Author(id = id("id") ?: missing("id"), username = string("username").orEmpty())
 */
class JsonRow(
    val json: JsonObject,
) {
    operator fun contains(key: String): Boolean = json[key].let { it != null && it != JsonNull }

    operator fun get(key: String): JsonElement? = json[key].takeIf { it != JsonNull }

    private fun primitive(key: String): JsonPrimitive? = json[key] as? JsonPrimitive

    /** A text as it is, also an empty one. A number becomes its text. */
    fun string(key: String): String? = primitive(key)?.contentOrNull

    /** A text that has something to show. */
    fun text(key: String): String? = string(key)?.takeIf { it.isNotEmpty() }

    /** IDs arrive as texts or numbers. */
    fun id(key: String): String? {
        val value = primitive(key) ?: return null
        val content = value.contentOrNull?.takeIf { it.isNotEmpty() } ?: return null
        // 12.0 and 1.2E1 are the same ID as 12.
        return if (value.isString || value.longOrNull != null) content else value.whole()?.toString() ?: content
    }

    /** Also from "12" and 12.0. */
    fun long(key: String): Long? = primitive(key)?.let { it.longOrNull ?: it.whole() }

    fun int(key: String): Int? = long(key)?.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())?.toInt()

    fun double(key: String): Double? = primitive(key)?.doubleOrNull?.takeIf { it.isFinite() }

    /** Also from 0, 1 and "true". */
    fun flag(key: String): Boolean? {
        val value = primitive(key) ?: return null
        return value.booleanOrNull ?: when (value.contentOrNull) {
            "1" -> true
            "0" -> false
            else -> null
        }
    }

    fun flag(
        key: String,
        or: Boolean,
    ): Boolean = flag(key) ?: or

    /** An ISO date with its zone. */
    fun date(key: String): Instant? = string(key)?.let(Instant::parseOrNull)

    fun row(key: String): JsonRow? = (json[key] as? JsonObject)?.let(::JsonRow)

    /** Elements that [read] can not read are left out. */
    fun <T : Any> list(
        key: String,
        read: (JsonRow) -> T?,
    ): List<T> = (json[key] as? JsonArray).orEmpty().rows(read)

    fun texts(key: String): List<String> =
        (json[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotEmpty) }

    /** The entry whose name the server writes in snake case. Null for a value this build does not know. */
    inline fun <reified E : Enum<E>> enum(key: String): E? {
        val word = string(key) ?: return null
        return enumValues<E>().firstOrNull { it.name.snakeCase() == word }
    }

    fun missing(key: String): Nothing = throw UnreadableRow("No $key")

    /** The same object with a `@Serializable` type. */
    inline fun <reified T> decode(): T = ApiJson.decodeFromJsonElement(json)

    private fun JsonPrimitive.whole(): Long? =
        doubleOrNull?.takeIf { it.isFinite() && it == kotlin.math.floor(it) && kotlin.math.abs(it) < 9e15 }?.toLong()
}

/** Reads every object of the list and leaves out what [read] can not read. */
fun <T : Any> List<JsonElement>.rows(read: (JsonRow) -> T?): List<T> =
    mapNotNull { element -> (element as? JsonObject)?.let { readOrNull(it, read) } }

internal fun <T : Any> readOrNull(
    json: JsonObject,
    read: (JsonRow) -> T?,
): T? = try {
    read(JsonRow(json))
} catch (_: IllegalArgumentException) {
    // Also what kotlinx.serialization throws.
    null
}

fun String.snakeCase(): String = buildString {
    for (char in this@snakeCase) {
        if (char.isUpperCase() && isNotEmpty()) append('_')
        append(char.lowercaseChar())
    }
}

/**
 * A body. The API refuses keys it does not know, and a null can mean "remove this", so values that
 * are null are left out. Pass `JsonNull` where the server has to see one.
 */
fun jsonBody(vararg fields: Pair<String, Any?>): JsonObject = JsonObject(
    buildMap {
        for ((key, value) in fields) if (value != null) put(key, json(value))
    },
)

/** Any mix of texts, numbers, booleans, lists and maps as JSON. */
fun json(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is Map<*, *> -> JsonObject(value.entries.associate { (key, item) -> key.toString() to json(item) })
    is Iterable<*> -> JsonArray(value.map(::json))
    else -> throw IllegalArgumentException("Not JSON: " + value::class.simpleName)
}

/** A body of a `@Serializable` type. Fields that are null are left out. */
inline fun <reified T> bodyOf(value: T): JsonElement = ApiJson.encodeToJsonElement(value)

/** Plain Kotlin values, for the details of an error. */
internal fun JsonElement.plain(): Any? = when (this) {
    JsonNull -> null
    is JsonPrimitive -> if (isString) content else booleanOrNull ?: longOrNull ?: doubleOrNull ?: content
    is JsonArray -> map { it.plain() }
    is JsonObject -> mapValues { it.value.plain() }
}
