package me.onvo.shared.posts.card

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import me.onvo.core.format.OnvoFormat
import me.onvo.design.controls.pressable
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.Post
import me.onvo.shared.posts.desk.LocalPostCommands
import me.onvo.shared.posts.desk.PostMenuButton
import me.onvo.shared.posts.media.PostMediaView
import me.onvo.shared.posts.text.PostBody

/**
 * The one thing a thread is about: complete, over the whole width, with the exact time and the
 * numbers in words.
 *
 * @param is24Hour how the device writes the time of day.
 */
@Composable
fun PostPage(
    post: Post,
    is24Hour: Boolean,
    modifier: Modifier = Modifier,
    onReply: () -> Unit,
) {
    val commands = LocalPostCommands.current
    val language = LocalLanguage.current
    var menuIsOpen by remember(post.id) { mutableStateOf(false) }
    val menu = @Composable { PostMenuButton(post, Modifier, menuIsOpen, { menuIsOpen = it }, onReply = onReply) }
    val spoken = remember(post, language) { PostSpeech.words(post, language) }
    val actions = remember(post, language, commands) { postSpeechActions(commands, post, language, onReply = onReply) }
    Column(modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page).padding(top = OnvoSpacing.md)) {
        post.repostedBy?.let { RepostLine(it) }
        if (post.question != null) PostQuestion(post, menu = menu)
        PostColumns(
            face = { PostFace(post.writer) },
            modifier =
                Modifier.semantics(mergeDescendants = true) {
                    contentDescription = spoken
                    customActions = actions
                },
        ) {
            PostHeader(post.writer, createdAt = null, Modifier.silent(), isStacked = true) { if (post.question == null) menu() }
            PostAudienceLine(post.audience, Modifier.silent().padding(top = 2.dp))
        }
        Column(Modifier.padding(top = OnvoSpacing.md), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
            FlaggedGate(post) {
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                    post.body?.takeIf { it.isNotBlank() }?.let { body ->
                        SelectionContainer { PostBody(body, style = pageStyle(body)) }
                    }
                    post.media?.let { PostMediaView(post, it, isPage = true) }
                    PostQuote(post)
                }
            }
        }
        Facts(post, is24Hour)
        HorizontalDivider(color = OnvoTheme.colors.hairline)
        PostActions(post, onReply = onReply)
        HorizontalDivider(color = OnvoTheme.colors.hairline)
    }
}

/** Long texts read better at the normal size, and so does everything that is large already. */
@Composable
private fun pageStyle(text: String) = if (text.length <= SHORT && LocalDensity.current.fontScale <= 1.3f) {
    OnvoTheme.type.title2.copy(fontWeight = FontWeight.Medium, lineHeight = OnvoTheme.type.callout.lineHeight)
} else {
    OnvoTheme.type.body
}

private const val SHORT = 280

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(
    post: Post,
    is24Hour: Boolean,
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (post.createdAt != Instant.DISTANT_PAST) {
            Text(
                OnvoFormat.dateTime(post.createdAt, is24Hour, LocalLanguage.current),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
            )
        }
        if (post.canRepost && post.counts.reposts > 0) Number(post, post.counts.reposts, tr("post.repostsLabel"))
        if (post.counts.likes > 0) Number(post, post.counts.likes, tr("post.likesLabel"))
    }
}

@Composable
private fun Number(
    post: Post,
    count: Int,
    label: String,
) {
    val commands = LocalPostCommands.current
    Row(
        Modifier
            .heightIn(min = 40.dp)
            .pressable(onClick = { commands.showReactions(post) })
            .semantics(mergeDescendants = true) { contentDescription = "${OnvoFormat.grouped(count)} $label" },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedCount(
            count,
            Modifier.silent(),
            style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.Bold),
            color = OnvoTheme.colors.text,
            text = { OnvoFormat.compact(it) },
        )
        Text(label, Modifier.silent(), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
}
