package me.onvo.feature.projects.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.Project
import me.onvo.feature.projects.StudioText
import me.onvo.navigation.coverSource

/** The cover grows into the page of the project. */
internal val Project.coverName: String get() = "project/$id"

/** What a card does. */
internal class ProjectTaps(
    val open: () -> Unit,
    val play: () -> Unit,
    /** The menu of a long press. */
    val menu: Modifier,
    /** Its page stands beside the list. */
    val isChosen: Boolean = false,
)

/** The game that was worked on last, with its art in full. */
@Composable
internal fun ProjectHero(
    project: Project,
    hasEdits: Boolean,
    numbers: ProjectNumbers?,
    taps: ProjectTaps,
    isWide: Boolean,
    modifier: Modifier = Modifier,
) {
    val title = StudioText.title(project)
    val speech = speech(project, hasEdits, numbers)
    val art = @Composable { place: Modifier ->
        Box(place) {
            CoverImage(
                project.listing.cover,
                title,
                Modifier.fillMaxWidth().coverSource(project.coverName, OnvoShape.xxl),
                radius = OnvoRadius.xxl,
            )
            if (!isWide) ProjectStatusMark(project.status, Modifier.align(Alignment.TopStart).padding(OnvoSpacing.md), isOnArt = true)
        }
    }
    val words = @Composable { place: Modifier ->
        Row(place, Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                if (isWide) ProjectStatusMark(project.status)
                Text(
                    title,
                    style = if (isWide) OnvoTheme.type.title else OnvoTheme.type.title2,
                    color = OnvoTheme.colors.text,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Facts(project, hasEdits, numbers, isShort = false)
            }
            if (project.latest > 0) PlayButton(taps.play)
        }
    }
    val card =
        modifier.then(taps.menu).chosen(taps.isChosen).pressable(taps.open, shape = OnvoShape.xxl, scale = 0.98f).semantics {
            contentDescription =
                speech
        }
    if (isWide) {
        Row(card, Arrangement.spacedBy(OnvoSpacing.xl), Alignment.CenterVertically) {
            art(Modifier.widthIn(max = 460.dp).fillMaxWidth(0.5f))
            words(Modifier.weight(1f))
        }
    } else {
        Column(card, Arrangement.spacedBy(OnvoSpacing.md)) {
            art(Modifier.fillMaxWidth())
            words(Modifier.fillMaxWidth())
        }
    }
}

/** One of the other games: small art beside the words, or above them in very large text. */
@Composable
internal fun ProjectTile(
    project: Project,
    hasEdits: Boolean,
    numbers: ProjectNumbers?,
    taps: ProjectTaps,
    modifier: Modifier = Modifier,
) {
    val title = StudioText.title(project)
    val speech = speech(project, hasEdits, numbers)
    val isLarge = isLargeText()
    val art = @Composable { place: Modifier ->
        CoverImage(project.listing.cover, title, place.coverSource(project.coverName, OnvoShape.lg), radius = OnvoRadius.lg)
    }
    val words = @Composable { place: Modifier ->
        Column(place, Arrangement.spacedBy(5.dp)) {
            Text(
                title,
                style = OnvoTheme.type.headline,
                color = OnvoTheme.colors.text,
                maxLines = if (isLarge) 4 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            ProjectStatusMark(project.status)
            Facts(project, hasEdits, numbers, isShort = true)
        }
    }
    val card =
        modifier
            .fillMaxWidth()
            .then(taps.menu)
            .chosen(taps.isChosen)
            .pressable(taps.open, shape = OnvoShape.lg, scale = 0.98f)
            .semantics { contentDescription = speech }
    if (isLarge) {
        Column(card, Arrangement.spacedBy(OnvoSpacing.md)) {
            art(Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                words(Modifier.weight(1f))
                if (project.latest > 0) PlayButton(taps.play)
            }
        }
    } else {
        Row(card, Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
            art(Modifier.width(124.dp))
            words(Modifier.weight(1f))
            if (project.latest > 0) PlayButton(taps.play)
        }
    }
}

/** A calm surface that reaches a little out of the card, so that nothing in it moves. */
@Composable
private fun Modifier.chosen(isChosen: Boolean): Modifier {
    if (!isChosen) return this
    val fill = OnvoTheme.colors.fill
    return semantics { selected = true }.drawBehind {
        val by = OnvoSpacing.sm.toPx()
        drawRoundRect(fill, Offset(-by, -by), Size(size.width + by * 2, size.height + by * 2), CornerRadius(OnvoRadius.xxl.toPx()))
    }
}

@Composable
private fun PlayButton(onClick: () -> Unit) =
    IconButton(OnvoIcon.Play, tr("studio.project.preview"), onClick, surface = IconButtonSurface.Fill, size = 44.dp)

@Composable
private fun Facts(
    project: Project,
    hasEdits: Boolean,
    numbers: ProjectNumbers?,
    isShort: Boolean,
) {
    val colors = OnvoTheme.colors
    val style = OnvoTheme.type.meta
    // The card says all of it in one sentence.
    Column(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(3.dp)) {
        Text(
            StudioText.facts(project, isShort),
            style = style,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (numbers?.plays != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                Number(OnvoIcon.Play, OnvoFormat.compact(numbers.plays))
                if (numbers.rating != null) Number(OnvoIcon.Star, OnvoFormat.average(numbers.rating))
            }
        }
        if (hasEdits) Text(tr("studio.card.unsaved"), style = style, color = colors.warning)
    }
}

@Composable
private fun Number(
    icon: OnvoIcon,
    text: String,
) {
    val color = OnvoTheme.colors.textSecondary
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, isSolid = true, size = 13.dp, tint = color)
        Text(text, style = OnvoTheme.type.meta, color = color)
    }
}

@Composable
private fun speech(
    project: Project,
    hasEdits: Boolean,
    numbers: ProjectNumbers?,
): String {
    val details =
        listOfNotNull(
            StudioText.facts(project),
            numbers?.plays?.let { tr("studio.stats.plays") + ": " + OnvoFormat.compact(it) },
            numbers?.rating?.let { tr("studio.stats.rating") + ": " + OnvoFormat.average(it) },
            if (hasEdits) tr("studio.card.unsaved") else null,
        )
    return tr(
        "studio.card.a11y",
        "title" to StudioText.title(project),
        "status" to StudioText.status(project.status),
        "details" to details.joinToString(". "),
    )
}
