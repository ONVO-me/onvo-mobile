package me.onvo.feature.notifications.list

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.Strings
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.AppNotification.Who

internal fun AppNotification.names(language: String): String {
    (destination as? AppNotification.Destination.Link)?.let { return it.title.isolated() }
    return when (val who = who) {
        Who.Guest -> Strings.text("guest.name", language)
        Who.Someone -> Strings.text("alerts.who.someone", language)
        is Who.One -> who.name.isolated()
        is Who.Two -> Strings.text("notif.aggTwo", language, mapOf("a" to who.first.isolated(), "b" to who.second.isolated()))
        is Who.Several -> Strings.text("alerts.who.several", language, mapOf("a" to who.first.isolated(), "b" to who.second.isolated()))
        is Who.Many -> Strings.plural("alerts.who.others", who.others, language, mapOf("a" to who.first.isolated()))
    }
}

/** Keeps a name of the other script from turning the sentence around. */
private fun String.isolated() = "\u2068$this\u2069"

@Composable
internal fun sentence(notice: AppNotification): AnnotatedString {
    val language = LocalLanguage.current
    val names = notice.names(language)
    if (notice.kind == AppNotification.Kind.GameResponse) {
        val mark = "\uFFFC"
        val template = Strings.text(notice.kind.words, language, mapOf("names" to mark))
        val parts = template.split(mark)
        return buildAnnotatedString {
            append(parts.firstOrNull().orEmpty())
            if (parts.size > 1) {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(names) }
                append(parts.drop(1).joinToString(mark))
            }
        }
    }
    val words = tr(notice.kind.words)
    return buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(names) }
        append(" ")
        append(words)
    }
}

internal val AppNotification.quote: String? get() = preview?.trim()?.takeIf(String::isNotEmpty)

/** Everything a row says, for TalkBack. */
@Composable
internal fun spoken(notice: AppNotification): String {
    val language = LocalLanguage.current
    val ago = OnvoFormat.spoken(notice.createdAt, language = language)
    val words =
        if (notice.destination == null) {
            listOf(tr("notif.unavailable"))
        } else if (notice.kind == AppNotification.Kind.GameResponse) {
            listOfNotNull(Strings.text(notice.kind.words, language, mapOf("names" to notice.names(language))), notice.quote)
        } else {
            listOfNotNull("${notice.names(language)} ${tr(notice.kind.words)}", notice.quote)
        }
    return (words + ago).joinToString(", ")
}
