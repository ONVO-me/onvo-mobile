package me.onvo.play.json

/** Golden files that the JavaScript SDK wrote (apps/ios/scripts/play-vectors.mjs). */
object Vectors {
    fun load(name: String): JSONValue {
        val file = checkNotNull(Vectors::class.java.getResource("/vectors/play-$name.json")) { "No vectors for $name" }
        return JSONValue.parse(file.readText())
    }
}

operator fun JSONValue.get(index: Int): JSONValue = array.orEmpty()[index]

val JSONValue?.items: List<JSONValue> get() = checkNotNull(this?.array)

val JSONValue.text: String get() = checkNotNull(string)
