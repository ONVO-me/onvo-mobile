package me.onvo.feature.agents.access

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Chip
import me.onvo.design.components.EmptyState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.InfoNote
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SearchField
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.agents.AgentPermissions
import me.onvo.feature.agents.groupName
import me.onvo.feature.agents.parts.SheetActions
import me.onvo.feature.agents.parts.SkeletonGroups
import me.onvo.feature.agents.state.AgentLimits
import me.onvo.feature.agents.state.AgentLimits.Preset
import me.onvo.feature.agents.state.AgentLimits.Problem
import me.onvo.feature.agents.state.GamesState

/** Access put together permission by permission. The content of a tall sheet. */
@Composable
internal fun ColumnScope.AccessEditor(
    state: AccessState,
    onIntent: (AccessIntent) -> Unit,
) {
    val editor = state.editor ?: return
    val catalog = state.catalog.value
    val limits = editor.limits
    SheetHeader(tr("agents.access.title"), onClose = { onIntent(AccessIntent.CloseEditor) })
    when {
        catalog != null && limits != null -> Editor(editor, limits, catalog, state.games, onIntent)
        state.catalog.error != null ->
            EmptyState(
                title = tr("agents.error.network"),
                modifier = Modifier.weight(1f),
                icon = OnvoIcon.Cloud,
            ) {
                OnvoButton(
                    tr("agents.limits.retry"),
                    { onIntent(AccessIntent.LoadCatalog) },
                    icon = OnvoIcon.Refresh,
                    kind = ButtonKind.Secondary,
                )
            }
        else -> SkeletonGroups(listOf(2, 5), Modifier.padding(OnvoSpacing.page))
    }
}

@Composable
private fun ColumnScope.Editor(
    editor: EditorState,
    limits: AgentLimits,
    catalog: AgentPermissions,
    games: GamesState,
    onIntent: (AccessIntent) -> Unit,
) {
    val problem = limits.problem(catalog, games.ids)
    val groups = limits.groups(catalog, editor.query, LocalLanguage.current)
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = OnvoSpacing.page, end = OnvoSpacing.page, bottom = OnvoSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item("target") { AccessTarget(editor, limits, problem, games, onIntent) }
        item("presets") { Presets(limits, catalog, onIntent) }
        item("search") {
            SearchField(editor.query, { onIntent(AccessIntent.Search(it)) }, tr("agents.limits.search"))
        }
        if (groups.isEmpty()) item("none") { EmptyState(tr("agents.limits.noMatch"), icon = OnvoIcon.Search) }
        items(groups, key = { "group-" + it.category }) { group ->
            GroupedSection(title = groupName(group.category), isRaised = true) {
                for (permission in group.permissions) {
                    PermissionRow(permission, permission.id in limits.scopes) { onIntent(AccessIntent.Toggle(permission.id)) }
                }
            }
        }
        item("life") {
            GroupedSection(isRaised = true) { LifeRow(tr("agents.limits.duration"), limits.life) { onIntent(AccessIntent.EditLife(it)) } }
        }
        if (limits.needsRegistration) item("needs") { InfoNote(tr("agents.limits.needsGame")) }
    }
    SheetActions {
        if (limits.isSensitive(catalog)) {
            ToggleRow(tr("agents.limits.sensitive"), limits.isConfirmed, { onIntent(AccessIntent.Confirm(it)) }, icon = OnvoIcon.Warning)
        } else if (problem == Problem.NoScope) {
            Hint(tr("agents.limits.selectOne"))
        }
        OnvoButton(
            tr("agents.limits.apply"),
            { onIntent(AccessIntent.Apply) },
            size = ButtonSize.Large,
            fullWidth = true,
            enabled = problem == null,
        )
    }
}

@Composable
private fun Presets(
    limits: AgentLimits,
    catalog: AgentPermissions,
    onIntent: (AccessIntent) -> Unit,
) {
    val current = limits.preset(catalog)
    val haptics = rememberHaptics()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        Text(
            tr("agents.limits.presets") + if (current == null) " · " + tr("agents.access.custom") else "",
            Modifier.semantics { heading() },
            style = OnvoTheme.type.headline,
            color = OnvoTheme.colors.text,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            for (preset in limits.presets) {
                Chip(
                    tr(preset.key),
                    {
                        haptics.select()
                        onIntent(AccessIntent.Preset(preset))
                    },
                    isOn = preset == current,
                    role = Role.RadioButton,
                )
            }
        }
    }
}

private val Preset.key: String
    get() =
        when (this) {
            Preset.People -> "agents.limits.presetPeople"
            Preset.Community -> "agents.limits.presetCommunity"
            Preset.Build -> "agents.limits.presetBuild"
            Preset.Review -> "agents.access.read"
            Preset.Release -> "agents.limits.presetReleases"
        }

/** What the permissions are for: the account, a project, a new game or a game in the Store. */
@Composable
private fun AccessTarget(
    editor: EditorState,
    limits: AgentLimits,
    problem: Problem?,
    games: GamesState,
    onIntent: (AccessIntent) -> Unit,
) {
    val kind = limits.target.kind
    val haptics = rememberHaptics()

    fun aim(next: TargetKind) {
        haptics.select()
        onIntent(AccessIntent.Aim(next))
    }

    fun check(isOn: Boolean) = if (isOn) RowAccessory.Check else RowAccessory.None
    Column(
        Modifier.fillMaxWidth().animateContentSize(OnvoMotion.layout()),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        GroupedSection(title = tr("agents.limits.access"), isRaised = true) {
            ActionRow(
                tr("agents.limits.account"),
                { aim(TargetKind.Account) },
                detail = tr("agents.limits.accountText"),
                icon = OnvoIcon.Person,
                accessory = check(kind == TargetKind.Account),
            )
            ActionRow(
                tr("agents.access.game"),
                { if (kind == TargetKind.Account) aim(if (games.ids.isEmpty()) TargetKind.New else TargetKind.Mine) },
                icon = OnvoIcon.Games,
                accessory = check(kind != TargetKind.Account),
            )
        }
        if (kind == TargetKind.Account) return@Column
        GroupedSection(title = tr("agents.limits.project"), isRaised = true) {
            ActionRow(tr("agents.limits.myGames"), { aim(TargetKind.Mine) }, accessory = check(kind == TargetKind.Mine))
            if (kind == TargetKind.Mine) {
                ProjectRow(limits.target.game, games, { onIntent(AccessIntent.AimAtGame(it)) }, { onIntent(AccessIntent.LoadGames) })
            }
            ActionRow(tr("agents.limits.newGame"), { aim(TargetKind.New) }, accessory = check(kind == TargetKind.New))
            ActionRow(tr("agents.limits.published"), { aim(TargetKind.Published) }, accessory = check(kind == TargetKind.Published))
        }
        when (kind) {
            TargetKind.New ->
                OnvoTextField(
                    tr("agents.limits.id"),
                    editor.newId,
                    { onIntent(AccessIntent.TypeId(it)) },
                    error =
                        when (problem) {
                            Problem.Id -> tr("agents.limits.idError")
                            Problem.IdExists -> tr("agents.limits.idExists")
                            else -> null
                        },
                    isLatin = true,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false),
                )
            TargetKind.Published -> Published(editor, limits, games, onIntent)
            else -> Unit
        }
    }
}

@Composable
private fun Published(
    editor: EditorState,
    limits: AgentLimits,
    games: GamesState,
    onIntent: (AccessIntent) -> Unit,
) {
    OnvoTextField(
        tr("agents.limits.link"),
        editor.link,
        { onIntent(AccessIntent.TypeLink(it)) },
        prompt = "onvo.me/games/…",
        hint = if (editor.lookup == LinkLookup.Looking) tr("common.loading") else null,
        error = editor.lookup.textKey?.let { tr(it) },
        isLatin = true,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
    )
    val id = limits.target.game ?: return
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(games.cover(id), games.title(id), Modifier.width(52.dp), aspect = CoverAspect.Square, radius = OnvoRadius.md)
        Column {
            Text(games.title(id), style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold), color = OnvoTheme.colors.text)
            Text(tr("agents.limits.remix"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
    }
}
