package me.onvo.shared.cards

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.domain.chats.ChatsRepository
import me.onvo.shared.cards.invite.RoomErrands
import org.koin.dsl.module

/** The cards of games and rooms. Exactly one feature lists it in its modules: share. */
val cardsModule =
    module {
        single {
            val scope = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().main)
            RoomErrands(
                scope = scope,
                play = get(),
                games = get(),
                rooms = get(),
                invites = get(),
                outbox = { get<ChatsRepository>().outbox },
                session = get(),
            )
        }
        single {
            val scope = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().main)
            CardServices(
                session = get(),
                games = get(),
                library = get(),
                rooms = get(),
                invites = get(),
                play = get(),
                chats = get(),
                people = get(),
                follows = get(),
                errands = get(),
                network = get(),
                clipboard = get(),
                scope = scope,
            )
        }
    }
