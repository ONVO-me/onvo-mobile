package me.onvo.feature.share.sheet

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.share.card.ShareCardData
import me.onvo.feature.share.card.ShareCardTemplate
import me.onvo.feature.share.item.ShareTarget
import me.onvo.feature.share.item.hasCard
import me.onvo.feature.share.link.MessageLinkRule
import me.onvo.feature.share.png
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.ShareItem
import me.onvo.platform.share.SaveResult
import me.onvo.platform.share.ShareApp
import me.onvo.platform.share.ShareLauncher
import me.onvo.platform.system.Clipboard

@Immutable
internal data class ShareState(
    val item: ShareItem,
    val card: ShareCardData,
    val side: Side,
    val template: ShareCardTemplate = ShareCardTemplate.Noir,
    val isMember: Boolean = false,
    val hasPlus: Boolean = false,
    /** Who can write through the own message link. Null for everything else. */
    val rule: MessageLinkRule? = null,
    /** A picture is on its way to another app. */
    val isBusy: Boolean = false,
) {
    enum class Side { Link, Card }

    /** Everybody can try a look on. Only its picture belongs to Plus. */
    val isLocked: Boolean get() = template.isPremium && !hasPlus
}

/** Where the picture of a card can go. */
internal enum class CardTarget { Instagram, Snapchat, Save, More }

internal sealed interface ShareIntent {
    data class Show(
        val side: ShareState.Side,
    ) : ShareIntent

    data class Choose(
        val template: ShareCardTemplate,
    ) : ShareIntent

    data object Copy : ShareIntent

    data class Open(
        val target: ShareTarget,
        val message: String,
    ) : ShareIntent

    data class More(
        val message: String,
    ) : ShareIntent

    /** [picture] draws the card in the size of a story. */
    data class Send(
        val target: CardTarget,
        val picture: suspend () -> ImageBitmap,
    ) : ShareIntent
}

internal sealed interface ShareEffect {
    data class OpenPage(
        val url: String,
    ) : ShareEffect

    data object NothingOpened : ShareEffect

    data class NotInstalled(
        val app: String,
    ) : ShareEffect

    data object Saved : ShareEffect

    data object SaveDenied : ShareEffect

    data object SaveFailed : ShareEffect
}

/** A post, a profile, the own message link or a question: as an address and as a picture. */
internal class ShareViewModel(
    item: ShareItem,
    showsCard: Boolean,
    session: SessionStore,
    address: PublicAddress,
    preferences: PreferencesRepository,
    private val clipboard: Clipboard,
    private val launcher: ShareLauncher,
) : MviViewModel<ShareState, ShareIntent, ShareEffect>(
        ShareState(
            item = item,
            card = ShareCardData.of(item, session.guestAvatarUrl.value, address.site),
            side = if (item.hasCard && (showsCard || item.url == null)) ShareState.Side.Card else ShareState.Side.Link,
        ),
    ) {
    init {
        combine(session.state, session.guestAvatarUrl) { state, guest ->
            val member = state.member
            update {
                copy(isMember = member != null, hasPlus = member?.permissions?.isPlus == true, card = card.copy(guestAvatarUrl = guest))
            }
        }.launchIn(viewModelScope)
        if (item.kind == ShareItem.Kind.MessageLink) {
            preferences.preferences.onEach { update { copy(rule = MessageLinkRule.of(it.shown)) } }.launchIn(viewModelScope)
            viewModelScope.launch { preferences.loadPreferences() }
        }
    }

    override fun onIntent(intent: ShareIntent) {
        when (intent) {
            is ShareIntent.Show -> update { copy(side = intent.side) }
            is ShareIntent.Choose -> update { copy(template = intent.template) }
            ShareIntent.Copy -> url?.let(clipboard::copy)
            is ShareIntent.Open -> url?.let { send(ShareEffect.OpenPage(intent.target.address(it, intent.message))) }
            is ShareIntent.More -> more(intent.message)
            is ShareIntent.Send -> if (!state.value.isLocked) picture(intent)
        }
    }

    private val url get() = state.value.item.url

    private fun more(message: String) {
        val item = state.value.item
        val url = item.url ?: return
        // The page of a post says everything in its preview.
        val text = if (item.kind == ShareItem.Kind.Post) url else "$message\n$url"
        viewModelScope.launch {
            if (!launcher.share(text, item.author.name)) send(ShareEffect.NothingOpened)
        }
    }

    private fun picture(intent: ShareIntent.Send) {
        if (state.value.isBusy) return
        update { copy(isBusy = true) }
        viewModelScope.launch {
            val png =
                try {
                    intent.picture().png()
                } finally {
                    update { copy(isBusy = false) }
                }
            if (png == null) return@launch send(ShareEffect.NothingOpened)
            when (intent.target) {
                CardTarget.Instagram -> sendTo(ShareApp.Instagram, "Instagram", png)
                CardTarget.Snapchat -> sendTo(ShareApp.Snapchat, "Snapchat", png)
                CardTarget.More -> if (!launcher.sharePicture(png)) send(ShareEffect.NothingOpened)
                CardTarget.Save -> send(launcher.savePicture(png, "onvo-${state.value.item.author.username}").effect())
            }
        }
    }

    private suspend fun sendTo(
        app: ShareApp,
        name: String,
        png: ByteArray,
    ) {
        if (!launcher.sendPicture(png, app)) send(if (launcher.has(app)) ShareEffect.NothingOpened else ShareEffect.NotInstalled(name))
    }
}

internal fun SaveResult.effect(): ShareEffect = when (this) {
    SaveResult.Saved -> ShareEffect.Saved
    SaveResult.Denied -> ShareEffect.SaveDenied
    SaveResult.Failed -> ShareEffect.SaveFailed
}
