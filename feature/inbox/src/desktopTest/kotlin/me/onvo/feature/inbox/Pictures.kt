package me.onvo.feature.inbox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.collections.immutable.toImmutableList
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.InboxEntry
import me.onvo.domain.people.Author
import me.onvo.feature.inbox.list.InboxRowState
import me.onvo.feature.inbox.list.Unsent
import me.onvo.navigation.LocalNavigator
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.navigation.FakeNavigator
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

val phones = standardShots
val largeText = ShotSpec(fontScale = 1.8f)
val tablet = ShotSpec(width = 900, height = 700, isDark = false)

fun picture(
    name: String,
    specs: List<ShotSpec> = phones,
    content: @Composable () -> Unit,
) = shoot(
    name,
    specs,
    theme = { spec, inner ->
        OnvoTheme(
            spec.isDark,
            spec.language,
        ) { CompositionLocalProvider(LocalNavigator provides FakeNavigator()) { OnvoSheetHost { inner() } } }
    },
    content = content,
)

fun named(
    id: String,
    name: String,
    verified: Boolean = false,
) = Author(id = id, username = name.lowercase().filter { it in 'a'..'z' }.ifEmpty { "user$id" }, displayName = name, isVerified = verified)

private fun ago(duration: Duration) = Clock.System.now() - duration

/** An inbox with one row of every kind. */
val everyKind: List<InboxRowState> =
    listOf(
        InboxRowState(
            entry(
                directFrom(
                    named("2", "Lina Haddad", verified = true),
                    "Rematch tonight? I found a faster line",
                    ago(2.minutes),
                    unread = 2,
                ),
            ),
            ME,
        ),
        InboxRowState(
            entry(
                groupNamed(
                    "7",
                    "Friday players",
                    "Omar",
                    message("3", "@you we need a fourth", id = "g").copy(createdAt = ago(14.minutes)),
                    unread = 5,
                    mention = "g",
                ),
            ),
            ME,
        ),
        InboxRowState(
            InboxEntry.Received(
                question("9", body = "What was the first game you ever finished?").copy(createdAt = ago(41.minutes), isSeen = false),
            ),
            ME,
        ),
        InboxRowState(
            entry(directFrom(named("4", "Jonas Bergström"), "See you there", ago(3.hours), mine = true, seen = true)),
            ME,
        ),
        InboxRowState(entry(directFrom(named("5", "نور الدين"), "وصلتني الدعوة، شكرًا", ago(5.hours))), ME),
        InboxRowState(
            entry(
                directFrom(named("6", "Maximiliana Konstantinopoulou-Featherstonehaugh"), null, ago(1.days)).let {
                    it.copy(lastMessage = it.lastMessage.copy(game = room))
                },
            ),
            ME,
        ),
        InboxRowState(
            entry(directFrom(named("8", "Tariq"), "ok", ago(2.days))),
            ME,
            unsent = Unsent.Draft("I was thinking we could"),
        ),
        InboxRowState(entry(directFrom(named("10", "Mina Park"), "Later!", ago(3.days), mine = true)), ME, unsent = Unsent.Failed),
        InboxRowState(
            entry(
                groupNamed(
                    "11",
                    "Level designers",
                    "Ana",
                    message("12", "New build is up", id = "h").copy(createdAt = ago(9.days)),
                    unread = 3,
                ).copy(muted = true),
            ),
            ME,
        ),
        InboxRowState(
            InboxEntry.Received(question("13", body = "hidden", isFlagged = true).copy(createdAt = ago(20.days), isSeen = true)),
            ME,
        ),
    )

private fun directFrom(
    peer: Author,
    body: String?,
    at: kotlin.time.Instant,
    unread: Int = 0,
    mine: Boolean = false,
    seen: Boolean = false,
) = direct(peer.id).copy(
    peer = peer,
    unread = unread,
    lastMessage = message(if (mine) ME else peer.id, body, id = "m${peer.id}").copy(createdAt = at, isSeen = seen),
)

private fun groupNamed(
    id: String,
    name: String,
    sender: String,
    last: me.onvo.domain.chats.ChatMessage,
    unread: Int,
    mention: String? = null,
) = group(id, unread = unread, last = last, sender = sender).copy(name = name, updatedAt = last.createdAt, mentionId = mention)

val rowsOfEveryKind = everyKind.toImmutableList()
