package me.onvo.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * What a list says when it has nothing to show: a picture, one line, a hint and one way on.
 *
 *     EmptyState(tr("inbox.empty"), art = EmptyArt.Inbox, message = tr("inbox.empty.hint")) {
 *         OnvoButton(tr("inbox.share"), onShare, icon = OnvoIcon.Share)
 *     }
 *
 * [icon] instead of [art] is the quieter form, for a section inside a page.
 */
@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    art: EmptyArt? = null,
    icon: OnvoIcon? = null,
    message: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    Box(modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.xl, vertical = OnvoSpacing.xxl), Alignment.Center) {
        Column(
            Modifier.widthIn(max = 340.dp),
            Arrangement.spacedBy(OnvoSpacing.lg),
            Alignment.CenterHorizontally,
        ) {
            // At the largest text sizes the words need the room more than the picture.
            if (!isLargeText()) {
                when {
                    art != null -> EmptyArtImage(art)
                    icon != null ->
                        Box(Modifier.size(60.dp).background(colors.fill, CircleShape), Alignment.Center) {
                            Icon(icon, null, size = 26.dp, tint = colors.text)
                        }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    title,
                    Modifier.semantics { heading() },
                    style = type.title2,
                    color = colors.text,
                    textAlign = TextAlign.Center,
                )
                if (!message.isNullOrEmpty()) {
                    Text(message, style = type.callout, color = colors.textSecondary, textAlign = TextAlign.Center)
                }
            }
            action?.invoke()
        }
    }
}
