package me.onvo.ui.feature.home.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import me.onvo.domain.feature.feed.Post
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.feature.compose.IdentityAvatarButton
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.onvoGlassCircle
import me.onvo.ui.theme.pressScale

/**
 * Pinned bottom reply bar matching iOS `ThreadDetailView.composer`:
 * optional replying-to chip with dismiss button, [IdentityAvatarButton] anonymous toggle,
 * 1..5 line pill text field with BiDi auto-direction, and 38dp tinted glass send button.
 */
@Composable
internal fun ThreadDetailComposer(
    draft: String,
    onDraftChange: (String) -> Unit,
    isAnonymous: Boolean,
    onToggleAnonymous: (Boolean) -> Unit,
    replyingTo: Post?,
    onClearReplyingTo: () -> Unit,
    isSending: Boolean,
    focusRequester: FocusRequester,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canSend = draft.trim().isNotEmpty() && !isSending
    val sendInteraction = remember { MutableInteractionSource() }
    val placeholder = tr(if (isAnonymous) "compose.replyPlaceholderAnon" else "compose.replyPlaceholder")

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(OnvoColor.systemBackground)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(
                    start = OnvoSpacing.md,
                    end = OnvoSpacing.md,
                    top = OnvoSpacing.sm,
                    bottom = OnvoSpacing.xs,
                ),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        if (replyingTo != null) {
            val guestName = tr("guest.name")
            val targetName = if (replyingTo.isAnonymous) guestName else replyingTo.displayAuthorName(fallback = guestName)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = tr("replyModal.replyingTo", "name" to targetName),
                    style = OnvoFont.caption1,
                    color = OnvoColor.secondaryLabel,
                )
                CupertinoIcon(
                    iconCode = CupertinoIcons.xmarkCircleFill,
                    size = 16.dp,
                    tint = OnvoColor.secondaryLabel,
                    contentDescription = tr("common.close"),
                    modifier = Modifier.clickable(onClick = onClearReplyingTo),
                )
                Spacer(modifier = Modifier.weight(1f))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            verticalAlignment = Alignment.Bottom,
        ) {
            IdentityAvatarButton(
                isAnonymous = isAnonymous,
                onToggle = onToggleAnonymous,
                size = 34.dp,
            )

            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .background(
                            color = OnvoColor.secondarySystemBackground,
                            shape = RoundedCornerShape(OnvoRadius.xxl),
                        ).padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (draft.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = OnvoFont.body.autoDirection(),
                        color = OnvoColor.placeholderText,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                    textStyle = OnvoFont.body.autoDirection().copy(color = OnvoColor.label),
                    cursorBrush = SolidColor(OnvoColor.brand),
                    minLines = 1,
                    maxLines = 5,
                )
            }

            Box(
                modifier =
                    Modifier
                        .onvoGlassCircle(
                            variant = GlassVariant.Tinted(OnvoColor.brand),
                            diameter = 38.dp,
                        ).pressScale(sendInteraction)
                        .alpha(if (canSend) 1f else 0.45f)
                        .clickable(
                            interactionSource = sendInteraction,
                            indication = null,
                            enabled = canSend,
                            role = Role.Button,
                            onClick = onSend,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                if (isSending) {
                    AdaptiveCircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                } else {
                    CupertinoIcon(
                        iconCode = CupertinoIcons.arrowUp,
                        size = 16.dp,
                        tint = Color.White,
                        contentDescription = tr("ask.send"),
                    )
                }
            }
        }
    }
}
