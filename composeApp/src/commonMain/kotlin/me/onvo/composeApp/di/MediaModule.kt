package me.onvo.composeApp.di

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import me.onvo.data.media.CatalogRepositoryImpl
import me.onvo.data.media.GifRepositoryImpl
import me.onvo.data.media.MusicPlayerImpl
import me.onvo.data.media.gifKey
import me.onvo.domain.media.CatalogRepository
import me.onvo.domain.media.GifRepository
import me.onvo.domain.media.MusicPlayer
import me.onvo.domain.session.SessionScopedCache
import me.onvo.platform.media.MusicSessionFactory
import org.koin.dsl.binds
import org.koin.dsl.module

/** Songs, films and GIFs. */
val mediaModule =
    module {
        single<CatalogRepository> { CatalogRepositoryImpl(api = get()) }
        single {
            // The player of the system lives on the main thread.
            MusicPlayerImpl(MusicSessionFactory().create(), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        } binds arrayOf(MusicPlayer::class, SessionScopedCache::class)
        single<GifRepository> {
            val http =
                HttpClient(get<HttpClientEngineFactory<*>>()) {
                    install(HttpTimeout) { requestTimeoutMillis = 30_000 }
                }
            GifRepositoryImpl(http, gifKey())
        }
    }
