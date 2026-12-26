package me.onvo.feature.rooms.support

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import me.onvo.mvi.MviViewModel

/** View models run on the test clock, and all of them end with the test. */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class ViewModelTest {
    protected val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private var count = 0

    @BeforeTest
    fun startMain() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun endMain() {
        store.clear()
        Dispatchers.resetMain()
    }

    protected fun <T : ViewModel> T.kept(): T = also { store.put("${count++}", it) }

    /** The sheet closed. */
    protected fun closeAll() = store.clear()

    protected fun <E> TestScope.effectsOf(model: MviViewModel<*, *, E>): List<E> {
        val seen = mutableListOf<E>()
        backgroundScope.launch(dispatcher) { model.effects.collect { seen += it } }
        return seen
    }
}
