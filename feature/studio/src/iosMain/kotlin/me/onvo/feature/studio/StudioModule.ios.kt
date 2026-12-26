package me.onvo.feature.studio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.upload.CheckResult
import me.onvo.upload.CheckedGame
import me.onvo.upload.GameUpload
import me.onvo.upload.GameUploads
import me.onvo.upload.ImportProblem
import me.onvo.upload.ImportRefusal
import me.onvo.upload.PickedFiles
import me.onvo.upload.UploadTarget
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val studioPlatformModule: Module =
    module {
        single<GameUploads> { IosGameUploads() }
    }

private class IosGameUploads : GameUploads {
    override val current: StateFlow<GameUpload?> = MutableStateFlow(null)

    override suspend fun check(
        files: PickedFiles,
        entry: String?,
    ): CheckResult = CheckResult.Refused(
        fileName = files.addresses.firstOrNull()?.substringAfterLast('/').orEmpty(),
        refusal = ImportRefusal(ImportProblem.Access),
    )

    override fun discard(game: CheckedGame) = Unit

    override fun start(
        game: CheckedGame,
        target: UploadTarget,
    ) = Unit

    override fun goOn() = Unit

    override fun stop() = Unit

    override fun forget() = Unit
}
