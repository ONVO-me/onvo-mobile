package me.onvo.shared.tools.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.components.pressableRow
import me.onvo.design.media.ImagePlaceholder
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artEdge
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.media.CatalogItem
import me.onvo.domain.media.CatalogKind

/**
 * Poster or cover, title, and who made it or when.
 *
 * @param isCurrent marks the song that plays.
 * @param trailing buttons at the end of the row, beside its own touch area.
 */
@Composable
fun CatalogRow(
    item: CatalogItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    isCurrent: Boolean = false,
    detail: String? = item.subtitle,
    trailing: @Composable () -> Unit = {},
) {
    val colors = OnvoTheme.colors
    val kind =
        when (item.kind) {
            CatalogKind.Movie -> "feed.a11y.movie"
            CatalogKind.Tv -> "feed.a11y.show"
            CatalogKind.Song -> "feed.a11y.song"
        }
    val spoken = listOfNotNull(tr(kind, "title" to item.title), detail).joinToString()
    Row(modifier.fillMaxWidth().padding(end = OnvoSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .pressableRow(actionLabel = actionLabel, onClick = onClick)
                .padding(start = OnvoSpacing.page, end = OnvoSpacing.sm)
                .padding(vertical = OnvoSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Posters stand upright, covers of songs are square.
            val size = if (item.kind == CatalogKind.Song) Modifier.size(52.dp) else Modifier.size(52.dp, 76.dp)
            RemoteImage(
                item.picture,
                null,
                size.clip(OnvoShape.sm).artEdge(OnvoShape.sm),
                placeholder = ImagePlaceholder.Tone(item.title),
            )
            Column(
                Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken },
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    item.title,
                    style = OnvoTheme.type.label.copy(textDirection = TextDirection.Content),
                    color = if (isCurrent) colors.repost else colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!detail.isNullOrBlank()) {
                    Text(
                        detail,
                        style = OnvoTheme.type.meta.copy(textDirection = TextDirection.Content),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Box { trailing() }
    }
}
