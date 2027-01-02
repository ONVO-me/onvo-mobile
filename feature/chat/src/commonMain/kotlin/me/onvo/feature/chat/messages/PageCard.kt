package me.onvo.feature.chat.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.result.AppResult
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.autoDirection
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.PastedPage
import me.onvo.domain.people.Author
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostMedia
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.session.SessionScopedCache
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.shared.people.AuthorName
import org.koin.compose.koinInject

/**
 * Session-scoped cache of resolved pasted profile/post cards in chats (`PageCards` in `PageCard.swift`).
 * Cleared on account switch via [SessionScopedCache].
 */
class PageCards(
    private val people: PeopleRepository,
    private val posts: PostsRepository,
) : SessionScopedCache {
    @Immutable
    sealed interface Content {
        data class Person(
            val author: Author,
        ) : Content

        data class PostItem(
            val post: Post,
        ) : Content

        data object Unknown : Content
    }

    private val known = MutableStateFlow<Map<PastedPage, Content>>(emptyMap())
    val entries: StateFlow<Map<PastedPage, Content>> = known.asStateFlow()

    private val inFlight = mutableMapOf<PastedPage, CompletableDeferred<Unit>>()

    suspend fun load(page: PastedPage) {
        if (page in known.value) return
        inFlight[page]?.let {
            it.await()
            return
        }
        val gate = CompletableDeferred<Unit>()
        inFlight[page] = gate
        try {
            val found =
                when (page) {
                    is PastedPage.Profile ->
                        when (val res = people.load(page.username)) {
                            is AppResult.Success -> Content.Person(res.value.author)
                            is AppResult.Failure -> Content.Unknown
                        }
                    is PastedPage.Post ->
                        when (val res = posts.load(page.postId)) {
                            is AppResult.Success -> Content.PostItem(res.value)
                            is AppResult.Failure -> Content.Unknown
                        }
                }
            known.update { it + (page to found) }
        } finally {
            inFlight.remove(page)
            gate.complete(Unit)
        }
    }

    override fun clearSession() {
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
        known.value = emptyMap()
    }
}

/** A profile or a post pasted inside a chat: who it is, or what they wrote. A tap opens it. */
@Composable
internal fun PageCard(
    page: PastedPage,
    modifier: Modifier = Modifier,
    cards: PageCards = koinInject(),
) {
    val navigator = LocalNavigator.current
    val map by cards.entries.collectAsStateWithLifecycle()
    val content = map[page]
    LaunchedEffect(page) { cards.load(page) }

    val shape = RoundedCornerShape(OnvoRadius.bubble)
    val colors = OnvoTheme.colors
    val open = {
        when (page) {
            is PastedPage.Profile -> navigator.open(Route.Profile(page.username))
            is PastedPage.Post -> navigator.open(Route.Thread(page.postId))
        }
    }

    Column(
        modifier =
            modifier
                .widthIn(max = 300.dp)
                .fillMaxWidth()
                .pressable(open, shape = shape, role = Role.Button)
                .background(colors.card, shape)
                .border(1.dp, colors.hairline, shape)
                .padding(OnvoSpacing.md)
                .semantics(mergeDescendants = true) {},
    ) {
        when (content) {
            is PageCards.Content.Person -> PersonContent(content.author)
            is PageCards.Content.PostItem -> PostContent(content.post)
            PageCards.Content.Unknown -> UnknownContent(page)
            null -> LoadingContent()
        }
    }
}

@Composable
private fun PersonContent(person: Author) {
    val colors = OnvoTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(person.avatarUrl, person.name, size = 48.dp, isBusiness = person.isBusiness)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AuthorName(
                person,
                style = OnvoTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            if (person.username.isNotBlank()) {
                Text(
                    "@${person.username}",
                    style = OnvoTheme.type.meta,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            person.bio?.takeIf { it.isNotBlank() }?.let { bio ->
                Text(
                    bio,
                    style = OnvoTheme.type.meta.autoDirection(),
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(OnvoIcon.ChevronRight, null, size = 16.dp, tint = colors.textTertiary)
    }
}

@Composable
private fun PostContent(post: Post) {
    val colors = OnvoTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        post.author?.let { author ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(author.avatarUrl, author.name, size = 24.dp, isBusiness = author.isBusiness)
                AuthorName(
                    author,
                    style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.text,
                )
                if (author.username.isNotBlank()) {
                    Text(
                        "@${author.username}",
                        style = OnvoTheme.type.caption,
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        post.question?.body?.takeIf { it.isNotBlank() }?.let { question ->
            Text(
                question,
                style = OnvoTheme.type.meta.autoDirection(),
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        post.body?.takeIf { it.isNotBlank() }?.let { body ->
            Text(
                body,
                style = OnvoTheme.type.callout.autoDirection(),
                color = colors.text,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val picture =
            when (val media = post.media) {
                is PostMedia.Image -> media.url.takeIf { it.isNotBlank() }
                is PostMedia.Drawing -> media.url.takeIf { it.isNotBlank() }
                is PostMedia.Movie -> media.poster ?: media.backdrop
                is PostMedia.Song -> media.artwork
                else -> null
            }
        if (picture != null && post.game == null) {
            RemoteImage(
                url = picture,
                label = null,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(OnvoRadius.md)),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun UnknownContent(page: PastedPage) {
    val colors = OnvoTheme.colors
    val address =
        when (page) {
            is PastedPage.Profile -> "onvo.me/${page.username}"
            is PastedPage.Post -> "onvo.me/posts/${page.postId}"
        }
    Row(
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OnvoIcon.Link, null, size = 18.dp, tint = colors.textSecondary)
        Text(
            address,
            style = OnvoTheme.type.callout,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LoadingContent() {
    Row(
        Modifier.skeleton(),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkeletonCircle(size = 40.dp)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SkeletonLine(width = 120.dp, height = 10.dp)
            SkeletonLine(width = 80.dp, height = 10.dp)
        }
        Spacer(Modifier.weight(1f))
    }
}
