package me.onvo.composeApp.di

import android.content.Context
import kotlinx.coroutines.launch
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.design.media.OnvoImages
import me.onvo.domain.session.SessionScopedCache
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module

/** The pictures that somebody saw leave the phone together with their login. */
internal val picturesModule =
    module {
        single<SessionScopedCache>(named("pictures")) { PictureCache(androidContext(), get()) }
    }

private class PictureCache(
    private val context: Context,
    private val scope: AppCoroutineScope,
) : SessionScopedCache {
    override fun clearSession() {
        scope.scope.launch { OnvoImages.forgetAll(context) }
    }
}
