package me.onvo.composeApp.di

import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.data.games.GameBook
import me.onvo.data.games.GameCommentsRepositoryImpl
import me.onvo.data.games.GameLists
import me.onvo.data.games.GameLinksStoreImpl
import me.onvo.data.games.GameReleases
import me.onvo.data.games.GameSearchHistoryImpl
import me.onvo.data.games.GamesRepositoryImpl
import me.onvo.data.games.GamesSession
import me.onvo.data.games.LibraryRepositoryImpl
import me.onvo.data.games.LinksRepositoryImpl
import me.onvo.data.games.RatingsRepositoryImpl
import me.onvo.data.rooms.InvitesRepositoryImpl
import me.onvo.data.rooms.RoomsRepositoryImpl
import me.onvo.domain.games.GameCommentsRepository
import me.onvo.domain.games.GameLinksStore
import me.onvo.domain.games.GameSearchHistory
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.LibraryRepository
import me.onvo.domain.games.LinksRepository
import me.onvo.domain.games.RatingsRepository
import me.onvo.domain.rooms.InvitesRepository
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionScopedCache
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.domain.session.member
import org.koin.core.qualifier.named
import org.koin.core.scope.Scope
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module

private val memberId = named("games.member")

private fun Scope.memberId(): StateFlow<String?> = get(memberId)

/** Games, ratings, the library, rooms, invitations and the catalog. */
val gamesModule =
    module {
        single<StateFlow<String?>>(memberId) {
            val session = get<SessionStore>()
            session.state
                .map { it.member?.id }
                .stateIn(get<AppCoroutineScope>().scope, SharingStarted.Eagerly, session.me?.id)
        }
        single { GameBook() }
        single { GameReleases(get()) }
        single { GameLists(api = get(), book = get(), scope = get<AppCoroutineScope>().scope) }
        single {
            val releases = get<GameReleases>()
            GamesRepositoryImpl(
                api = get(),
                book = get(),
                lists = get(),
                scope = get<AppCoroutineScope>().scope,
                me = memberId(),
                releaseNotices = releases::of,
            )
        } bind GamesRepository::class
        single {
            RatingsRepositoryImpl(api = get(), book = get(), scope = get<AppCoroutineScope>().scope, me = memberId())
        } bind RatingsRepository::class
        single {
            val session = get<SessionStore>()
            GameCommentsRepositoryImpl(api = get(), book = get(), scope = get<AppCoroutineScope>().scope, me = { session.me })
        } bind GameCommentsRepository::class
        single {
            LibraryRepositoryImpl(api = get(), book = get(), lists = get(), scope = get<AppCoroutineScope>().scope)
        } bind LibraryRepository::class
        single { GameSearchHistoryImpl(get()) } binds arrayOf(GameSearchHistory::class, SessionScopedCache::class)
        single { LinksRepositoryImpl(api = get()) } bind LinksRepository::class
        single {
            GameLinksStoreImpl(links = get(), games = get(), store = get(), me = memberId())
        } binds arrayOf(GameLinksStore::class, SessionScopedCache::class)
        single {
            RoomsRepositoryImpl(
                api = get(),
                http = get(),
                book = get(),
                games = get(),
                store = get(),
                session = get<SessionStore>().state,
                scope = get<AppCoroutineScope>().scope,
            )
        } bind RoomsRepository::class
        single {
            InvitesRepositoryImpl(
                api = get(),
                store = get(),
                session = get<SessionStore>().state,
                scope = get<AppCoroutineScope>().scope,
                updates = getOrNull(),
            )
        } bind InvitesRepository::class
        single {
            GamesSession(
                scope = get<AppCoroutineScope>().scope,
                me = memberId(),
                book = get(),
                lists = get(),
                games = get(),
                ratings = get(),
                comments = get(),
                library = get(),
                rooms = get(),
                invites = get(),
            )
        }
    }
