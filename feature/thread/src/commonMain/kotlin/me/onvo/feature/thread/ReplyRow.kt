package me.onvo.feature.thread

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.Strings
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.PendingReply
import me.onvo.domain.posts.Post
import me.onvo.shared.posts.card.FlaggedGate
import me.onvo.shared.posts.card.LikeAction
import me.onvo.shared.posts.card.PostAction
import me.onvo.shared.posts.card.PostFace
import me.onvo.shared.posts.card.PostHeader
import me.onvo.shared.posts.card.PostQuote
import me.onvo.shared.posts.card.PostSpeech
import me.onvo.shared.posts.card.postSpeechActions
import me.onvo.shared.posts.card.silent
import me.onvo.shared.posts.desk.LocalPostCommands
import me.onvo.shared.posts.desk.PostMenuButton
import me.onvo.shared.posts.media.PostMediaView
import me.onvo.shared.posts.text.PostBody

/** One reply. Answers stand further in, for two levels, along the line of what they answer. */
@Composable
internal fun ReplyRow(
    reply: Post,
    line: ReplyLine,
    threadOwner: Author?,
    isTinted: Boolean,
    onReply: () -> Unit,
    onTurn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val commands = LocalPostCommands.current
    val language = LocalLanguage.current
    var menuIsOpen by remember(reply.id) { mutableStateOf(false) }
    val tint by animateColorAsState(
        if (isTinted) OnvoTheme.colors.accentSoft else OnvoTheme.colors.accentSoft.copy(alpha = 0f),
        OnvoTheme.motion.fade(),
        label = "tint",
    )
    val spoken = remember(reply, language) { PostSpeech.words(reply, language) }
    val actions = remember(reply, language, commands, threadOwner) { postSpeechActions(commands, reply, language, threadOwner, onReply) }
    SwipeToReply(onReply, modifier) {
        ReplyColumns(
            author = reply.writer,
            line = line,
            modifier =
                Modifier
                    .drawBehind { drawRect(tint) }
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = Strings.text("post.reply", language),
                        onLongClickLabel = Strings.text("post.menu", language),
                        onLongClick = { menuIsOpen = true },
                        onClick = onReply,
                    ).semantics {
                        contentDescription = spoken
                        customActions = actions
                    },
        ) {
            PostHeader(reply.writer, reply.createdAt, Modifier.silent()) {
                PostMenuButton(reply, Modifier, menuIsOpen, { menuIsOpen = it }, threadOwner, onReply)
            }
            reply.guestId?.takeIf { reply.isGuestAuthor }?.let { GuestMark(it) }
            Column(Modifier.padding(top = 2.dp)) {
                FlaggedGate(reply) {
                    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                        reply.body?.takeIf { it.isNotBlank() }?.let { PostBody(it, Modifier.silent()) }
                        reply.media?.let { PostMediaView(reply, it) }
                        PostQuote(reply)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
                PostAction(
                    OnvoIcon.Comment,
                    tr("feed.a11y.replyTo", "name" to PostSpeech.name(reply.writer, language)),
                    onReply,
                    count = reply.counts.replies,
                )
                LikeAction(reply)
                PostAction(
                    OnvoIcon.Bookmark,
                    tr("post.bookmark"),
                    { commands.toggle(EngagementKind.Save, reply) },
                    isOn = reply.viewer.bookmarked,
                )
            }
            line.below?.let { BelowSwitch(it, onTurn) }
        }
    }
}

/** Tells one guest from another. */
@Composable
private fun GuestMark(id: String) {
    val short = id.take(6)
    val label = tr("feed.card.senderId", "id" to short)
    Text(
        OnvoFormat.leftToRight("#$short"),
        Modifier
            .padding(vertical = 2.dp)
            .background(OnvoTheme.colors.fill, OnvoShape.pill)
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .semantics { contentDescription = label },
        style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
        color = OnvoTheme.colors.textSecondary,
    )
}

/** Opens and closes what stands below an answer. A short branch needs no switch. */
@Composable
private fun BelowSwitch(
    below: ReplyLine.Below,
    onTurn: () -> Unit,
) {
    if (below.isOpen && below.count <= 1) return
    val title = if (below.isOpen) tr("posts.replies.hide") else tr("posts.replies.show", "count" to below.count)
    Row(
        Modifier.pressable(onClick = onTurn).heightIn(min = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (below.isOpen) OnvoIcon.ChevronUp else OnvoIcon.ChevronDown,
            null,
            size = 16.dp,
            tint = OnvoTheme.colors.textSecondary,
        )
        Text(
            title,
            style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoTheme.colors.textSecondary,
        )
    }
}

/** A reply on its way. It looks like the real one, only paler, until the server has it. */
@Composable
internal fun PendingReplyRow(
    reply: PendingReply,
    line: ReplyLine,
    onRetry: () -> Unit,
    onTakeBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ReplyColumns(reply.author, line, modifier.alpha(if (reply.hasFailed) 1f else 0.6f)) {
        PostHeader(reply.author, createdAt = null, isLink = false)
        PostBody(reply.body, Modifier.padding(top = 2.dp))
        if (reply.hasFailed) {
            Failed(reply, onRetry, onTakeBack)
        } else {
            Text(
                tr("feed.thread.sending"),
                Modifier.padding(vertical = OnvoSpacing.sm),
                style = OnvoTheme.type.caption,
                color = OnvoTheme.colors.textSecondary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Failed(
    reply: PendingReply,
    onRetry: () -> Unit,
    onTakeBack: () -> Unit,
) {
    // The server counts refused attempts too, so trying again at once would only take longer.
    val retryAt = (reply.state as? PendingReply.State.Failed)?.retryAt
    var mayRetry by remember(reply.state) { mutableStateOf(retryAt == null) }
    LaunchedEffect(reply.state) {
        if (retryAt != null) delay(retryAt - Clock.System.now())
        mayRetry = true
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), itemVerticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.heightIn(min = OnvoSize.touch).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OnvoIcon.Alert, null, size = 16.dp, tint = OnvoTheme.colors.danger)
            Text(
                tr("feed.thread.failed"),
                style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoTheme.colors.danger,
            )
        }
        OnvoButton(tr("timeline.retry"), onRetry, kind = ButtonKind.Secondary, size = ButtonSize.Small, enabled = mayRetry)
        OnvoButton(tr("confirm.cancel"), onTakeBack, kind = ButtonKind.Plain, size = ButtonSize.Small)
    }
}

/** Where faces and lines of a level stand. */
private class ReplyMeasure(
    val step: Dp,
    val showsRails: Boolean,
) {
    fun face(depth: Int): Dp = if (depth == 0) 34.dp else 28.dp

    /** The middle of the face of a level, where its line goes down. */
    fun rail(depth: Int): Dp = step * depth + face(depth) / 2
}

/** The face, the words and the lines that stored and unsent replies share. */
@Composable
private fun ReplyColumns(
    author: Author,
    line: ReplyLine,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Large text needs the width more than the reader needs the steps.
    val isLarge = LocalDensity.current.fontScale > 1.3f
    val measure = remember(isLarge) { if (isLarge) ReplyMeasure(10.dp, false) else ReplyMeasure(27.dp, true) }
    val color = OnvoTheme.colors.hairline
    Row(
        modifier
            .fillMaxWidth()
            .then(if (measure.showsRails) Modifier.replyRails(line, measure, color) else Modifier)
            .padding(horizontal = OnvoSpacing.page)
            .padding(start = measure.step * line.depth, top = TOP),
    ) {
        Box { PostFace(author, Modifier.silent(), size = measure.face(line.depth)) }
        Column(Modifier.padding(start = 10.dp).weight(1f), content = content)
    }
}

private val TOP = 12.dp
private val WIDTH = 2.dp
private val GAP = 5.dp

/** Lines lead from a face to the answers below it and turn into each of them with a soft corner. */
private fun Modifier.replyRails(
    line: ReplyLine,
    measure: ReplyMeasure,
    color: Color,
): Modifier = drawBehind {
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val page = OnvoSpacing.page.toPx()
    val stroke = Stroke(WIDTH.toPx(), cap = StrokeCap.Round)

    fun x(value: Float) = if (isRtl) size.width - page - value else page + value

    // Lines of the levels above pass by. The one this row hangs on also passes when more follow.
    for (level in 0 until line.depth) {
        if (line.leadsDown(level)) {
            val at = x(measure.rail(level).toPx())
            drawLine(color, Offset(at, 0f), Offset(at, size.height), WIDTH.toPx())
        }
    }
    val face = measure.face(line.depth).toPx()
    val middle = TOP.toPx() + face / 2
    if (line.depth > 0) {
        val from = measure.rail(line.depth - 1).toPx()
        val to = (measure.step * line.depth - GAP).toPx()
        if (to > from) {
            val radius = minOf(to - from, 10.dp.toPx())
            val path =
                Path().apply {
                    moveTo(from, 0f)
                    lineTo(from, middle - radius)
                    arcTo(Rect(from, middle - 2 * radius, from + 2 * radius, middle), 180f, -90f, false)
                    lineTo(to, middle)
                }
            drawContext.canvas.save()
            if (isRtl) {
                drawContext.transform.translate(size.width - page, 0f)
                drawContext.transform.scale(-1f, 1f, Offset.Zero)
            } else {
                drawContext.transform.translate(page, 0f)
            }
            drawPath(path, color, style = stroke)
            drawContext.canvas.restore()
        }
    }
    if (line.leadsDown(line.depth)) {
        val at = x(measure.rail(line.depth).toPx())
        drawLine(color, Offset(at, TOP.toPx() + face + GAP.toPx()), Offset(at, size.height), WIDTH.toPx(), StrokeCap.Round)
    }
}
