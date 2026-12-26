package me.onvo.design.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** The corners of a picture and its card share one center. */
private val CARD_PADDING = OnvoRadius.xl - OnvoRadius.md

/**
 * A link in a post, as one line. Pictures from other sites are not loaded: that would tell them who
 * is reading.
 */
@Composable
fun LinkCard(
    target: LinkTarget,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
) {
    val label = tr("media.openLink", "site" to target.site)
    MediaLine(
        title = target.site,
        subtitle = target.path.ifEmpty { null },
        modifier = modifier.pressable(onOpen, shape = OnvoShape.xl).semantics(mergeDescendants = true) { contentDescription = label },
        isAddress = true,
        art = {
            Box(Modifier.size(40.dp).background(OnvoTheme.colors.fillPressed, OnvoShape.md), contentAlignment = Alignment.Center) {
                if (target.youTubeId != null) {
                    Icon(OnvoIcon.PlayCircle, null, isSolid = true, tint = Color(0xFFFF3B30))
                } else {
                    Icon(OnvoIcon.Globe, null, size = 22.dp, tint = OnvoTheme.colors.textSecondary)
                }
            }
        },
        end = { Icon(OnvoIcon.ArrowUpRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary) },
    )
}

/** The card of a film, a song or another attached item. */
@Composable
fun ResourceCard(
    resource: MediaResource,
    modifier: Modifier = Modifier,
    onOpenLink: (url: String) -> Unit,
) {
    val link = resource.link
    val press = if (link == null) Modifier else Modifier.pressable({ onOpenLink(link) }, shape = OnvoShape.xl)
    when (resource.kind) {
        MediaResource.Kind.Film -> FilmCard(resource, modifier.then(press))
        MediaResource.Kind.Song -> MusicCard(resource.title, resource.subtitle, resource.image, modifier.then(press), opens = link != null)
        MediaResource.Kind.Other ->
            MusicCard(resource.title, resource.subtitle, resource.image, modifier.then(press), OnvoIcon.Link, link != null)
    }
}

/** A film over its own scene. */
@Composable
fun FilmCard(
    film: MediaResource,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().clip(OnvoShape.xl).semantics(mergeDescendants = true) {}, contentAlignment = Alignment.BottomStart) {
        Box(Modifier.matchParentSize()) {
            RemoteImage(film.backdrop ?: film.image, null, Modifier.fillMaxSize(), placeholder = ImagePlaceholder.Tone(film.title, false))
            Box(Modifier.fillMaxSize().background(FILM_SHADE))
            Box(Modifier.fillMaxSize().artEdge(OnvoShape.xl))
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 168.dp).padding(OnvoSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (film.image != null) RemoteImage(film.image, null, Modifier.size(58.dp, 86.dp).clip(OnvoShape.sm))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    film.title,
                    style = OnvoTheme.type.headline,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                FilmFacts(film)
                if (!film.overview.isNullOrEmpty()) {
                    Text(
                        film.overview,
                        style = OnvoTheme.type.caption.copy(textDirection = TextDirection.Content),
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private val FILM_SHADE = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.82f)))
private val FILM_STAR = Color(0xFFFFAE42)

@Composable
private fun FilmFacts(film: MediaResource) {
    if (film.score == null && film.minutes == null && film.year == null) return
    val quiet = Color.White.copy(alpha = 0.88f)
    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
        if (film.score != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(OnvoIcon.Star, null, isSolid = true, size = 13.dp, tint = FILM_STAR)
                Text("${film.score}%", style = OnvoTheme.type.caption, color = FILM_STAR)
            }
        }
        if (film.minutes != null) Text(tr("media.minutes", "n" to film.minutes), style = OnvoTheme.type.caption, color = quiet)
        if (film.year != null) Text(film.year.toString(), style = OnvoTheme.type.caption, color = quiet)
    }
}

/**
 * One line for a song or another item from a catalogue: picture, title and who made it.
 *
 * @param opens shows that a tap leaves for the provider.
 * @param end what stands at the end instead, such as a play button.
 */
@Composable
fun MusicCard(
    title: String,
    subtitle: String?,
    artwork: String?,
    modifier: Modifier = Modifier,
    icon: OnvoIcon = OnvoIcon.Music,
    opens: Boolean = false,
    end: (@Composable () -> Unit)? = null,
) {
    MediaLine(
        title = title,
        subtitle = subtitle,
        modifier = modifier.semantics(mergeDescendants = true) {},
        art = {
            RemoteImage(artwork, null, Modifier.size(56.dp).clip(OnvoShape.md)) {
                Box(Modifier.fillMaxSize().background(OnvoTheme.colors.fillPressed), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = OnvoTheme.colors.textSecondary)
                }
            }
        },
        end =
            end ?: if (opens) {
                { Icon(OnvoIcon.PlayCircle, null, isSolid = true, size = 28.dp, tint = OnvoTheme.colors.accent) }
            } else {
                null
            },
    )
}

/** A file: its name, its size or type, and what can be done with it at the end. */
@Composable
fun FileCard(
    name: String,
    detail: String?,
    modifier: Modifier = Modifier,
    icon: OnvoIcon = OnvoIcon.Document,
    onOpen: (() -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
) {
    MediaLine(
        title = name,
        subtitle = detail,
        modifier =
            modifier
                .then(
                    if (onOpen ==
                        null
                    ) {
                        Modifier
                    } else {
                        Modifier.pressable(onOpen, shape = OnvoShape.xl)
                    },
                ).semantics(mergeDescendants = true) {},
        art = {
            Box(Modifier.size(44.dp).background(OnvoTheme.colors.fillPressed, OnvoShape.md), contentAlignment = Alignment.Center) {
                Icon(icon, null, size = 22.dp, tint = OnvoTheme.colors.textSecondary)
            }
        },
        end = end,
    )
}

/** The first lines of a piece of code. It reads from left to right in every language. */
@Composable
fun CodeCard(
    code: String,
    language: String?,
    modifier: Modifier = Modifier,
    maxLines: Int = 8,
    onOpen: (() -> Unit)? = null,
) {
    val colors = OnvoTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .then(if (onOpen == null) Modifier else Modifier.pressable(onOpen, shape = OnvoShape.xl))
            .clip(OnvoShape.xl)
            .background(colors.fill)
            .semantics(mergeDescendants = true) {}
            .padding(OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(OnvoIcon.Code, null, size = 16.dp, tint = colors.textSecondary)
            if (!language.isNullOrEmpty()) {
                Text(language, style = OnvoTheme.type.caption, color = colors.textSecondary, maxLines = 1)
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                code.trimEnd(),
                Modifier.fillMaxWidth(),
                style = OnvoTheme.type.meta.merge(TextStyle(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr)),
                color = colors.text,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MediaLine(
    title: String,
    subtitle: String?,
    modifier: Modifier,
    isAddress: Boolean = false,
    art: @Composable () -> Unit,
    end: (@Composable () -> Unit)?,
) {
    // Addresses are written from left to right in every language.
    val direction = if (isAddress) TextDirection.Ltr else TextDirection.Content
    Row(
        modifier.fillMaxWidth().background(OnvoTheme.colors.fill, OnvoShape.xl).padding(CARD_PADDING),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        art()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                title,
                style = OnvoTheme.type.label.copy(textDirection = direction),
                color = OnvoTheme.colors.text,
                maxLines = if (isAddress) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    subtitle,
                    style = OnvoTheme.type.meta.copy(textDirection = direction),
                    color = OnvoTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        end?.invoke()
    }
}
