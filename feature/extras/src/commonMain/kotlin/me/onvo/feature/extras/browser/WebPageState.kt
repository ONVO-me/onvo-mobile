package me.onvo.feature.extras.browser

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

internal enum class WebProblem {
    /** The address can not be opened here at all. */
    Refused,
    Unreachable,

    /** The certificate is wrong. There is no way around it, on purpose. */
    Unsafe,

    /** The page used more memory than there is. */
    Crashed,
}

/** What the web view is told to do. */
internal interface WebControls {
    fun back()

    fun forward()

    fun reload()

    fun stop()
}

/** One page of the browser with its history. The web view of the platform writes it. */
@Stable
internal class WebPageState(
    address: String,
) {
    private val first = WebRules.decide(address)

    /** Null when the address is nothing for a browser. */
    val start: String? = (first as? WebDecision.Load)?.url

    var url by mutableStateOf(start ?: address)
    var title by mutableStateOf("")
    var progress by mutableFloatStateOf(0f)
    var isLoading by mutableStateOf(start != null)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var problem by mutableStateOf(if (start == null) WebProblem.Refused else null)

    /** Counts up when the web view has to be made anew. */
    var generation by mutableIntStateOf(0)
        private set

    var controls: WebControls? = null

    val host: String get() = WebRules.host(url)

    fun retry() {
        if (start == null) return
        val wasGone = problem == WebProblem.Crashed || controls == null
        problem = null
        isLoading = true
        if (wasGone) generation++ else controls?.reload()
    }
}

/**
 * Shows [state]. The settings are those of a stranger's page: no files of the phone, no camera, no
 * place, no cookies of third parties and no way into the app.
 */
@Composable
internal expect fun WebPage(
    state: WebPageState,
    onOutside: (String) -> Unit,
    onRefused: () -> Unit,
    modifier: Modifier = Modifier,
)

/** The way back of the phone goes through the pages first. */
@Composable
internal expect fun BackInPage(
    isEnabled: Boolean,
    onBack: () -> Unit,
)
