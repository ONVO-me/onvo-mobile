package me.onvo.feature.chat

import me.onvo.core.result.getOrNull
import me.onvo.domain.games.GameAddress
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.PastedGame
import me.onvo.domain.rooms.RoomCheck
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionScopedCache
import me.onvo.feature.chat.messages.PageCards
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.binds
import org.koin.dsl.module

internal val chatModule =
    module {
        single { PageCards(people = get(), posts = get()) } binds arrayOf(PageCards::class, SessionScopedCache::class)
        viewModel { (target: ChatTarget) ->
            val games = get<GamesRepository>()
            val rooms = get<RoomsRepository>()
            ChatViewModel(
                target = target,
                chats = get(),
                groups = get(),
                people = get(),
                uploads = get(),
                presence = get(),
                site = GameAddress.SITE,
                card = { pastedCard(it, games, rooms) },
            )
        }
    }

/** The card for a pasted address, or null when the server would refuse it and the address has to stay. */
private suspend fun pastedCard(
    pasted: PastedGame,
    games: GamesRepository,
    rooms: RoomsRepository,
): GameRef? {
    val share = pasted.share ?: return null
    val game = games.peek(share.id) ?: games.load(share.id).getOrNull() ?: return null
    val room = share.room ?: return GameRef.of(game, share.kind)
    val found = (rooms.check(game, room) as? RoomCheck.Found)?.details?.room ?: return null
    return if (found.listed && found.hasOpenSeat) GameRef.of(game, share.kind, room) else null
}
