@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    io.github.nativra.ui.ExperimentalNativraUiApi::class,
)

package me.onvo.ui.feature.dms

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.navigation.AdaptiveTopBar
import io.github.nativra.ui.navigation.UIKitUIBarButtonItem
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.uikit.UIKitImage
import me.onvo.domain.feature.feed.MediaKind
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.messaging.Message
import me.onvo.presentation.feature.dms.DirectThreadViewModel
import me.onvo.ui.common.CatalogLabel
import me.onvo.ui.common.LocalOnvoStrings
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.VideoPlayerSurface
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.resolve
import me.onvo.ui.common.tr
import me.onvo.ui.image.OnvoAsyncImage
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.onvoGlassCircle
import me.onvo.ui.theme.pressScale
import org.koin.compose.viewmodel.koinViewModel

/**
 * 1:1 DM thread screen mirroring iOS `DMThreadView.swift`, with fixes:
 * - Auto-BiDi directionality on every message bubble and composer draft.
 * - 5,000-character limit validation with toast feedback (`dm.long`).
 * - Renders media DMs (images, videos, catalog embeds, drawings) when the API returns them.
 * - Marks the thread read on open and refreshes `GET dms/unread/count`.
 */
@Composable
fun DirectThreadRoot(
    userId: String,
    username: String?,
    onBack: () -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DirectThreadViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalOnvoStrings.current
    val listState = rememberLazyListState()

    val resolvedUsername = state.peerUsername.ifBlank { username.orEmpty() }
    val title = if (resolvedUsername.isNotBlank()) "@$resolvedUsername" else tr("dm.title")
    val backLabel = tr("common.back")
    val refreshLabel = tr("dm.refresh")
    val profileLabel = tr("dm.openProfile")

    LaunchedEffect(userId, username) {
        viewModel.open(userId = userId, username = username)
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is DirectThreadViewModel.Effect.ShowError -> {
                ToastCenter.error(effect.message.resolve(strings))
            }
        }
    }

    val lastMessageId = state.messages.lastOrNull()?.id
    LaunchedEffect(lastMessageId, state.sentSequence) {
        if (state.messages.isNotEmpty()) {
            // Index 0 is the header item; messages occupy 1..messages.size.
            listState.animateScrollToItem(state.messages.size)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OnvoColor.systemGroupedBackground)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        val refreshEnabled = !state.isLoading && !state.sending
        AdaptiveTopBar(
            title = {
                Text(
                    text = title,
                    style = OnvoFont.headline,
                    color = OnvoColor.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = backLabel,
                        tint = OnvoColor.label,
                    )
                }
            },
            actions = {
                IconButton(onClick = { onOpenProfile(resolvedUsername.ifBlank { userId }) }) {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = profileLabel,
                        tint = OnvoColor.label,
                    )
                }
                IconButton(onClick = viewModel::refresh, enabled = refreshEnabled) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = refreshLabel,
                        tint = if (refreshEnabled) OnvoColor.label else OnvoColor.tertiaryLabel,
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = OnvoColor.systemGroupedBackground,
                titleContentColor = OnvoColor.label,
            ),
            iosTitle = title,
            iosLeadingItems = listOf(
                UIKitUIBarButtonItem(
                    image = UIKitImage.SystemName("chevron.backward"),
                    onClick = onBack,
                    accessibilityLabel = backLabel,
                ),
            ),
            iosTrailingItems = listOf(
                UIKitUIBarButtonItem(
                    image = UIKitImage.SystemName("person"),
                    onClick = { onOpenProfile(resolvedUsername.ifBlank { userId }) },
                    accessibilityLabel = profileLabel,
                ),
                UIKitUIBarButtonItem(
                    image = UIKitImage.SystemName("arrow.clockwise"),
                    enabled = refreshEnabled,
                    onClick = viewModel::refresh,
                    accessibilityLabel = refreshLabel,
                ),
            ),
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            item(key = "__dm_thread_header") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.xs),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        state.isLoading || state.isLoadingEarlier -> {
                            AdaptiveCircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = OnvoColor.brand,
                            )
                        }
                        state.failed -> {
                            TextButton(onClick = viewModel::retry) {
                                Text(
                                    text = tr("timeline.retry"),
                                    style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                    color = OnvoColor.brand,
                                )
                            }
                        }
                        state.hasMore && state.messages.isNotEmpty() -> {
                            TextButton(onClick = viewModel::loadEarlier) {
                                Text(
                                    text = tr("dm.earlier"),
                                    style = OnvoFont.subheadline.copy(fontWeight = FontWeight.Medium),
                                    color = OnvoColor.brand,
                                )
                            }
                        }
                    }
                }
            }

            items(state.messages, key = { it.id }) { message ->
                MessageBubbleRow(message = message)
            }
        }

        ThreadComposerBar(
            draft = state.draft,
            sending = state.sending,
            canSend = state.canSend,
            onDraftChange = viewModel::editDraft,
            onSend = viewModel::send,
        )
    }
}

@Composable
private fun MessageBubbleRow(message: Message) {
    val mine = message.isFromMe
    val bubbleShape = RoundedCornerShape(OnvoRadius.xl)
    val textColor = if (mine) Color.White else OnvoColor.label

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        if (mine) Spacer(Modifier.width(40.dp))

        val bubbleModifier = Modifier
            .widthIn(max = 300.dp)
            .clip(bubbleShape)
            .then(
                if (mine) Modifier.background(OnvoColor.brandGradient)
                else Modifier.background(OnvoColor.secondarySystemBackground),
            )
            .padding(horizontal = 14.dp, vertical = 9.dp)

        Column(
            modifier = bubbleModifier,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            BubbleContent(content = message.content, textColor = textColor)
        }

        if (!mine) Spacer(Modifier.width(40.dp))
    }
}

@Composable
private fun BubbleContent(
    content: PostContent,
    textColor: Color,
) {
    when (content) {
        is PostContent.Text -> {
            val body = content.text.takeIf { it.isNotBlank() } ?: tr("dm.attachment")
            Text(
                text = body,
                style = OnvoFont.body.autoDirection(),
                color = textColor,
            )
        }
        is PostContent.Media -> {
            content.media.forEach { item ->
                when (item.kind) {
                    MediaKind.Video -> {
                        VideoPlayerSurface(
                            url = item.url,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp, max = 220.dp)
                                .clip(RoundedCornerShape(OnvoRadius.md)),
                        )
                    }
                    MediaKind.Image, MediaKind.Gif -> {
                        OnvoAsyncImage(
                            url = item.url,
                            contentDescription = tr("dm.attachment"),
                            contentScale = ContentScale.Crop,
                            placeholder = OnvoColor.tertiarySystemFill,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = 220.dp)
                                .clip(RoundedCornerShape(OnvoRadius.md)),
                        )
                    }
                }
            }
            content.text?.takeIf { it.isNotBlank() }?.let { caption ->
                Text(
                    text = caption,
                    style = OnvoFont.body.autoDirection(),
                    color = textColor,
                )
            }
            if (content.media.isEmpty() && content.text.isNullOrBlank()) {
                Text(
                    text = tr("dm.attachment"),
                    style = OnvoFont.body.autoDirection(),
                    color = textColor,
                )
            }
        }
        is PostContent.Drawing -> {
            OnvoAsyncImage(
                url = content.imageUrl,
                contentDescription = tr("dm.attachment"),
                contentScale = ContentScale.Crop,
                placeholder = OnvoColor.tertiarySystemFill,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 220.dp)
                    .clip(RoundedCornerShape(OnvoRadius.md)),
            )
            content.text?.takeIf { it.isNotBlank() }?.let { caption ->
                Text(text = caption, style = OnvoFont.body.autoDirection(), color = textColor)
            }
        }
        is PostContent.Music -> {
            CatalogLabel(
                title = content.track.title,
                subtitle = content.track.artist.takeIf { it.isNotBlank() },
                artworkUrl = content.track.artworkUrl,
            )
            content.text?.takeIf { it.isNotBlank() }?.let { caption ->
                Text(text = caption, style = OnvoFont.body.autoDirection(), color = textColor)
            }
        }
        is PostContent.Movie -> {
            CatalogLabel(
                title = content.movie.title,
                subtitle = content.movie.type.takeIf { it.isNotBlank() },
                artworkUrl = content.movie.posterUrl ?: content.movie.backdropUrl,
            )
            content.text?.takeIf { it.isNotBlank() }?.let { caption ->
                Text(text = caption, style = OnvoFont.body.autoDirection(), color = textColor)
            }
        }
        is PostContent.Repost -> {
            val body = content.text?.takeIf { it.isNotBlank() }
                ?: content.originalPost.excerpt.takeIf { it.isNotBlank() }
                ?: tr("dm.attachment")
            Text(text = body, style = OnvoFont.body.autoDirection(), color = textColor)
        }
        is PostContent.Code -> {
            val body = content.text?.takeIf { it.isNotBlank() } ?: content.code.ifBlank { tr("dm.attachment") }
            Text(text = body, style = OnvoFont.body.autoDirection(), color = textColor)
        }
    }
}

@Composable
private fun ThreadComposerBar(
    draft: String,
    sending: Boolean,
    canSend: Boolean,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    val overLimit = draft.length > DirectThreadViewModel.MAX_DM_CHARACTERS
    val showCounter = draft.length >= 4500
    val sendInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(OnvoColor.systemBackground),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
        if (showCounter) {
            Text(
                text = "${draft.length}/${DirectThreadViewModel.MAX_DM_CHARACTERS}",
                style = OnvoFont.caption2,
                color = if (overLimit) OnvoColor.destructive else OnvoColor.secondaryLabel,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(top = OnvoSpacing.xs, end = OnvoSpacing.md),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(OnvoRadius.xxl))
                    .background(OnvoColor.secondarySystemBackground)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                if (draft.isEmpty()) {
                    Text(
                        text = tr("dm.message"),
                        style = OnvoFont.body.autoDirection(),
                        color = OnvoColor.placeholderText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    enabled = !sending,
                    maxLines = 4,
                    textStyle = OnvoFont.body.autoDirection().copy(color = OnvoColor.label),
                    cursorBrush = SolidColor(OnvoColor.brand),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            IconButton(
                onClick = onSend,
                enabled = canSend,
                interactionSource = sendInteraction,
                modifier = Modifier
                    .size(38.dp)
                    .pressScale(sendInteraction)
                    .alpha(if (canSend) 1f else 0.45f)
                    .onvoGlassCircle(
                        variant = GlassVariant.Tinted(OnvoColor.brand),
                        diameter = 38.dp,
                    )
                    .clip(CircleShape),
            ) {
                if (sending) {
                    AdaptiveCircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.ArrowUpward,
                        contentDescription = tr("ask.send"),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
