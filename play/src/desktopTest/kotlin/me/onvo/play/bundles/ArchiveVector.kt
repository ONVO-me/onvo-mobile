package me.onvo.play.bundles

import me.onvo.play.json.JSONValue
import me.onvo.play.network.PlayCoding

/** A small game that `packGame` of the web SDK packed: a page, a script and an empty file. */
class ArchiveVector {
    val zip = vector("archive/game.zip")
    val plain = vector("archive/plain.bin")
    private val recorded = JSONValue.parse(vector("archive/descriptions.json").decodeToString())

    /** What the server says about it, as text, with the digest it computes. */
    val description = text("plain", "text")
    val digest = text("plain", "digest")

    /** The same with file names and an address full of characters that need care in JSON. */
    val oddDescription = text("odd", "text")
    val oddDigest = text("odd", "digest")
    val archive: GameArchive = PlayCoding.decodeFromString(description)

    private fun text(
        entry: String,
        name: String,
    ) = requireNotNull(recorded[entry]?.get(name)?.string)
}
