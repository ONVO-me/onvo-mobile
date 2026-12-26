package me.onvo.composeApp.di

import me.onvo.composeApp.play.AppPlayCatalog
import me.onvo.composeApp.play.MemberPlayAccount
import me.onvo.data.config.BaseUrlProvider
import me.onvo.feature.player.PlayAddresses
import me.onvo.feature.player.session.PlayAccount
import me.onvo.feature.player.session.PlayCatalog
import org.koin.dsl.module

/** What the running game knows about the rest of the app. The `PlayCenter` itself is bound by the player. */
val playModule =
    module {
        single {
            val addresses = get<BaseUrlProvider>().get()
            PlayAddresses(api = addresses.apiBaseUrl.trimEnd('/') + "/v3", web = addresses.webBaseUrl)
        }
        single<PlayAccount> { MemberPlayAccount(storage = get(), api = get(), dispatchers = get()) }
        single<PlayCatalog> { AppPlayCatalog(games = get(), rooms = get(), api = get()) }
    }
