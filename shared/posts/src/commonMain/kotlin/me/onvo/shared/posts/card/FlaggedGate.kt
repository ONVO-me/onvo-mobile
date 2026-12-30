package me.onvo.shared.posts.card

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.Post

/**
 * Covers harmful content until the reader asks for it. What is hidden is not even composed, so no
 * picture loads and nothing is read aloud. An edited post asks again.
 */
@Composable
fun FlaggedGate(
    post: Post,
    content: @Composable () -> Unit,
) {
    if (!post.isFlagged) {
        content()
        return
    }
    var isShown by rememberSaveable(post.id, post.body, post.flaggedReason) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        if (isShown) {
            content()
            OnvoButton(tr("posts.flagged.hide"), { isShown = false }, kind = ButtonKind.Secondary, size = ButtonSize.Small)
        } else {
            Warning(post.flaggedReason) { isShown = true }
        }
    }
}

@Composable
private fun Warning(
    reason: String?,
    onShow: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(OnvoTheme.colors.fill, OnvoShape.xl).padding(OnvoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Icon(OnvoIcon.EyeOff, null, size = 18.dp, tint = OnvoTheme.colors.warning)
            Text(tr("posts.flagged.title"), style = OnvoTheme.type.label, color = OnvoTheme.colors.text)
        }
        Text(tr(FlaggedReason.of(reason).key), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        OnvoButton(
            tr("posts.flagged.show"),
            onShow,
            Modifier.padding(top = OnvoSpacing.sm),
            kind = ButtonKind.Secondary,
            size = ButtonSize.Small,
        )
    }
}

/** The codes of the moderation never become words on the screen: a new one says the general thing. */
internal enum class FlaggedReason(
    val key: String,
    private vararg val codes: String,
) {
    Harassment("posts.flagged.harassment", "harassment", "bullying"),
    Hate("posts.flagged.hate", "hate", "hate_speech"),
    Sexual("posts.flagged.sexual", "sexual", "nudity"),
    Violence("posts.flagged.violence", "violence"),
    SelfHarm("posts.flagged.selfHarm", "self_harm"),
    Other("posts.flagged.other"),
    ;

    companion object {
        private val SEPARATORS = Regex("[\\s-]+")

        fun of(code: String?): FlaggedReason {
            val name = code?.trim()?.lowercase()?.replace(SEPARATORS, "_")
            return entries.firstOrNull { name in it.codes } ?: Other
        }
    }
}
