package me.onvo.core.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

@OptIn(ExperimentalCoroutinesApi::class)
class SmallStateTest {
    @Test
    fun theDebouncerRunsTheNewestOnly() = runTest {
        val debouncer = Debouncer(this)
        val ran = mutableListOf<Int>()
        debouncer { ran += 1 }
        advanceTimeBy(200)
        debouncer { ran += 2 }
        advanceTimeBy(200)
        assertEquals(emptyList(), ran)
        advanceTimeBy(100)
        runCurrent()
        assertEquals(listOf(2), ran)
        debouncer { ran += 3 }
        debouncer.cancel()
        advanceTimeBy(1000)
        assertEquals(listOf(2), ran)
    }

    @Test
    fun aValueStaysWhileItIsRefreshed() {
        val problem = AppResult.failure(AppError.Network.ServerError(500))
        var state: LoadState<Int> = LoadState.Idle
        state = state.begin()
        assertTrue(state.isLoading)
        assertIs<LoadState.Failed>(state.finish(problem))
        state = state.finish(AppResult.success(1)).begin().finish(problem)
        assertEquals(1, state.value)
    }

    @Test
    fun pausesGrowUpToALimit() {
        val backoff = Backoff(chance = { 0.5 })
        val pauses = List(7) { backoff.next() - 100.milliseconds }
        assertEquals(listOf(2, 4, 8, 16, 32, 60, 60).map { it.seconds }, pauses)
        assertTrue(backoff.next(atLeast = 90.seconds) >= 90.seconds)
        backoff.reset()
        assertEquals(2.seconds, backoff.next() - 100.milliseconds)
    }
}
