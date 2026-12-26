package me.onvo.shared.cards.invite

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameCardState.Action
import me.onvo.domain.games.GameShareKind
import me.onvo.shared.cards.game.GameWords

/** The invitation on a story: a dark glass panel over the art of the game, which is dark in both themes. */
@Composable
fun StoryInvitePanel(
    facts: ShareCardFacts,
    onAction: (Action) -> Unit,
    onOpen: () -> Unit,
    onOpenCreator: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OnvoTheme(isDark = true, language = LocalLanguage.current) {
        Column(
            modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .glass(GlassVariant.Clear, OnvoShape.bubble)
                .padding(OnvoSpacing.lg)
                .animateContentSize(OnvoTheme.motion.control()),
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterHorizontally,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                facts.status?.let { status ->
                    val color = if (facts.isOpen) OnvoColors.Lemon else Color.White.copy(alpha = 0.72f)
                    Row(
                        Modifier.semantics(mergeDescendants = true) {},
                        Arrangement.spacedBy(5.dp),
                        Alignment.CenterVertically,
                    ) {
                        Icon(status.icon, null, isSolid = true, size = 16.dp, tint = color)
                        Label(status.text, style = OnvoTheme.type.meta, color = color)
                    }
                }
                Text(
                    facts.gameTitle,
                    Modifier.pressable(onClick = onOpen).heightIn(min = 40.dp).wrapContentHeight(),
                    style = OnvoTheme.type.title2,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                facts.creator?.let {
                    Text(
                        GameWords.handle(it),
                        Modifier.pressable(onClick = onOpenCreator).heightIn(min = 32.dp).wrapContentHeight(),
                        style = OnvoTheme.type.meta,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            ShareCardButton(facts.state.action, onAction, isPlainGame = facts.ref.kind == GameShareKind.Game)
            facts.storyHint?.let {
                Text(it, style = OnvoTheme.type.meta, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center)
            }
        }
    }
}

private val ShareCardFacts.storyHint: String?
    @Composable @ReadOnlyComposable
    get() =
        when {
            !isMember && isOpen -> tr("stories.guest.invitePrompt")
            waits && (state.action as? Action.Interest)?.isOn == true -> tr("invite.wait")
            else -> null
        }
