package me.onvo.domain.build

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GamePlayerOptions

internal fun List<Artwork>.toPersistent(): ImmutableList<Artwork> = toImmutableList()

/** How [ProjectEdits] look on the disk. Anything unexpected is an [IllegalArgumentException]. */
internal object EditsJson {
    fun write(edits: ProjectEdits): String =
        buildJsonObject {
            put("id", edits.id)
            put("saved_at", edits.savedAt)
            put("saved_form", form(edits.savedForm))
            put("saved_images", JsonArray(edits.savedImages.map(::JsonPrimitive)))
            put("form", form(edits.form))
            put("artwork", JsonArray(edits.artwork.map(::picture)))
        }.toString()

    fun read(text: String): ProjectEdits {
        val json = Json.parseToJsonElement(text).jsonObject
        return ProjectEdits(
            id = json.text("id"),
            savedForm = form(json.part("saved_form")),
            savedImages = json.part("saved_images").jsonArray.map { it.jsonPrimitive.content }.toImmutableList(),
            savedAt = json.text("saved_at"),
            form = form(json.part("form")),
            artwork = json.part("artwork").jsonArray.map(::picture).toImmutableList(),
        )
    }

    private fun picture(art: Artwork) = buildJsonObject {
        art.url?.let { put("saved", it) }
        art.file?.let { put("picked", it) }
        art.fileId?.let { put("file_id", it) }
    }

    private fun picture(json: JsonElement): Artwork {
        val row = json.jsonObject
        val saved = row["saved"]?.jsonPrimitive?.contentOrNull
        val art = if (saved != null) Artwork(newKey(), Artwork.Source.Saved(saved)) else pickedArtwork(row.text("picked"))
        return art.copy(fileId = row["file_id"]?.jsonPrimitive?.contentOrNull)
    }

    private fun form(form: ListingForm) = buildJsonObject {
        put("main", form.mainLanguage.wire)
        put("en", words(form.english))
        put("ar", words(form.arabic))
        put("category", form.category.wire)
        put("online", form.isOnline)
        put("capacity", form.capacity)
        put("min_players", form.minPlayers)
        put("guests", form.allowsGuests)
        put("mouse", form.usesMouse)
        put("layout", form.layout.wire)
        put("orientation", form.orientation.wire)
        put("host_save", form.startsFromHostSave)
        put("languages", JsonArray(form.languages.map { JsonPrimitive(it.wire) }))
        put(
            "collections",
            JsonArray(
                form.collections.map {
                    buildJsonObject {
                        put("name", it.name)
                        put("write", it.write)
                    }
                },
            ),
        )
    }

    private fun form(json: JsonElement): ListingForm {
        val row = json.jsonObject
        return ListingForm(
            mainLanguage = requireNotNull(ListingLanguage.of(row.text("main"))),
            english = words(row.part("en")),
            arabic = words(row.part("ar")),
            category = requireNotNull(GameCategory.of(row.text("category"))),
            isOnline = row.flag("online"),
            capacity = row.number("capacity"),
            minPlayers = row.number("min_players"),
            allowsGuests = row.flag("guests"),
            usesMouse = row.flag("mouse"),
            layout = GamePlayerOptions.Layout.of(row.text("layout")),
            orientation = GamePlayerOptions.Orientation.of(row.text("orientation")),
            startsFromHostSave = row.flag("host_save"),
            collections = row.part("collections").jsonArray
                .map { it.jsonObject }
                .map { RoomCollection(it.text("name"), it.text("write")) }
                .toImmutableList(),
            languages = row.part("languages").jsonArray.mapNotNull { ListingLanguage.of(it.jsonPrimitive.content) }.toImmutableSet(),
        )
    }

    private fun words(words: ListingWords) = buildJsonObject {
        put("title", words.title)
        put("description", words.description)
    }

    private fun words(json: JsonElement) = ListingWords(json.jsonObject.text("title"), json.jsonObject.text("description"))

    private fun JsonObject.text(key: String): String = field(key).content

    private fun JsonObject.flag(key: String): Boolean = field(key).boolean

    private fun JsonObject.number(key: String): Int = field(key).int

    private fun JsonObject.field(key: String): JsonPrimitive = part(key).jsonPrimitive

    private fun JsonObject.part(key: String): JsonElement = requireNotNull(this[key]) { "Without $key" }
}
