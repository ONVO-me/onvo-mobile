package me.onvo.ui.feature.home.detail

import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.domain.events.AppEvent
import me.onvo.domain.events.AppEvents
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.FeedEvent
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.StatusRepository
import me.onvo.presentation.feature.home.detail.ThreadDetailViewModel
import me.onvo.presentation.feature.home.detail.ThreadViewerIdentity
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val threadDetailFeatureModule =
    module {
        viewModel {
            val feedRepository: FeedRepository = get()
            val statusRepository: StatusRepository = get()
            val appEvents: AppEvents = get()
            val appScope: AppCoroutineScope = get()

            val viewerIdentity =
                statusRepository.status
                    .map { it.toViewerIdentity() }
                    .stateIn(
                        scope = appScope.scope,
                        started = SharingStarted.Eagerly,
                        initialValue = statusRepository.status.value.toViewerIdentity(),
                    )

            ThreadDetailViewModel(
                feedRepository = feedRepository,
                messagingRepository = get(),
                interactions = get(),
                dispatchers = get(),
                viewerIdentity = viewerIdentity,
                onRecordOpenEvent = { answerId ->
                    feedRepository.recordFeedEvents(
                        listOf(FeedEvent(id = answerId, type = "open")),
                    )
                },
                onReplyAdded = { postId ->
                    appEvents.emit(AppEvent.ReplyAdded(postId))
                },
            )
        }
    }

private fun AppStatus?.toViewerIdentity(): ThreadViewerIdentity =
    ThreadViewerIdentity(
        userId = this?.user?.id,
        displayName = this?.user?.displayName,
        username = this?.user?.username,
        avatarUrl = this?.user?.avatarUrl,
        guestAvatarUrl = this?.guestAvatarUrl,
    )
