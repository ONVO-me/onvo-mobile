package me.onvo.feature.projects.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Card
import me.onvo.design.components.FactPill
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.Hairline
import me.onvo.design.components.Hint
import me.onvo.design.components.SectionHeader
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GamePlayLink
import me.onvo.domain.build.Project
import me.onvo.feature.projects.release.Release

/** The private address that lets friends play without the Store. */
@Composable
internal fun LinkSection(
    state: ProjectState,
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val link = project.link
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("studio.section.link"), subtitle = if (link == null) tr("studio.section.link.note") else null)
        Card(spacing = OnvoSpacing.lg) {
            if (link == null) NoLink(state, project, onIntent) else SharedLink(state, project, link, onIntent)
        }
    }
}

@Composable
private fun NoLink(
    state: ProjectState,
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
) {
    val guests = state.form?.allowsGuests ?: project.listing.guests
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        Hint(
            tr(if (guests) "studio.link.guests.note" else "studio.link.account.note"),
            icon = if (guests) OnvoIcon.People else OnvoIcon.Lock,
        )
        Hint(tr("studio.link.noReview"), icon = OnvoIcon.CheckCircle)
        Hint(tr(if (project.live == null) "studio.link.storeHidden" else "studio.link.storeSame"), icon = OnvoIcon.Store)
    }
    // The large button at the top says it already.
    if (project.latest > 0 && !state.isLinkNext) ChangeLink(state, onIntent)
}

@Composable
private fun SharedLink(
    state: ProjectState,
    project: Project,
    link: GamePlayLink,
    onIntent: (ProjectIntent) -> Unit,
) {
    FlowLayout {
        FactPill(tr("studio.link.isLive", "version" to link.version))
        FactPill(
            tr(if (link.guests) "studio.link.guests" else "studio.link.account"),
            icon = if (link.guests) OnvoIcon.People else OnvoIcon.Lock,
        )
    }
    AddressField(state.linkUrl.orEmpty()) { onIntent(ProjectIntent.CopyLink) }
    FlowLayout {
        OnvoButton(tr("studio.link.share"), {
            onIntent(ProjectIntent.SendLink)
        }, icon = OnvoIcon.Share, kind = ButtonKind.Secondary, size = ButtonSize.Small)
        OnvoButton(
            tr("studio.link.qr"),
            { onIntent(ProjectIntent.Open(ProjectSheet.Code)) },
            icon = OnvoIcon.QrCode,
            kind = ButtonKind.Secondary,
            size = ButtonSize.Small,
        )
        OnvoButton(
            tr("studio.link.open"),
            { onIntent(ProjectIntent.OpenLink) },
            icon = OnvoIcon.ArrowUpRight,
            kind = ButtonKind.Secondary,
            size = ButtonSize.Small,
        )
    }
    if (!state.model.isCurrent || link.version != project.latest) {
        Hairline()
        Text(tr("studio.link.changed"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        if (!state.isLinkNext) ChangeLink(state, onIntent)
    }
    Hairline()
    OnvoButton(
        tr(if (project.live == null) "studio.link.offline" else "studio.link.retire"),
        { onIntent(ProjectIntent.OpenRelease(Release.RemoveLink)) },
        kind = ButtonKind.Destructive,
        size = ButtonSize.Small,
        enabled = state.canWrite,
    )
}

@Composable
private fun ChangeLink(
    state: ProjectState,
    onIntent: (ProjectIntent) -> Unit,
) = OnvoButton(
    tr(linkTitle(state.model)),
    { onIntent(ProjectIntent.OpenRelease(Release.Link)) },
    icon = OnvoIcon.Link,
    kind = ButtonKind.Inverse,
    enabled = state.canWrite,
)

/** The address in one line. A tap copies it. */
@Composable
private fun AddressField(
    url: String,
    onCopy: () -> Unit,
) {
    val colors = OnvoTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onCopy, tr("studio.link.copy"), shape = OnvoShape.lg, scale = 0.99f)
            .semantics(mergeDescendants = true) {}
            .background(colors.fill, OnvoShape.lg)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        Text(
            url.removePrefix("https://"),
            Modifier.weight(1f),
            style = OnvoTheme.type.meta.copy(textDirection = TextDirection.Ltr),
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
        Icon(OnvoIcon.Copy, null, size = 19.dp, tint = colors.textSecondary)
    }
}
