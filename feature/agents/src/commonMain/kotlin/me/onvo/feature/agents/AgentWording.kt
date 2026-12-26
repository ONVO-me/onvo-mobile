package me.onvo.feature.agents

import androidx.compose.runtime.Composable
import kotlin.time.Clock
import kotlin.time.Instant
import me.onvo.core.format.OnvoFormat
import me.onvo.design.text.formatDate
import me.onvo.design.text.formatTime
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.feature.agents.state.AgentSummary.Access
import me.onvo.feature.agents.state.AgentSummary.Activity
import me.onvo.feature.agents.state.AgentSummary.Title
import me.onvo.feature.agents.state.GamesState

/** Words for connections. */
@Composable
internal fun Title.words(): String = when (this) {
    Title.Agent -> tr("agents.row.agent")
    Title.Waiting -> tr("agents.row.waiting")
    Title.Unused -> tr("agents.row.unused")
    is Title.Name -> name
}

@Composable
internal fun Access.words(games: GamesState): String = when (this) {
    Access.Full -> tr("agents.access.fullShort")
    is Access.Game -> games.title(id)
    Access.Read -> tr("agents.access.read")
    Access.Limited -> tr("agents.access.limited")
}

@Composable
internal fun Activity.words(now: Instant = Clock.System.now()): String = when (this) {
    is Activity.LinkExpires -> tr("agents.row.linkExpires", "date" to formatTime(at))
    Activity.Disconnected -> tr("agents.row.disconnected")
    Activity.JustNow -> tr("agents.row.justNow")
    is Activity.LastUsed -> tr("agents.row.lastUsed", "when" to OnvoFormat.spoken(at, now, LocalLanguage.current))
    is Activity.Created -> tr("agents.detail.created") + " " + formatDate(at)
    Activity.Connected -> tr("agents.row.connected")
}

private val groups =
    setOf("games", "deployments", "data", "rooms", "library", "profile", "posts", "stories", "inbox", "notifications")

@Composable
internal fun groupName(category: String): String = tr("agents.group." + if (category in groups) category else "other")
