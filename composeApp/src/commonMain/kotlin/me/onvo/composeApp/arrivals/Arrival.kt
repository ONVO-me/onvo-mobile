package me.onvo.composeApp.arrivals

import me.onvo.navigation.AppLink
import me.onvo.navigation.ComposeDraft

/** What another app, the browser or the launcher asked this app to do. */
sealed interface Arrival {
    data class Link(
        val link: AppLink,
    ) : Arrival

    /** Something to post. */
    data class Post(
        val draft: ComposeDraft,
    ) : Arrival

    data object NewRoom : Arrival

    data class GameFile(
        val address: String,
    ) : Arrival

    /** The way back from a sign-in with a provider. */
    data class SignInAnswer(
        val address: String,
    ) : Arrival
}

/** What an intent says, without anything of Android in it. */
data class Asked(
    val kind: Kind,
    val address: String? = null,
    val type: String? = null,
    val text: String? = null,
    val subject: String? = null,
    /** Files of the other app, as `content://` addresses. */
    val files: List<String> = emptyList(),
) {
    enum class Kind { View, Send, Other }
}

private const val MOST_PICTURES = 10
private const val LONGEST_TEXT = 10_000
private val gameTypes = setOf("application/zip", "application/x-zip-compressed", "text/html")

/** Every app can send this. Nothing in it is trusted, and nothing happens without another tap. */
fun arrivalOf(
    asked: Asked,
    read: (String) -> AppLink?,
): Arrival? = when (asked.kind) {
    Asked.Kind.View -> viewed(asked, read)
    Asked.Kind.Send -> shared(asked)
    Asked.Kind.Other -> null
}

private fun viewed(
    asked: Asked,
    read: (String) -> AppLink?,
): Arrival? {
    val address = asked.address ?: return null
    return when {
        address.startsWith("onvo://oauth/") -> Arrival.SignInAnswer(address)
        address == "onvo://new/post" -> Arrival.Post(ComposeDraft())
        address == "onvo://new/room" -> Arrival.NewRoom
        address.startsWith("content://") -> asked.type?.takeIf { it in gameTypes }?.let { Arrival.GameFile(address) }
        else -> read(address)?.let(Arrival::Link)
    }
}

private fun shared(asked: Asked): Arrival? {
    val files = asked.files.filter { it.startsWith("content://") }
    if (asked.type in gameTypes && files.isNotEmpty()) return Arrival.GameFile(files.first())
    // Browsers put the title of a page into the subject and its address into the text.
    val text =
        listOfNotNull(asked.subject?.takeIf { asked.type == "text/plain" && it != asked.text }, asked.text)
            .joinToString("\n")
            .trim()
            .take(LONGEST_TEXT)
    val pictures = if (asked.type?.startsWith("image/") == true) files.distinct().take(MOST_PICTURES) else emptyList()
    if (text.isEmpty() && pictures.isEmpty()) return null
    return Arrival.Post(ComposeDraft(text = text, media = pictures))
}
