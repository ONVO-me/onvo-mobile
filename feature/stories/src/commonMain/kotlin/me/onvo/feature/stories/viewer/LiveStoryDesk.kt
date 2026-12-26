package me.onvo.feature.stories.viewer

import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Size
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatOutbox
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.anyGame
import me.onvo.feature.stories.platform.asBitmap
import me.onvo.feature.stories.platform.png
import me.onvo.platform.network.NetworkStatus
import me.onvo.platform.share.SaveResult
import me.onvo.platform.share.ShareLauncher

internal class LiveStoryDesk(
    private val chats: ChatOutbox,
    private val games: GamesRepository,
    private val network: NetworkStatus,
    private val launcher: ShareLauncher,
    private val context: PlatformContext,
    private val background: CoroutineDispatcher,
) : StoryDesk {
    override val isOnline: Boolean get() = network.isOnline.value

    override suspend fun reply(
        story: Story,
        text: String,
    ): EmptyResult<AppError> = chats.deliver(OutboxMessage.to(ChatID.Direct(story.user.id), text), story.id)

    override suspend fun art(story: Story): String? {
        val ref = story.anyGame ?: return null
        ref.image?.let { return it }
        val game = games.peek(ref.id) ?: (games.load(ref.id) as? AppResult.Success)?.value
        return game?.images?.let { it.getOrNull(ref.shot) ?: it.firstOrNull() }
    }

    override suspend fun save(
        address: String,
        name: String,
    ): PictureSaving {
        // The original, not the size of the screen. It is in the cache already most of the time.
        val request =
            ImageRequest
                .Builder(context)
                .data(address)
                .size(Size.ORIGINAL)
                .build()
        val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return PictureSaving.Failed
        val png = withContext(background) { runCatching { image.asBitmap().png() }.getOrNull() } ?: return PictureSaving.Failed
        return when (launcher.savePicture(png, name)) {
            SaveResult.Saved -> PictureSaving.Done
            SaveResult.Denied -> PictureSaving.NotAllowed
            SaveResult.Failed -> PictureSaving.Failed
        }
    }
}
