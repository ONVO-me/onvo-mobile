package me.onvo.feature.share.link

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.people.Author
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.questions.QuestionDraft
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.share.png
import me.onvo.feature.share.sheet.ShareEffect
import me.onvo.feature.share.sheet.effect
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.ShareItem
import me.onvo.platform.share.ShareLauncher
import me.onvo.platform.system.Clipboard
import me.onvo.shared.people.toSharePerson

@Immutable
internal data class MyLinkState(
    /** With badges and bio once the profile has arrived. Null while the session has no account yet. */
    val person: Author? = null,
    val bio: String? = null,
    val url: String? = null,
    val messageUrl: String? = null,
    val code: QrCode? = null,
    val isLarge: Boolean = false,
    val test: Test = Test.Idle,
    val isRefreshing: Boolean = false,
) {
    enum class Test { Idle, Sending, Sent }

    val hasUsername: Boolean get() = !person?.username.isNullOrEmpty()

    /** The own profile, for a picture or a link of it. */
    val profile: ShareItem? get() = person?.let { ShareItem(ShareItem.Kind.Profile, it.toSharePerson(), url, bio, isOwn = true) }

    /** The page where everybody can write without a name. */
    val messageLink: ShareItem? get() = person?.let { ShareItem(ShareItem.Kind.MessageLink, it.toSharePerson(), messageUrl, bio) }
}

internal sealed interface MyLinkIntent {
    data object Copy : MyLinkIntent

    data object Share : MyLinkIntent

    /** [picture] draws the code large enough to print. */
    data class Save(
        val picture: suspend () -> ImageBitmap,
    ) : MyLinkIntent

    data object Enlarge : MyLinkIntent

    /** Asks the own account a question, to see how it arrives. */
    data class Test(
        val text: String,
    ) : MyLinkIntent

    data object Refresh : MyLinkIntent
}

internal sealed interface MyLinkEffect {
    data class Went(
        val how: ShareEffect,
    ) : MyLinkEffect

    data object TestSent : MyLinkEffect

    data class Failed(
        val error: AppError,
    ) : MyLinkEffect
}

/** The own address: its code, the profile behind it, and the question to yourself. */
internal class MyLinkViewModel(
    private val session: SessionStore,
    private val people: PeopleRepository,
    private val questions: QuestionsRepository,
    private val address: PublicAddress,
    private val clipboard: Clipboard,
    private val launcher: ShareLauncher,
) : MviViewModel<MyLinkState, MyLinkIntent, MyLinkEffect>(MyLinkState()) {
    private var profile: Job? = null

    init {
        session.state
            .map { it.member?.author }
            .distinctUntilChangedBy { it?.id to it?.username }
            .onEach(::show)
            .launchIn(viewModelScope)
    }

    private fun show(author: Author?) {
        profile?.cancel()
        val username = author?.username.orEmpty()
        val url = username.ifEmpty { null }?.let(address::profile)
        update {
            MyLinkState(author, url = url, messageUrl = url?.let { address.ask(username) }, code = url?.let(::QrCode))
        }
        if (author == null || url == null) return
        // Only the badges and the bio depend on it, so a failure is not worth a word.
        profile =
            viewModelScope.launch {
                val known = (people.load(author.id) as? AppResult.Success)?.value ?: return@launch
                update { copy(person = known.author, bio = known.author.bio) }
            }
    }

    override fun onIntent(intent: MyLinkIntent) {
        val now = state.value
        when (intent) {
            MyLinkIntent.Copy -> now.url?.let(clipboard::copy)
            MyLinkIntent.Share ->
                now.url?.let { url ->
                    viewModelScope.launch { if (!launcher.share(url, now.person?.name)) send(MyLinkEffect.Went(ShareEffect.NothingOpened)) }
                }
            is MyLinkIntent.Save ->
                viewModelScope.launch {
                    val png = intent.picture().png()
                    val how = png?.let { launcher.savePicture(it, "onvo-${now.person?.username}-qr").effect() }
                    send(MyLinkEffect.Went(how ?: ShareEffect.SaveFailed))
                }
            MyLinkIntent.Enlarge -> update { copy(isLarge = !isLarge) }
            is MyLinkIntent.Test -> test(intent.text)
            MyLinkIntent.Refresh ->
                if (!now.isRefreshing) {
                    viewModelScope.launch {
                        update { copy(isRefreshing = true) }
                        val answer = session.refresh()
                        update { copy(isRefreshing = false) }
                        if (answer is AppResult.Failure) send(MyLinkEffect.Failed(answer.error))
                    }
                }
        }
    }

    private fun test(text: String) {
        val username = state.value.person?.username ?: return
        if (state.value.test != MyLinkState.Test.Idle) return
        update { copy(test = MyLinkState.Test.Sending) }
        viewModelScope.launch {
            when (val answer = questions.ask(QuestionDraft(username, text, isAnonymous = true))) {
                is AppResult.Success -> {
                    update { copy(test = MyLinkState.Test.Sent) }
                    send(MyLinkEffect.TestSent)
                }
                is AppResult.Failure -> {
                    update { copy(test = MyLinkState.Test.Idle) }
                    send(MyLinkEffect.Failed(answer.error))
                }
            }
        }
    }
}
