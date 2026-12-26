package me.onvo.composeApp.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.io.files.Path
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.data.chats.ChatsRepositoryImpl
import me.onvo.data.chats.GroupsRepositoryImpl
import me.onvo.data.questions.QuestionsRepositoryImpl
import me.onvo.data.repository.MessagingRepositoryImpl
import me.onvo.data.session.accountOf
import me.onvo.domain.chats.ChatPresence
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.GroupsRepository
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.repository.MessagingRepository
import me.onvo.platform.db.DatabaseFilePathProvider
import org.koin.core.scope.Scope
import org.koin.dsl.bind
import org.koin.dsl.module

/** Direct conversations, groups and anonymous questions. */
val chatsModule =
    module {
        single { ChatPresence() }
        // From the start of the app: messages that wait since the last time go out without a screen.
        single(createdAtStart = true) {
            ChatsRepositoryImpl(
                api = get(),
                session = get(),
                token = accountOf(get()),
                live = get(),
                people = get(),
                follows = get(),
                folder = keptFolder("onvo-chats"),
                io = get<DispatcherProvider>().io,
                scope = mainScope(),
            )
        } bind ChatsRepository::class
        single<GroupsRepository> { GroupsRepositoryImpl(get()) }
        single<QuestionsRepository>(createdAtStart = true) {
            QuestionsRepositoryImpl(
                api = get(),
                session = get(),
                token = accountOf(get()),
                posts = get(),
                folder = keptFolder("onvo-answers"),
                io = get<DispatcherProvider>().io,
                scope = mainScope(),
            )
        }

        single<me.onvo.domain.repository.QuestionActions> {
            me.onvo.data.repository
                .QuestionActionsImpl(get())
        }
        single { MessagingRepositoryImpl(http = get()) }
        single<MessagingRepository> { get<MessagingRepositoryImpl>() }
        single<me.onvo.domain.repository.DirectMessagesRepository> { get<MessagingRepositoryImpl>() }
    }

/** What nothing else holds, unlike the cache that the system may empty at any time. */
private fun Scope.keptFolder(name: String) = Path(get<DatabaseFilePathProvider>().databaseFilePath(name))

/** Chats and questions change where screens read them, so no screen ever sees half of a change. */
private fun Scope.mainScope() = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().main)
