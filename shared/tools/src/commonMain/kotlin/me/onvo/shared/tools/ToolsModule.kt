package me.onvo.shared.tools

import kotlinx.coroutines.launch
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.domain.session.SessionScopedCache
import me.onvo.platform.media.SoundPlayer
import me.onvo.platform.media.SoundPlayerFactory
import me.onvo.platform.media.VoiceCapture
import me.onvo.platform.media.VoiceCaptureFactory
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

/** What the tools need from the phone. `ExtrasFeature` brings it into the app. */
val toolsModule =
    module {
        single<SoundPlayer> { SoundPlayerFactory().create() }
        single<VoiceCapture> { VoiceCaptureFactory().create() }
        single(named("tools.drafts")) { DraftCleaner(get()) } bind SessionScopedCache::class
    }

/** The next account does not find the drawings of the last one. */
internal class DraftCleaner(
    private val scope: AppCoroutineScope,
) : SessionScopedCache {
    override fun clearSession() {
        scope.scope.launch { DraftFiles.deleteAll() }
    }
}
