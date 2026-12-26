package me.onvo.feature.projects.project

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import me.onvo.core.format.OnvoFormat
import me.onvo.core.paging.PagedPhase
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.cardSurface
import me.onvo.design.components.skeleton
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.build.ListingForm
import me.onvo.domain.build.Project
import me.onvo.domain.games.GameLimits
import me.onvo.feature.projects.StudioText
import me.onvo.feature.projects.builds.BuildRow
import me.onvo.navigation.GameFocus

/** The four editors, each with what is set there now. */
@Composable
internal fun PageSection(
    state: ProjectState,
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val form = state.form ?: ListingForm.of(project.listing)
    val pictures =
        state.model.edits
            ?.artwork
            ?.size ?: project.listing.images.size
    val players =
        if (form.isOnline) {
            StudioText.joined(trPlural("studio.players.max", form.capacity), StudioText.access(form.allowsGuests))
        } else {
            tr("studio.players.mode.solo")
        }

    @Composable
    fun row(
        kind: EditorKind,
        icon: OnvoIcon,
        detail: String,
        value: String? = null,
    ) = ActionRow(
        tr(kind.titleKey),
        { onIntent(ProjectIntent.Open(ProjectSheet.Editor(kind))) },
        detail = detail,
        icon = icon,
        value = value,
        accessory = RowAccessory.Chevron,
        enabled = state.model.work == null,
    )
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("projects.section.page"))
        GroupedSection {
            row(EditorKind.Details, OnvoIcon.Text, tr("studio.section.listing.note"))
            row(
                EditorKind.Artwork,
                OnvoIcon.Image,
                tr("studio.section.artwork.note"),
                OnvoFormat.leftToRight("$pictures / ${GameLimits.images}"),
            )
            row(EditorKind.Players, OnvoIcon.People, players)
            row(EditorKind.Display, OnvoIcon.PhoneDevice, tr("studio.display.layout.${form.layout.wire}"))
        }
    }
}

/** The newest versions and the way to all of them. */
@Composable
internal fun BuildsSection(
    state: ProjectState,
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val builds = state.model.builds
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("studio.section.builds")) {
            IconButton(
                OnvoIcon.Refresh,
                tr("studio.project.refresh"),
                { onIntent(ProjectIntent.RefreshVersions) },
                enabled = state.canWrite,
                size = 36.dp,
            )
        }
        GroupedSection {
            when {
                project.latest == 0 ->
                    Column(Modifier.padding(horizontal = OnvoSpacing.lg, vertical = 10.dp), Arrangement.spacedBy(4.dp)) {
                        Text(tr("studio.build.empty.title"), style = OnvoTheme.type.headline, color = OnvoTheme.colors.text)
                        Text(tr("studio.build.empty.body"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
                    }
                builds.items.isNotEmpty() -> {
                    for (build in builds.items.take(SHOWN)) {
                        BuildRow(build, project, { onIntent(ProjectIntent.Open(ProjectSheet.Version(build.version))) })
                    }
                    if (project.latest > SHOWN) {
                        ActionRow(
                            tr("studio.build.history"),
                            { onIntent(ProjectIntent.Open(ProjectSheet.History)) },
                            icon = OnvoIcon.Clock,
                            value = OnvoFormat.grouped(project.latest),
                            accessory = RowAccessory.Chevron,
                        )
                    }
                }
                builds.phase is PagedPhase.Failed ->
                    InfoNote(
                        tr("studio.build.failed"),
                        Modifier.padding(horizontal = OnvoSpacing.md),
                        OnvoIcon.Alert,
                        NoteTone.Neutral,
                        tr("timeline.retry"),
                    ) { onIntent(ProjectIntent.RetryBuilds) }
                else -> Column(Modifier.skeleton()) { repeat(2) { SkeletonRow() } }
            }
            ActionRow(
                tr("studio.build.new"),
                { onIntent(ProjectIntent.AddFiles) },
                detail = if (state.model.hasEdits) tr("projects.build.savesFirst") else null,
                icon = OnvoIcon.Upload,
                enabled = state.canWrite,
            )
        }
    }
}

/** Whether an AI agent can send versions of this game. */
@Composable
internal fun AgentSection(
    state: ProjectState,
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val agent = state.model.deployingAgent(Clock.System.now())
    val isFirst = project.latest == 0
    GroupedSection(modifier) {
        ActionRow(
            when {
                agent != null -> agent.givenName ?: tr("studio.agent.connected")
                else -> tr(if (isFirst) "studio.agent.setup" else "studio.agent.deploy")
            },
            { onIntent(ProjectIntent.OpenAgent) },
            detail =
                tr(
                    when {
                        agent != null -> if (agent.isLimitedToFiles) "studio.agent.limited.note" else "studio.agent.connected.note"
                        isFirst -> "studio.agent.setup.note"
                        else -> "studio.agent.deploy.note"
                    },
                ),
            icon = OnvoIcon.Bot,
            accessory = RowAccessory.Chevron,
            enabled = state.canWrite,
        )
    }
}

/** The server calls a key without a name "Agent key". */
private val AgentAccess.givenName: String? get() = label.takeUnless { it.isBlank() || it == "Agent key" }

/** Numbers of the Store page, and who is playing now. What is not known is not a zero. */
@Composable
internal fun StatsSection(
    state: ProjectState,
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val model = state.model
    val colors = OnvoTheme.colors
    val card = model.card
    val isAsking = !model.hasAskedNumbers && state.isOnline
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("studio.section.stats"))
        if (project.live == null && project.link == null) {
            Text(tr("studio.stats.empty"), style = OnvoTheme.type.callout, color = colors.textSecondary)
            return@Column
        }
        EvenGrid(STAT * LocalDensity.current.fontScale.coerceAtLeast(1f)) {
            StatTile("studio.stats.playing", model.impact?.players, isAsking, OnvoFormat::grouped)
            if (project.listing.isMultiplayer) StatTile("studio.stats.rooms", model.impact?.rooms, isAsking, OnvoFormat::grouped)
            if (project.live != null) {
                StatTile("studio.stats.plays", card?.plays, isAsking, OnvoFormat::compact)
                val rating = card?.ratingAverage?.takeIf { card.ratingCount > 0 }
                val words = rating?.let(OnvoFormat::average) ?: card?.let { tr("studio.stats.rating.none") }
                StatTile(
                    "studio.stats.rating",
                    isAsking,
                    { onIntent(ProjectIntent.OpenStore(GameFocus.Ratings)) },
                    hasValue = words != null,
                ) {
                    StatText(words, isNumber = rating != null)
                }
                StatTile("studio.stats.replies", card?.replyCount, isAsking, OnvoFormat::compact) {
                    onIntent(ProjectIntent.OpenStore(GameFocus.Replies))
                }
            }
        }
        if (project.live != null) {
            val since = StudioText.date(card?.publishedAt)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (since !=
                    null
                ) {
                    Text(tr("studio.stats.published") + " " + since, style = OnvoTheme.type.meta, color = colors.textSecondary)
                }
                Text(tr("studio.stats.note"), style = OnvoTheme.type.meta, color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun StatTile(
    title: String,
    value: Int?,
    isAsking: Boolean,
    text: (Int) -> String,
    onOpen: (() -> Unit)? = null,
) = StatTile(title, isAsking, onOpen, value != null) {
    if (value ==
        null
    ) {
        StatText(null, isNumber = false)
    } else {
        AnimatedCount(value, style = OnvoTheme.type.title, color = OnvoTheme.colors.text, text = text)
    }
}

@Composable
private fun StatText(
    text: String?,
    isNumber: Boolean,
) = Text(
    text ?: tr("studio.stats.unavailable"),
    style = if (isNumber) OnvoTheme.type.title.tabular() else OnvoTheme.type.label,
    color = if (text == null) OnvoTheme.colors.textSecondary else OnvoTheme.colors.text,
)

@Composable
private fun StatTile(
    title: String,
    isAsking: Boolean,
    onOpen: (() -> Unit)?,
    hasValue: Boolean,
    value: @Composable () -> Unit,
) {
    val tap = if (onOpen == null) Modifier else Modifier.pressable(onOpen, shape = OnvoShape.xl, scale = 0.97f)
    Column(
        tap
            .fillMaxWidth()
            .cardSurface(OnvoShape.xl)
            .semantics(mergeDescendants = true) {}
            .padding(OnvoSpacing.md),
        Arrangement.spacedBy(2.dp),
    ) {
        Box(Modifier.heightIn(min = 32.dp), Alignment.CenterStart) {
            if (isAsking && !hasValue) SkeletonLine(Modifier.skeleton(), width = 56.dp, height = 18.dp) else value()
        }
        Text(tr(title), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
}

private const val SHOWN = 3
private val STAT = 140.dp
