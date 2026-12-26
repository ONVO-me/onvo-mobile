package me.onvo.design.media

import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * A film, a song or another item that the server attached to a post, with everything its card
 * shows. The API resolves it from the provider; nothing in it comes from a member.
 *
 * @property score share of people who liked a film, 0 to 100.
 * @property link where it can be opened. Always https.
 */
@Immutable
data class MediaResource(
    val kind: Kind,
    val title: String,
    val subtitle: String? = null,
    val image: String? = null,
    val backdrop: String? = null,
    val overview: String? = null,
    val score: Int? = null,
    val minutes: Int? = null,
    val year: Int? = null,
    val link: String? = null,
) {
    enum class Kind { Film, Song, Other }

    companion object {
        /** Reads the `media` object of a post. Null when it has no title, so there is nothing to show. */
        fun of(
            type: String?,
            media: JsonObject?,
        ): MediaResource? {
            val title = media?.text("title")?.takeIf { it.isNotEmpty() } ?: return null
            val meta = media["meta"] as? JsonObject
            return MediaResource(
                kind =
                    when (type ?: media.text("type")) {
                        "movie" -> Kind.Film
                        "song", "music" -> Kind.Song
                        else -> Kind.Other
                    },
                title = title,
                subtitle = media.text("subtitle"),
                image = media.text("image"),
                backdrop = media.text("backdrop"),
                overview = meta?.text("overview"),
                score = meta?.number("rate")?.takeIf { it > 0 }?.let { (it * 10).roundToInt().coerceAtMost(100) },
                minutes = meta?.number("runtime")?.toInt()?.takeIf { it > 0 },
                year = meta?.number("year")?.toInt()?.takeIf { it > 0 },
                link = (meta?.text("url") ?: meta?.text("previewUrl"))?.takeIf { it.startsWith("https://") && LinkTarget.of(it) != null },
            )
        }

        private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

        private fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
    }
}
