package me.onvo.shared.posts.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.ImagePlaceholder
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artEdge
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.PostMedia
import me.onvo.shared.posts.text.directed

/** A film or a show over its own scene. The words stand on a scrim, so they are white in both themes. */
@Composable
fun MovieCard(
    movie: PostMedia.Movie,
    modifier: Modifier = Modifier,
) {
    val kind = tr(if (movie.isSeries) "feed.a11y.show" else "feed.a11y.movie", "title" to movie.title)
    Box(
        modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .clip(OnvoShape.xl)
            .artEdge(OnvoShape.xl)
            .semantics(mergeDescendants = true) {},
    ) {
        RemoteImage(
            movie.backdrop ?: movie.poster,
            label = kind,
            Modifier.matchParentSize(),
            placeholder = ImagePlaceholder.Tone(movie.title, showsInitial = false),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.82f))))
                .heightIn(min = 168.dp)
                .padding(OnvoSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.Bottom,
        ) {
            movie.poster?.let { RemoteImage(it, null, Modifier.size(58.dp, 86.dp).clip(OnvoShape.sm).artEdge(OnvoShape.sm)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    movie.title,
                    style = OnvoTheme.type.headline.directed(movie.title),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Facts(movie)
                movie.overview?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = OnvoTheme.type.caption.directed(it),
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun Facts(movie: PostMedia.Movie) {
    val facts =
        listOfNotNull(
            movie.runtimeMinutes?.takeIf { it > 0 }?.let { tr("media.minutes", "n" to it) },
            movie.year?.toString(),
        )
    val score = movie.rating?.takeIf { it > 0 }?.let { (it * 10).roundToInt() }
    if (facts.isEmpty() && score == null) return
    val style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
        if (score != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(OnvoIcon.Star, null, isSolid = true, size = 13.dp, tint = OnvoColors.Dark.star)
                Text("$score%", style = style, color = OnvoColors.Dark.star)
            }
        }
        for (fact in facts) Text(fact, style = style, color = Color.White.copy(alpha = 0.88f))
    }
}
