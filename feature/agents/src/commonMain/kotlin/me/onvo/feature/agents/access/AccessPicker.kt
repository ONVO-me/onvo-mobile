package me.onvo.feature.agents.access

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.components.OnvoRow
import me.onvo.design.components.RowAccessory
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.agents.AgentLife
import me.onvo.feature.agents.parts.ChoiceRow
import me.onvo.feature.agents.state.AgentChoice.Kind
import me.onvo.feature.agents.state.GamesState

private val Kind.icon: OnvoIcon
    get() =
        when (this) {
            Kind.Full -> OnvoIcon.Key
            Kind.Game -> OnvoIcon.Games
            Kind.Read -> OnvoIcon.Eye
            Kind.Custom -> OnvoIcon.Sliders
        }

private val Kind.key: String get() = "agents.access." + name.lowercase()

/** What the next agent may do, and for how long. */
@Composable
internal fun AccessPicker(
    state: AccessState,
    onIntent: (AccessIntent) -> Unit,
    isRaised: Boolean,
    modifier: Modifier = Modifier,
    title: String? = tr("agents.access.title"),
) {
    val haptics = rememberHaptics()
    val choice = state.choice
    GroupedSection(title = title, modifier = modifier.animateContentSize(OnvoMotion.layout()), isRaised = isRaised) {
        Column(Modifier.selectableGroup()) {
            for (kind in Kind.entries) {
                ChoiceRow(
                    title = tr(kind.key),
                    detail = if (kind == Kind.Custom) null else tr(kind.key + "Text"),
                    icon = kind.icon,
                    isOn = choice.kind == kind,
                    onClick = {
                        haptics.select()
                        onIntent(AccessIntent.Choose(kind))
                    },
                )
            }
        }
        if (choice.kind == Kind.Game) {
            ProjectRow(choice.game, state.games, { onIntent(AccessIntent.ChooseGame(it)) }, { onIntent(AccessIntent.LoadGames) })
        }
        when {
            !state.needsCatalog -> Unit
            state.catalog.error != null ->
                ActionRow(tr("agents.limits.retry"), { onIntent(AccessIntent.LoadCatalog) }, icon = OnvoIcon.Refresh)
            else -> OnvoRow(tr("agents.limits.loading"), accessory = RowAccessory.Loading)
        }
        when (choice.kind) {
            null -> Unit
            // The editor asks for the time itself.
            Kind.Custom ->
                ActionRow(
                    tr("agents.access.customize"),
                    { onIntent(AccessIntent.Edit) },
                    icon = OnvoIcon.Sliders,
                    value = choice.limits?.let { trPlural("agents.limits.count", it.scopes.size) },
                    accessory = RowAccessory.Chevron,
                )
            else -> LifeRow(tr("agents.access.duration"), choice.life) { onIntent(AccessIntent.ChooseLife(it)) }
        }
    }
}

/** How long the access lasts, as a row with a menu. */
@Composable
internal fun LifeRow(
    title: String,
    life: AgentLife,
    onChoose: (AgentLife) -> Unit,
) = MenuRow(
    title = title,
    icon = OnvoIcon.Clock,
    value = tr(life.key),
    items = AgentLife.entries.map { MenuEntry(tr(it.key), isChecked = it == life) { onChoose(it) } },
)

private val AgentLife.key: String get() = "agents.duration." + name.lowercase()

/** Chooses one of the own projects. */
@Composable
internal fun ProjectRow(
    chosen: String?,
    games: GamesState,
    onChoose: (String) -> Unit,
    onRetry: () -> Unit,
) {
    val title = tr("agents.access.gameField")
    val projects = games.projects.value
    when {
        projects == null && games.projects.error != null ->
            ActionRow(tr("agents.limits.gamesError"), onRetry, detail = tr("common.retry"), icon = OnvoIcon.Refresh)
        projects == null -> OnvoRow(title, icon = OnvoIcon.Games, accessory = RowAccessory.Loading)
        projects.isEmpty() ->
            InfoNote(tr("agents.access.newGameHint"), Modifier.padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm))
        else ->
            MenuRow(
                title = title,
                icon = OnvoIcon.Games,
                value = chosen?.let(games::title) ?: tr("agents.access.chooseGame"),
                items = projects.map { MenuEntry(games.title(it.id), isChecked = it.id == chosen) { onChoose(it.id) } },
            )
    }
}

@Composable
private fun MenuRow(
    title: String,
    icon: OnvoIcon,
    value: String,
    items: List<MenuEntry>,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        ActionRow(title, { isOpen = true }, icon = icon, value = value, accessory = RowAccessory.Chevron)
        OnvoMenu(isOpen, { isOpen = false }, items, header = title)
    }
}
