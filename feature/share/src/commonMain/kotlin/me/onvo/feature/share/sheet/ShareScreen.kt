package me.onvo.feature.share.sheet

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.text.Strings
import me.onvo.design.components.Choice
import me.onvo.design.components.SegmentedPills
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.Haptics
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.share.CollectEffects
import me.onvo.feature.share.item.hasCard
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.Route
import me.onvo.navigation.ShareItem
import me.onvo.navigation.Sheet
import me.onvo.shared.cards.share.Parcel
import me.onvo.shared.cards.share.RecipientStrip
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** What the sheet leads to. */
internal class ShareExits(
    val onPlans: () -> Unit = {},
    val onSettings: (AppLink.SettingsSection) -> Unit = {},
)

/** Shares a post, a profile, a question or the own message link: to chats, as an address or as a picture. */
@Composable
internal fun ShareRoot(sheet: Sheet.Share) {
    val model =
        koinViewModel<ShareViewModel>(key = "share.${sheet.item.kind}.${sheet.item.url ?: sheet.item.question}") {
            parametersOf(sheet.item, sheet.showsCard)
        }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    CollectEffects(model.effects) { if (it is ShareEffect.OpenPage) navigator.openUrl(it.url) else toasts.show(it, haptics) }
    ShareScreen(
        state,
        model::onIntent,
        ShareExits(
            onPlans = { navigator.present(Sheet.Membership(AppLink.Plan.Plus, MembershipTopic.Profile)) },
            onSettings = {
                navigator.dismiss()
                navigator.open(Route.Settings(it))
            },
        ),
    )
}

/** Says how sharing went. [denied] is the sentence for a missing permission to save pictures. */
internal fun ToastCenter.show(
    how: ShareEffect,
    haptics: Haptics,
    denied: String = "media.photosDenied",
) = when (how) {
    is ShareEffect.OpenPage -> Unit
    ShareEffect.NothingOpened -> error(Strings.text("invite.linkFailed"))
    is ShareEffect.NotInstalled -> error(Strings.text("share.notInstalled", "app" to how.app))
    ShareEffect.Saved -> {
        haptics.success()
        success(Strings.text("share.savedImage"))
    }
    ShareEffect.SaveDenied -> error(Strings.text(denied))
    ShareEffect.SaveFailed -> error(Strings.text("media.saveFailed"))
}

@Composable
internal fun ShareScreen(
    state: ShareState,
    onIntent: (ShareIntent) -> Unit,
    exits: ShareExits = ShareExits(),
    recipients: @Composable (Parcel) -> Unit = { RecipientStrip(it) },
) {
    val title =
        tr(
            when (state.item.kind) {
                ShareItem.Kind.Post -> "share.title"
                ShareItem.Kind.Profile -> "share.profileTitle"
                ShareItem.Kind.MessageLink -> "inbox.link.title"
                ShareItem.Kind.Question -> "inbox.question.shareImage"
                ShareItem.Kind.Story -> "stories.viewer.share"
            },
        )
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SheetHeader(title)
        Column(
            Modifier
                .widthIn(max = OnvoSize.readable)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.xxl),
            Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            if (state.item.url != null && state.item.hasCard) {
                SegmentedPills(
                    state.side,
                    persistentListOf(
                        Choice(ShareState.Side.Link, tr("share.asLink"), OnvoIcon.Link),
                        Choice(ShareState.Side.Card, tr("share.asCard"), OnvoIcon.Sparkles),
                    ),
                    { onIntent(ShareIntent.Show(it)) },
                    Modifier.padding(horizontal = OnvoSpacing.page),
                    fullWidth = true,
                    label = title,
                )
            }
            val motion = OnvoTheme.motion
            AnimatedContent(state.side, transitionSpec = { motion.swap() }) { side ->
                Box(Modifier.fillMaxWidth()) {
                    when (side) {
                        ShareState.Side.Link -> LinkSide(state, onIntent, exits, recipients)
                        ShareState.Side.Card -> CardSide(state, onIntent, exits.onPlans)
                    }
                }
            }
        }
    }
}
