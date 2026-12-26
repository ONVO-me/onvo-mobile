package me.onvo.feature.settings.home

import androidx.compose.runtime.Immutable
import me.onvo.core.text.Strings
import me.onvo.design.icons.OnvoIcon
import me.onvo.navigation.AppLink.SettingsSection
import me.onvo.navigation.Route
import me.onvo.navigation.SettingsSubpage

/**
 * One thing that can be found in the settings.
 *
 * [title] is the key of the row it leads to. The page scrolls to that row and lights it up.
 */
@Immutable
data class SettingsEntry(
    val title: String,
    val icon: OnvoIcon,
    /** Where it is, as the title of that page. */
    val place: String,
    val route: Route,
    /** The key of other words for it, separated by commas. */
    val words: String? = null,
)

/** Finds a setting by the words people use for it, in both languages at once. */
object SettingsSearch {
    fun find(
        query: String,
        language: String,
        entries: List<SettingsEntry> = all,
    ): List<SettingsEntry> {
        val wanted = simple(query).split(' ').filter { it.isNotEmpty() }
        if (wanted.isEmpty()) return emptyList()
        return entries
            .mapNotNull { entry -> rank(entry, wanted, language)?.let { entry to it } }
            .sortedBy { it.second }
            .map { it.first }
    }

    /** Smaller is better, null is no match. The own title counts most, the other language least. */
    private fun rank(
        entry: SettingsEntry,
        wanted: List<String>,
        language: String,
    ): Int? {
        val title = simple(Strings.text(entry.title, language))
        val other = simple(Strings.text(entry.title, if (language == "ar") "en" else "ar"))
        val more = entry.words?.let { simple(Strings.text(it, "en") + " " + Strings.text(it, "ar")) }.orEmpty()
        val place = simple(Strings.text(entry.place, language))
        return when {
            title.startsWith(wanted.joinToString(" ")) -> 0
            wanted.all { word -> title.split(' ').any { it.startsWith(word) } } -> 1
            wanted.all { it in title } -> 2
            wanted.all { it in title || it in more } -> 3
            wanted.all { it in title || it in more || it in place || it in other } -> 4
            else -> null
        }
    }

    /** Without case, accents of Arabic, and the shapes of its letters that people mix up. */
    private fun simple(text: String): String = buildString {
        for (character in text.lowercase()) {
            when (character) {
                in '\u064B'..'\u0652', '\u0640' -> Unit
                'أ', 'إ', 'آ' -> append('ا')
                'ى' -> append('ي')
                'ة' -> append('ه')
                ',', '،', '.', '-', '&', '\u2019', '\'' -> append(' ')
                else -> append(character)
            }
        }
    }.replace(spaces, " ").trim()

    private val spaces = Regex("\\s+")

    val all: List<SettingsEntry> =
        buildList {
            fun page(
                section: SettingsSection,
                place: String,
                vararg rows: Triple<String, OnvoIcon, String?>,
            ) = rows.forEach { (title, icon, words) -> add(SettingsEntry(title, icon, place, Route.Settings(section, title), words)) }

            fun sub(
                page: SettingsSubpage,
                title: String,
                icon: OnvoIcon,
                place: String,
                words: String? = null,
            ) = add(SettingsEntry(title, icon, place, Route.SettingsPage(page), words))

            page(
                SettingsSection.Account,
                "settings.home.signIn",
                Triple("settings.account.username", OnvoIcon.Mention, "settings.search.username"),
                Triple("settings.account.email", OnvoIcon.Mail, "settings.search.email"),
                Triple("settings.account.phone", OnvoIcon.Phone, "settings.search.phone"),
                Triple("settings.account.changePassword", OnvoIcon.Lock, "settings.search.password"),
                Triple("settings.account.gender", OnvoIcon.Person, null),
                Triple("settings.account.country", OnvoIcon.Globe, "settings.search.country"),
                Triple("settings.security.linked", OnvoIcon.Link, "settings.search.linked"),
                Triple("settings.account.deactivate", OnvoIcon.EyeOff, "settings.search.deactivate"),
            )
            sub(SettingsSubpage.CloseAccount, "settings.account.delete", OnvoIcon.Trash, "settings.home.signIn", "settings.search.delete")
            page(
                SettingsSection.Sessions,
                "settings.home.sessions",
                Triple("settings.home.sessions", OnvoIcon.Computer, "settings.search.sessions"),
                Triple("settings.devices.signOutAll", OnvoIcon.SignOut, "settings.search.sessions"),
            )
            page(
                SettingsSection.Safety,
                "settings.home.safety",
                Triple("privacy.account", OnvoIcon.Lock, "settings.search.private"),
                Triple("settings.safety.hide_stories_view", OnvoIcon.Incognito, "settings.search.stories"),
                Triple("settings.safety.hide_likes", OnvoIcon.Heart, null),
                Triple("settings.safety.allow_anon_stories", OnvoIcon.Globe, "settings.search.stories"),
                Triple("settings.safety.allow_only_registered", OnvoIcon.PersonCheck, "settings.search.strangers"),
                Triple("settings.safety.allow_only_verified", OnvoIcon.Verified, "settings.search.strangers"),
                Triple("settings.safety.profanity_filter", OnvoIcon.EyeOff, "settings.search.sensitive"),
            )
            sub(
                SettingsSubpage.DirectCountries,
                "settings.privacy.direct",
                OnvoIcon.Chat,
                "settings.privacy.byCountry",
                "settings.search.country",
            )
            sub(
                SettingsSubpage.QuestionCountries,
                "settings.privacy.questions",
                OnvoIcon.Question,
                "settings.privacy.byCountry",
                "settings.search.country",
            )
            sub(
                SettingsSubpage.BlockedWords,
                "settings.safety.blockedWords",
                OnvoIcon.Text,
                "settings.home.safety",
                "settings.search.sensitive",
            )
            sub(SettingsSubpage.BlockedAccounts, "settings.safety.blocked", OnvoIcon.Ban, "settings.home.safety", "settings.search.blocked")
            page(
                SettingsSection.Inbox,
                "settingsNav.inbox",
                Triple("settings.inboxPrefs.stop_all", OnvoIcon.Pause, "settings.search.pause"),
                Triple("settings.inboxPrefs.dm_followers_only", OnvoIcon.People, "settings.search.strangers"),
                Triple("settings.inboxPrefs.allow_only_following", OnvoIcon.PersonCheck, "settings.search.strangers"),
                Triple("settings.inboxPrefs.stop_drawing", OnvoIcon.Pencil, null),
                Triple("settings.inboxPrefs.stop_music", OnvoIcon.Music, null),
                Triple("settings.inboxPrefs.stop_movie", OnvoIcon.Film, null),
                Triple("hours.archive", OnvoIcon.Archive, "settings.search.archive"),
            )
            page(
                SettingsSection.Notifications,
                "settingsNav.notifications",
                Triple("settingsNav.notifications", OnvoIcon.Bell, "settings.search.push"),
                Triple("settings.notif.notify_new_question", OnvoIcon.Chat, null),
                Triple("settings.notif.notify_new_reply", OnvoIcon.Reply, null),
                Triple("settings.notif.notify_new_like", OnvoIcon.Heart, null),
                Triple("settings.notif.notify_new_follower", OnvoIcon.PersonPlus, null),
                Triple("settings.notif.notify_game_comment", OnvoIcon.Games, null),
                Triple("settings.notif.notify_room_ready", OnvoIcon.Door, null),
                Triple("settings.notif.notify_story_like", OnvoIcon.Heart, null),
                Triple("settings.notif.notify_story_views", OnvoIcon.Eye, null),
                Triple("settings.notif.notify_story_comment", OnvoIcon.Comment, null),
                Triple("settings.notif.notify_recommendation", OnvoIcon.Sparkles, null),
                Triple("hours.quiet", OnvoIcon.Moon, "settings.search.quiet"),
            )
            page(
                SettingsSection.Appearance,
                "settings.home.appearance",
                Triple("appearance.theme", OnvoIcon.Palette, "settings.search.theme"),
                Triple("appearance.language", OnvoIcon.Language, "settings.search.language"),
                Triple("settings.look.transparency", OnvoIcon.Layers, "settings.search.transparency"),
                Triple("settings.look.haptics", OnvoIcon.Waveform, "settings.search.haptics"),
                Triple("settings.look.textSize", OnvoIcon.Text, "settings.search.textSize"),
                Triple("settings.media.autoplay", OnvoIcon.PlayCircle, "settings.search.autoplay"),
                Triple("settings.media.dataSaver", OnvoIcon.Download, "settings.search.data"),
            )
            add(
                SettingsEntry(
                    "settingsNav.profile",
                    OnvoIcon.PersonCircle,
                    "settings.title",
                    Route.Settings(SettingsSection.Profile),
                    "settings.search.profile",
                ),
            )
            add(
                SettingsEntry(
                    "settings.home.agents",
                    OnvoIcon.Bot,
                    "settings.title",
                    Route.Settings(SettingsSection.Agents),
                    "settings.search.agents",
                ),
            )
            add(
                SettingsEntry(
                    "membership.title",
                    OnvoIcon.Crown,
                    "settings.title",
                    Route.Settings(SettingsSection.Membership),
                    "settings.search.plan",
                ),
            )
            sub(SettingsSubpage.Help, "settings.about.help", OnvoIcon.Support, "settings.about.title", "settings.search.help")
            sub(SettingsSubpage.Licenses, "settings.about.licenses", OnvoIcon.Code, "settings.about.title")
        }
}
