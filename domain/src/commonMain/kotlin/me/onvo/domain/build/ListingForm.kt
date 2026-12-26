package me.onvo.domain.build

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import me.onvo.core.text.trimmedTo
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamePlayerOptions

enum class ListingLanguage(val wire: String) {
    English("en"),
    Arabic("ar"),
    ;

    val other: ListingLanguage get() = if (this == English) Arabic else English

    companion object {
        fun of(wire: String?): ListingLanguage? = entries.firstOrNull { it.wire == wire }
    }
}

/** One kind of shared data in the rooms of a game, and who may change it. */
class RoomCollection(
    val name: String,
    /** The word of a [Writer], or a rule this version of the app does not know and leaves alone. */
    val write: String,
    /** Only for the form: the name changes while it is typed. Equality ignores it. */
    val id: String = newKey(),
) {
    enum class Writer(val wire: String) {
        Owner("owner"),
        Player("player"),
        Group("group"),
        All("all"),
        Host("host"),
        ;

        companion object {
            fun of(wire: String): Writer? = entries.firstOrNull { it.wire == wire }
        }
    }

    val hasValidName: Boolean
        get() = name.length in 1..NAME_LENGTH && name.first() in 'a'..'z' && name.all { it in 'a'..'z' || it in '0'..'9' || it in "_-" }

    fun copy(name: String = this.name, write: String = this.write) = RoomCollection(name, write, id)

    override fun equals(other: Any?): Boolean = other is RoomCollection && other.name == name && other.write == write

    override fun hashCode(): Int = 31 * name.hashCode() + write.hashCode()

    override fun toString(): String = "RoomCollection($name, $write)"

    companion object {
        const val LIMIT = 8
        const val NAME_LENGTH = 32
    }
}

/** Name and description in one language. */
data class ListingWords(
    val title: String = "",
    val description: String = "",
) {
    val isBlank: Boolean get() = title.isBlank() && description.isBlank()
}

/** Everything about a game page that a creator can change, apart from the pictures. */
data class ListingForm(
    val mainLanguage: ListingLanguage = ListingLanguage.English,
    val english: ListingWords = ListingWords(),
    val arabic: ListingWords = ListingWords(),
    val category: GameCategory = GameCategory.Adventure,
    val isOnline: Boolean = true,
    val capacity: Int = 8,
    val minPlayers: Int = 1,
    val allowsGuests: Boolean = true,
    val usesMouse: Boolean = false,
    val layout: GamePlayerOptions.Layout = GamePlayerOptions.Layout.Immersive,
    val orientation: GamePlayerOptions.Orientation = GamePlayerOptions.Orientation.Any,
    /** Rooms begin with the host's solo progress. */
    val startsFromHostSave: Boolean = false,
    val collections: ImmutableList<RoomCollection> = persistentListOf(),
    /** Languages inside the game. */
    val languages: ImmutableSet<ListingLanguage> = persistentSetOf(),
) {
    fun words(language: ListingLanguage): ListingWords = if (language == ListingLanguage.English) english else arabic

    fun with(
        language: ListingLanguage,
        words: ListingWords,
    ): ListingForm = if (language == ListingLanguage.English) copy(english = words) else copy(arabic = words)

    val main: ListingWords get() = words(mainLanguage)

    /** Null when nothing is written in the other language. */
    val translation: ListingWords? get() = words(mainLanguage.other).takeUnless { it.isBlank }

    // Changes that touch several fields

    fun withOnline(value: Boolean): ListingForm {
        val seats = if (value && capacity < GameLimits.onlineCapacity.first) 8 else capacity
        return copy(isOnline = value, capacity = seats, minPlayers = minPlayers.coerceIn(1, seats))
    }

    fun withCapacity(value: Int): ListingForm {
        val seats = value.coerceIn(GameLimits.onlineCapacity)
        return copy(capacity = seats, minPlayers = minOf(minPlayers, seats))
    }

    /** Both texts stay where they are. Only which one stands in for the other changes. */
    fun withMain(language: ListingLanguage): ListingForm = if (words(language).title.isBlank()) this else copy(mainLanguage = language)

    // Checks

    sealed interface Problem {
        /** There is a description in this language, but no name. */
        data class NoName(val language: ListingLanguage) : Problem

        data class CollectionName(val id: String) : Problem

        data class SameCollection(val id: String) : Problem
    }

    val problems: List<Problem>
        get() = buildList {
            val translated = words(mainLanguage.other)
            if (translated.title.isBlank() && !translated.isBlank) add(Problem.NoName(mainLanguage.other))
            if (!isOnline) return@buildList
            val seen = mutableSetOf<String>()
            for (collection in collections) {
                if (!collection.hasValidName) {
                    add(Problem.CollectionName(collection.id))
                } else if (!seen.add(collection.name)) {
                    add(Problem.SameCollection(collection.id))
                }
            }
        }

    /** As the server stores it: trimmed, and with one seat for a solo game. */
    fun stored(): ListingForm {
        val trimmed = ListingLanguage.entries.fold(this) { form, language ->
            val words = form.words(language)
            form.with(language, ListingWords(words.title.trimmedTo(GameLimits.title), words.description.trimmedTo(GameLimits.description)))
        }
        return if (isOnline) trimmed else trimmed.copy(capacity = 1, minPlayers = 1)
    }

    /**
     * These edits on top of a listing that somebody else saved in the meantime. A field that was
     * not touched here takes the newer value.
     */
    fun moved(
        old: ListingForm,
        new: ListingForm,
    ): ListingForm {
        fun <T> pick(field: (ListingForm) -> T): T = if (field(this) != field(old)) field(this) else field(new)
        val merged = ListingForm(
            mainLanguage = pick { it.mainLanguage },
            english = ListingWords(pick { it.english.title }, pick { it.english.description }),
            arabic = ListingWords(pick { it.arabic.title }, pick { it.arabic.description }),
            category = pick { it.category },
            isOnline = pick { it.isOnline },
            capacity = pick { it.capacity },
            minPlayers = pick { it.minPlayers },
            allowsGuests = pick { it.allowsGuests },
            usesMouse = pick { it.usesMouse },
            layout = pick { it.layout },
            orientation = pick { it.orientation },
            startsFromHostSave = pick { it.startsFromHostSave },
            collections = pick { it.collections },
            languages = pick { it.languages },
        )
        // Two halves that were fine by themselves may not fit together.
        val seated = if (merged.isOnline) merged.withCapacity(merged.capacity) else merged
        val other = seated.mainLanguage.other
        return if (seated.main.title.isBlank() && seated.words(other).title.isNotBlank()) seated.copy(mainLanguage = other) else seated
    }

    companion object {
        fun of(listing: GameManifest): ListingForm {
            val main = ListingLanguage.of(listing.defaultLocale) ?: ListingLanguage.English
            val base = ListingForm(
                mainLanguage = main,
                category = listing.category,
                isOnline = listing.online,
                capacity = listing.capacity,
                minPlayers = listing.minPlayers,
                allowsGuests = listing.guests,
                usesMouse = listing.pointerLock,
                layout = listing.player.layout,
                orientation = listing.player.orientation,
                startsFromHostSave = listing.player.roomStart == GamePlayerOptions.RoomStart.Solo,
                collections = listing.player.roomData.map { RoomCollection(it.name, it.write) }.toImmutableList(),
                languages = listing.languages.mapNotNull(ListingLanguage::of).toImmutableSet(),
            )
            val translated = listing.translations.entries.fold(base) { form, (code, text) ->
                ListingLanguage.of(code)?.let { form.with(it, ListingWords(text.title, text.description)) } ?: form
            }
            return translated.with(main, ListingWords(listing.title, listing.description))
        }
    }
}
