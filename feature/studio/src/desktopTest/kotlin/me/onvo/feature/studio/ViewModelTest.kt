package me.onvo.feature.studio

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** View models run on the clock of the test. */
@OptIn(ExperimentalCoroutinesApi::class)
internal abstract class ViewModelTest {
    protected val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun useTestClock() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun useRealClock() = Dispatchers.resetMain()

    /** Everything that is sent from now on. */
    protected fun <T> TestScope.collected(flow: Flow<T>): List<T> {
        val list = mutableListOf<T>()
        CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)).launch { flow.collect(list::add) }
        return list
    }
}
