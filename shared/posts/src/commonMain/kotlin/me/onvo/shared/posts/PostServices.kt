package me.onvo.shared.posts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import me.onvo.domain.media.MusicPlayer
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.posts.RepliesRepository
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.navigation.PublicAddress
import org.koin.mp.KoinPlatform

/** What posts and their sheets need to know and to change. One for the whole app. */
@Stable
class PostServices(
    val session: SessionStore,
    val posts: PostsRepository,
    val engagement: EngagementRepository,
    val replies: RepliesRepository,
    val music: MusicPlayer,
    val address: PublicAddress,
    /** Lives as long as the app: a post is deleted also when its screen closes at once. */
    internal val scope: CoroutineScope,
    val questions: QuestionsRepository? = null,
)

/** Replaces the services of the app, for tests. */
val LocalPostServices = staticCompositionLocalOf<PostServices?> { null }

/** Null in pictures of screens, where no app is running. */
@Composable
internal fun postServices(): PostServices? = LocalPostServices.current ?: KoinPlatform.getKoinOrNull()?.getOrNull<PostServices>()
