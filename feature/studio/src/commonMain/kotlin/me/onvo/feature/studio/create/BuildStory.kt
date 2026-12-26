package me.onvo.feature.studio.create

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Hint
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

private val steps = listOf(OnvoIcon.Chat to "describe", OnvoIcon.PlayCircle to "play", OnvoIcon.Link to "share")

/** The three steps from an idea to friends who play it. */
@Composable
internal fun BuildStory(modifier: Modifier = Modifier) {
    val colors = OnvoTheme.colors
    Column(modifier) {
        Text(
            tr("membership.builder.guideLabel"),
            Modifier.padding(bottom = OnvoSpacing.lg).semantics { heading() },
            style = OnvoTheme.type.title2,
            color = colors.text,
        )
        steps.forEachIndexed { index, (icon, key) ->
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
            ) {
                Column(Modifier.fillMaxHeight(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                    Box(Modifier.size(44.dp).background(colors.accentSoft, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(icon, null, size = 21.dp, tint = colors.accent)
                    }
                    if (index < steps.lastIndex) {
                        Box(
                            Modifier
                                .width(2.dp)
                                .weight(1f)
                                .padding(bottom = 6.dp)
                                .background(colors.hairline, OnvoShape.pill),
                        )
                    }
                }
                Column(Modifier.weight(1f).padding(top = 9.dp, bottom = OnvoSpacing.xl), Arrangement.spacedBy(3.dp)) {
                    Text(tr("membership.builder.${key}Title"), style = OnvoTheme.type.headline, color = colors.text)
                    Text(tr("membership.builder.${key}Body"), style = OnvoTheme.type.callout, color = colors.textSecondary)
                }
            }
        }
        Hint(tr("studio.create.computer"), icon = OnvoIcon.Computer)
    }
}
