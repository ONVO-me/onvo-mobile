package me.onvo.feature.auth.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** Where the mail went, and the way to another address. [change] is what TalkBack says for that. */
@Composable
fun SentTo(
    account: String,
    change: String,
    onChange: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = OnvoTheme.colors
    Row(
        modifier.fillMaxWidth().background(colors.fill, OnvoShape.lg).padding(start = OnvoSpacing.lg, end = OnvoSpacing.lg, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OnvoIcon.Mail, null, size = 20.dp, tint = colors.textSecondary)
        Text(
            text = leftToRight(account),
            style = OnvoTheme.type.label,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        StepLink(tr("auth.code.change"), onChange, label = change, enabled = enabled)
    }
}
