package me.onvo.feature.share.link

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.error.text
import me.onvo.core.format.OnvoFormat
import me.onvo.design.badges.MemberName
import me.onvo.design.brand.BrandVectors
import me.onvo.design.components.ActionRow
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.cardSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.share.CollectEffects
import me.onvo.feature.share.item.plainAddress
import me.onvo.feature.share.sheet.CopyLinkButton
import me.onvo.feature.share.sheet.show
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import org.koin.compose.viewmodel.koinViewModel

/** The own address as a code to scan, to copy and to share. */
@Composable
internal fun MyLinkRoot() {
    val model = koinViewModel<MyLinkViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    CollectEffects(model.effects) { effect ->
        when (effect) {
            is MyLinkEffect.Went -> toasts.show(effect.how, haptics, denied = "mylink.photosDenied")
            MyLinkEffect.TestSent -> haptics.success()
            is MyLinkEffect.Failed -> toasts.error(effect.error.text())
        }
    }
    MyLinkScreen(
        state,
        model::onIntent,
        onAccount = {
            navigator.dismiss()
            navigator.open(Route.Settings(AppLink.SettingsSection.Account))
        },
        onOpenPage = { state.url?.let { navigator.present(Sheet.Page(it)) } },
        onChangeLook = {
            navigator.dismiss()
            navigator.open(null, AppTab.Link)
        },
        onCard = { state.profile?.let { navigator.present(Sheet.Share(it, showsCard = true)) } },
        onMessageLink = { state.messageLink?.let { navigator.present(Sheet.Share(it)) } },
    )
}

@Composable
internal fun MyLinkScreen(
    state: MyLinkState,
    onIntent: (MyLinkIntent) -> Unit,
    onAccount: () -> Unit = {},
    onOpenPage: () -> Unit = {},
    onChangeLook: () -> Unit = {},
    onCard: () -> Unit = {},
    onMessageLink: () -> Unit = {},
) {
    BrightScreen(state.isLarge)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SheetHeader(tr("mylink.title"))
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = OnvoSpacing.page, end = OnvoSpacing.page, top = OnvoSpacing.sm, bottom = OnvoSpacing.xxl),
            Arrangement.spacedBy(OnvoSpacing.lg),
        ) {
            when {
                state.person == null ->
                    EmptyState(tr("mylink.error"), art = EmptyArt.Broken) {
                        OnvoButton(
                            tr("timeline.retry"),
                            { onIntent(MyLinkIntent.Refresh) },
                            icon = OnvoIcon.Refresh,
                            kind = ButtonKind.Secondary,
                            isLoading = state.isRefreshing,
                        )
                    }
                !state.hasUsername ->
                    EmptyState(tr("mylink.noUsername"), icon = OnvoIcon.Link) { OnvoButton(tr("mylink.chooseUsername"), onAccount) }
                else -> Content(state, onIntent, onOpenPage, onChangeLook, onCard, onMessageLink)
            }
        }
    }
}

@Composable
private fun Content(
    state: MyLinkState,
    onIntent: (MyLinkIntent) -> Unit,
    onOpenPage: () -> Unit,
    onChangeLook: () -> Unit,
    onCard: () -> Unit,
    onMessageLink: () -> Unit,
) {
    val mark = rememberVectorPainter(BrandVectors.mark)
    LinkCard(state, mark) { onIntent(MyLinkIntent.Enlarge) }
    CopyLinkButton({ onIntent(MyLinkIntent.Copy) }, done = tr("mylink.copied"), size = ButtonSize.Large, fullWidth = true)
    Pair(
        { modifier ->
            OnvoButton(
                tr("id.share"),
                { onIntent(MyLinkIntent.Share) },
                modifier,
                OnvoIcon.ShareExternal,
                ButtonKind.Secondary,
                fullWidth = true,
            )
        },
        { modifier ->
            OnvoButton(
                tr("id.download"),
                { state.code?.let { code -> onIntent(MyLinkIntent.Save { code.picture(mark) }) } },
                modifier,
                OnvoIcon.Download,
                ButtonKind.Secondary,
                fullWidth = true,
            )
        },
    )
    GroupedSection(isRaised = true) {
        ActionRow(tr("page.open"), onOpenPage, icon = OnvoIcon.Globe, accessory = RowAccessory.External)
        ActionRow(tr("looks.change"), onChangeLook, icon = OnvoIcon.Palette, accessory = RowAccessory.Chevron)
    }
    GroupedSection(isRaised = true) {
        ActionRow(
            tr("share.tryCardTitle"),
            onCard,
            detail = tr("share.tryCardSub"),
            icon = OnvoIcon.Sparkles,
            accessory = RowAccessory.Chevron,
        )
        ActionRow(tr("inbox.link.title"), onMessageLink, icon = OnvoIcon.Incognito, accessory = RowAccessory.Chevron)
        val isSent = state.test == MyLinkState.Test.Sent
        val question = tr("mylink.testQuestion")
        ActionRow(
            tr(if (isSent) "id.testSent" else "id.testSend"),
            { onIntent(MyLinkIntent.Test(question)) },
            Modifier.semantics { if (isSent) liveRegion = LiveRegionMode.Polite },
            icon = if (isSent) OnvoIcon.Check else OnvoIcon.Send,
            isLoading = state.test == MyLinkState.Test.Sending,
            enabled = !isSent,
        )
    }
}

/** Two equal buttons beside each other, or below each other when the text is large. */
@Composable
private fun Pair(
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    if (isLargeText()) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            first(Modifier)
            second(Modifier)
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

/** Who it is, the code, and the address in words. A tap makes the code as large as the sheet allows. */
@Composable
private fun LinkCard(
    state: MyLinkState,
    mark: Painter,
    onEnlarge: () -> Unit,
) {
    val person = state.person ?: return
    val code = state.code ?: return
    Column(
        Modifier.fillMaxWidth().cardSurface(isRaised = true).padding(OnvoSpacing.lg),
        Arrangement.spacedBy(OnvoSpacing.lg),
        Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            Avatar(person.avatarUrl, person.name, size = 48.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                MemberName(
                    person.name,
                    isVerified = person.isVerified,
                    membershipBadge = person.membershipBadge,
                    creatorBadge = person.creatorBadge,
                    badges = person.badges,
                )
                Text(
                    OnvoFormat.leftToRight(plainAddress(state.url.orEmpty())),
                    style = OnvoTheme.type.meta,
                    color = OnvoTheme.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val words = tr("mylink.qrLabel", "username" to person.username)
        val width by animateDpAsState(if (state.isLarge) 400.dp else 220.dp, OnvoTheme.motion.layout())
        Box(
            Modifier
                .widthIn(max = width)
                .fillMaxWidth()
                .aspectRatio(1f)
                .pressable(onEnlarge, role = Role.Image, scale = 0.98f)
                .semantics { contentDescription = words }
                .clip(OnvoShape.xl)
                .border(0.5.dp, OnvoTheme.colors.hairline, OnvoShape.xl),
        ) { Canvas(Modifier.fillMaxSize()) { drawCode(code, mark) } }
    }
}
