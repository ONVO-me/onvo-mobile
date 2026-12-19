package me.onvo.presentation.feature.social

import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.repository.ReportTarget
import me.onvo.domain.repository.ReportingRepository
import me.onvo.presentation.feature.profile.CollectionDispatchers

@OptIn(ExperimentalCoroutinesApi::class)
class ReportSheetViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val models = mutableListOf<ReportSheetViewModel>()

    @BeforeTest
    fun setup() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun cleanup() {
        models.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun createModel(repo: FakeReportingRepository) =
        ReportSheetViewModel(repo, CollectionDispatchers(dispatcher)).also { models += it }

    @Test
    fun defaultsToSpamAndSubmitsWithNullNoteWhenBlank() =
        runTest(dispatcher) {
            val repo = FakeReportingRepository()
            val vm = createModel(repo)

            assertEquals(ReportReason.Spam, vm.state.value.reason)
            assertEquals(6, ReportReason.entries.size)

            vm.onIntent(ReportSheetContract.Intent.NoteChanged("   "))
            vm.onIntent(ReportSheetContract.Intent.Submit(ReportTarget.Message, "m1"))
            assertTrue(vm.state.value.isSubmitting)

            // Duplicate submit while in flight is ignored.
            vm.onIntent(ReportSheetContract.Intent.Submit(ReportTarget.Message, "m1"))
            assertEquals(1, repo.calls.size)
            assertEquals(ReportTarget.Message, repo.calls[0].target)
            assertEquals("m1", repo.calls[0].targetId)
            assertEquals("spam", repo.calls[0].reason)
            assertNull(repo.calls[0].note)

            repo.calls[0].completeSuccess()
            assertFalse(vm.state.value.isSubmitting)
            assertEquals(ReportSheetContract.Effect.Submitted, vm.effect.first())
        }

    @Test
    fun submitsSelectedReasonAndTrimmedNoteAndAllowsRetryAfterFailure() =
        runTest(dispatcher) {
            val repo = FakeReportingRepository()
            val vm = createModel(repo)

            vm.onIntent(ReportSheetContract.Intent.ReasonSelected(ReportReason.Harassment))
            vm.onIntent(ReportSheetContract.Intent.NoteChanged("  repeated abuse  "))
            vm.onIntent(ReportSheetContract.Intent.Submit(ReportTarget.User, "u9"))

            assertEquals("harassment", repo.calls[0].reason)
            assertEquals("repeated abuse", repo.calls[0].note)

            repo.calls[0].completeFailure()
            assertFalse(vm.state.value.isSubmitting)
            assertTrue(vm.effect.first() is ReportSheetContract.Effect.Failed)

            vm.onIntent(ReportSheetContract.Intent.Submit(ReportTarget.User, "u9"))
            assertEquals(2, repo.calls.size)
            repo.calls[1].completeSuccess()
            assertEquals(ReportSheetContract.Effect.Submitted, vm.effect.first())
        }

    @Test
    fun enforcesMaxNoteLengthAndResetsDraftOnReopen() =
        runTest(dispatcher) {
            val vm = createModel(FakeReportingRepository())
            val oversized = "x".repeat(ReportSheetViewModel.MAX_NOTE_LENGTH + 50)
            vm.onIntent(ReportSheetContract.Intent.ReasonSelected(ReportReason.Violence))
            vm.onIntent(ReportSheetContract.Intent.NoteChanged(oversized))
            assertEquals(ReportSheetViewModel.MAX_NOTE_LENGTH, vm.state.value.note.length)
            assertEquals(ReportReason.Violence, vm.state.value.reason)

            vm.onIntent(ReportSheetContract.Intent.Reset)
            assertEquals(ReportReason.Spam, vm.state.value.reason)
            assertEquals("", vm.state.value.note)
            assertFalse(vm.state.value.isSubmitting)
        }
}

private data class ReportCall(
    val target: ReportTarget,
    val targetId: String,
    val reason: String,
    val note: String?,
    val deferred: CompletableDeferred<EmptyResult<AppError>> = CompletableDeferred(),
) {
    fun completeSuccess() = deferred.complete(AppResult.success(Unit))

    fun completeFailure() = deferred.complete(AppResult.failure(AppError.Network.NoConnection()))
}

private class FakeReportingRepository : ReportingRepository {
    val calls = mutableListOf<ReportCall>()

    override suspend fun report(
        target: ReportTarget,
        targetId: String,
        reason: String,
    ): EmptyResult<AppError> = report(target, targetId, reason, note = null)

    override suspend fun report(
        target: ReportTarget,
        targetId: String,
        reason: String,
        note: String?,
    ): EmptyResult<AppError> {
        val call = ReportCall(target, targetId, reason, note)
        calls += call
        return call.deferred.await()
    }
}
