package me.onvo.feature.profile.looks

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import me.onvo.core.error.status
import me.onvo.core.error.text
import me.onvo.core.format.OnvoFormat
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.core.text.Strings
import me.onvo.design.badges.LockMark
import me.onvo.design.components.CardPages
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.PillsSize
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.isLargeText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.LocalHaptics
import me.onvo.navigation.SharePerson
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.LookLight
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalBottomInset
import me.onvo.design.theme.LocalIsOnGlow
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.InboxPreference
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.games.GameLinksStore
import me.onvo.domain.people.ProfileLook
import me.onvo.domain.people.ProfileSkin
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.profile.page.PublicLinkPill
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.Route
import me.onvo.navigation.ShareItem
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import org.koin.compose.koinInject

/**
 * Dedicated ONVO 4.0.1 **Link** tab (`LinkView.swift`):
 * Swipe through server-rendered looks of your own public page with adaptive full-bleed glow,
 * apply looks in one tap, preview locked Plus looks, pause/resume your link, or share it.
 */
@Composable
internal fun LinkRoot(
    session: SessionStore = koinInject(),
    accounts: AccountRepository = koinInject(),
    preferences: PreferencesRepository = koinInject(),
    gameLinks: GameLinksStore = koinInject(),
    address: PublicAddress = koinInject(),
) {
    val sessionState by session.state.collectAsStateWithLifecycle()
    val member = sessionState.member
    val navigator = LocalNavigator.current

    if (member == null) {
        Box(Modifier.fillMaxSize().padding(bottom = LocalBottomInset.current), Alignment.Center) {
            EmptyState(
                title = tr("inbox.start.title"),
                message = tr("inbox.start.text"),
                art = EmptyArt.Profile,
            ) {
                OnvoButton(
                    title = tr("auth.login.submit"),
                    onClick = { navigator.present(Sheet.SignIn(SignInReason.Profile)) },
                    size = ButtonSize.Large,
                )
            }
        }
        return
    }

    val accountState by accounts.account.collectAsStateWithLifecycle()
    val prefState by preferences.preferences.collectAsStateWithLifecycle()
    val account = accountState.value
    val isPaused = prefState.shown?.inbox?.get(InboxPreference.Paused) == true

    LaunchedEffect(member.id) {
        accounts.load()
        preferences.loadPreferences()
        if (gameLinks.state.value.links.value == null) {
            gameLinks.load()
        } else {
            gameLinks.refreshQuietly()
        }
    }

    LinkScreen(
        account = account,
        loadState = accountState,
        isPaused = isPaused,
        hasPlus = member.permissions.isPlus || account?.plusActive == true,
        gameLinks = gameLinks,
        address = address,
        onRetry = { accounts.load(force = true) },
        onSetSkin = { skin -> accounts.setSkin(skin.wire) },
        onTogglePause = { paused -> preferences.set(InboxPreference.Paused, paused) },
    )
}

private enum class LinkPart { Profile, Games }

@Composable
private fun LinkScreen(
    account: AccountDetails?,
    loadState: LoadState<AccountDetails>,
    isPaused: Boolean,
    hasPlus: Boolean,
    gameLinks: GameLinksStore,
    address: PublicAddress,
    onRetry: suspend () -> Unit,
    onSetSkin: suspend (ProfileSkin) -> AppResult<Unit, me.onvo.core.error.AppError>,
    onTogglePause: suspend (Boolean) -> AppResult<Unit, me.onvo.core.error.AppError>,
) {
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = LocalHaptics.current
    val clipboard = LocalClipboardManager.current
    val language = LocalLanguage.current
    val scope = rememberCoroutineScope()
    val colors = OnvoTheme.colors
    val bottomInset = LocalBottomInset.current
    val isLarge = isLargeText()

    val linksState by gameLinks.state.collectAsStateWithLifecycle()
    val freshLinks = linksState.totalNew

    val looks = account?.looks.orEmpty()
    val savedSkin = account?.profileSkin ?: ProfileSkin.Classic
    var front by remember(account?.id) { mutableStateOf<ProfileSkin?>(null) }
    var place by remember { mutableStateOf(ProfileLook.Place.Page) }
    var part by remember(account?.id) { mutableStateOf(LinkPart.Profile) }
    var hasChosen by remember(account?.id) { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var showAllLooks by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    // Open on Game links automatically when unseen responses arrive, unless the user already chose a side.
    LaunchedEffect(freshLinks, hasChosen) {
        if (freshLinks > 0 && !hasChosen) {
            part = LinkPart.Games
        }
    }

    // Track "New" category skins from server `look_categories`.
    val newSkins =
        remember(account?.lookCategories) {
            account?.lookCategories
                ?.firstOrNull { it.id.equals("new", ignoreCase = true) }
                ?.looks
                ?.toSet()
                .orEmpty()
        }

    // Initialize front card to saved skin once looks load.
    LaunchedEffect(looks, savedSkin) {
        if (front == null && looks.isNotEmpty()) {
            front = looks.firstOrNull { it.skin == savedSkin }?.skin ?: looks.first().skin
        }
    }

    // Retap on Link tab resets to the currently saved look on Page view.
    LaunchedEffect(navigator, savedSkin) {
        navigator.retaps(AppTab.Link).collect {
            front = savedSkin
            place = ProfileLook.Place.Page
        }
    }

    val activeLook = looks.firstOrNull { it.skin == front } ?: looks.firstOrNull()
    val activePlace = if (activeLook?.picture(place) != null) place else ProfileLook.Place.Page
    val activePicture = activeLook?.picture(activePlace) ?: activeLook?.image

    // If swiped to a look without the active place (e.g. no Story image), reset to Page.
    LaunchedEffect(activeLook?.skin) {
        if (activeLook != null && activeLook.picture(place) == null) {
            place = ProfileLook.Place.Page
        }
    }

    val username = account?.username?.takeIf { it.isNotBlank() }
    val profileUrl = username?.let(address::profile)
    val shortUrl = profileUrl?.removePrefix("https://")?.removePrefix("http://").orEmpty()
    val shareMessageLink =
        username?.let { u ->
            ShareItem(
                kind = ShareItem.Kind.MessageLink,
                author =
                    SharePerson(
                        username = u,
                        name = account.displayName?.takeIf { it.isNotBlank() } ?: u,
                        avatarUrl = account.avatarUrl,
                    ),
                url = address.profile(u),
            )
        }
    val copiedMsg = tr("mylink.copied")
    val savedLookMsg = tr("looks.saved")
    val profileTabLabel = tr("player.entry.myProfile")
    val gamesTabLabel =
        tr("links.tab.games") + if (freshLinks > 0) "  ${OnvoFormat.compact(freshLinks)}" else ""

    CompositionLocalProvider(LocalIsOnGlow provides (part == LinkPart.Profile && activePicture != null)) {
        Box(Modifier.fillMaxSize()) {
            if (part == LinkPart.Games) {
                Box(Modifier.fillMaxSize().background(colors.canvas))
            } else {
                LookLight(url = activePicture?.url)
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(bottom = bottomInset),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Top bar: QR leading, Profile / Game links segmented switch center, overflow menu trailing.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        icon = OnvoIcon.QrCode,
                        label = tr("mylink.qr"),
                        onClick = { navigator.present(Sheet.MyLink) },
                    )

                    val partChoices =
                        remember(profileTabLabel, gamesTabLabel) {
                            persistentListOf(
                                Choice(LinkPart.Profile, profileTabLabel),
                                Choice(LinkPart.Games, gamesTabLabel),
                            )
                        }
                    SegmentedPills(
                        selection = part,
                        choices = partChoices,
                        onSelect = { next ->
                            part = next
                            hasChosen = true
                        },
                        size = PillsSize.Compact,
                        label = tr("shell.tab.link"),
                        modifier = Modifier.weight(1f, fill = false).widthIn(min = 190.dp, max = 320.dp),
                    )

                    Box {
                        IconButton(
                            icon = OnvoIcon.More,
                            label = tr("inbox.more"),
                            onClick = { showMenu = true },
                        )
                        OnvoMenu(
                            isOpen = showMenu,
                            onDismiss = { showMenu = false },
                            items =
                                listOfNotNull(
                                    MenuEntry(tr("profile.editShort"), OnvoIcon.Pencil) { navigator.present(Sheet.EditProfile) },
                                    shareMessageLink?.let { link ->
                                        MenuEntry(tr("share.tryCardTitle"), OnvoIcon.Sparkles) {
                                            navigator.present(Sheet.Share(link, showsCard = true))
                                        }
                                    },
                                    MenuEntry(
                                        title = tr(if (isPaused) "link.resume" else "link.pause"),
                                        icon = if (isPaused) OnvoIcon.Play else OnvoIcon.Pause,
                                        startsSection = true,
                                    ) {
                                        scope.launch {
                                            val res = onTogglePause(!isPaused)
                                            if (res is AppResult.Failure) toasts.error(res.error.text())
                                        }
                                    },
                                    MenuEntry(tr("settings.inboxPrefs.title"), OnvoIcon.Sliders) {
                                        navigator.open(Route.Settings(AppLink.SettingsSection.Inbox))
                                    },
                                ),
                        )
                    }
                }

                // Body
                if (part == LinkPart.Games) {
                    GameLinksView(
                        store = gameLinks,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                } else {
                when {
                    account == null && loadState.error == null -> LinkSkeleton(Modifier.weight(1f))
                    username == null ->
                        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                            EmptyState(title = tr("mylink.noUsername"), icon = OnvoIcon.Link) {
                                OnvoButton(
                                    title = tr("mylink.chooseUsername"),
                                    onClick = { navigator.open(Route.Settings(AppLink.SettingsSection.Account)) },
                                )
                            }
                        }
                    looks.isEmpty() ->
                        LinkFallback(
                            account = account,
                            username = username,
                            url = profileUrl.orEmpty(),
                            hasError = loadState.error != null,
                            onShare = { shareMessageLink?.let { navigator.present(Sheet.Share(it)) } },
                            onRetry = { scope.launch { onRetry() } },
                            modifier = Modifier.weight(1f),
                        )
                    else -> {
                        val contentMod =
                            if (isLarge) {
                                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                            } else {
                                Modifier.weight(1f).fillMaxWidth()
                            }
                        BoxWithConstraints(contentMod) {
                            val containerWidth = maxWidth
                            val isWide = containerWidth >= 600.dp
                            val galleryMaxH = if (isWide) 900.dp else 560.dp
                            Column(
                                Modifier.fillMaxSize().padding(bottom = OnvoSpacing.md),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                // 1. Peeking Carousel
                                val pagerModifier =
                                    if (isLarge) {
                                        Modifier.fillMaxWidth().height(380.dp)
                                    } else {
                                        Modifier.fillMaxWidth().weight(1f)
                                    }
                                key(activePlace) {
                                    CardPages(
                                        items = looks,
                                        idOf = { it.skin },
                                        front = activeLook?.skin,
                                        onFrontChange = { next ->
                                            haptics?.play(Haptic.Select)
                                            front = next
                                        },
                                        ratio = activePicture?.ratio ?: 0.8f,
                                        share = 0.84f,
                                        maxHeight = galleryMaxH,
                                        modifier = pagerModifier,
                                        onTapFront = { tapped ->
                                            val isCurrent = tapped.skin == savedSkin
                                            val target = if (isCurrent) profileUrl else tapped.previewUrl
                                            if (target != null) navigator.present(Sheet.Page(target))
                                        },
                                    ) { look ->
                                        val pic = look.picture(activePlace) ?: look.image
                                        val shape = RoundedCornerShape(if (activePlace == ProfileLook.Place.Link) 20.dp else 30.dp)
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .shadow(
                                                    elevation = 16.dp,
                                                    shape = shape,
                                                    ambientColor = Color.Black.copy(alpha = 0.16f),
                                                    spotColor = Color.Black.copy(alpha = 0.16f),
                                                ),
                                        ) {
                                            LookPicture(
                                                picture = pic,
                                                radius = if (activePlace == ProfileLook.Place.Link) 20.dp else 30.dp,
                                                isLocked = look.isLocked(hasPlus, savedSkin),
                                                motionUrl =
                                                    look.motion?.url?.takeIf {
                                                        look.skin == activeLook?.skin && activePlace == ProfileLook.Place.Page
                                                    },
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                }

                                // 1b. Place capsule pills (Page / Link / Story) below the look card
                                val places = activeLook?.places.orEmpty()
                                if (places.size > 1) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        places.forEach { kind ->
                                            val isOn = kind == activePlace
                                            Box(
                                                Modifier
                                                    .pressable(
                                                        onClick = {
                                                            haptics?.play(Haptic.Select)
                                                            place = kind
                                                        },
                                                        shape = OnvoShape.pill,
                                                    ).background(if (isOn) colors.text else colors.plainFill, OnvoShape.pill)
                                                    .heightIn(min = 36.dp)
                                                    .padding(horizontal = 18.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = Strings.text("looks.kind.${kind.wire}", language),
                                                    style = OnvoTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
                                                    color = if (isOn) colors.canvas else colors.text,
                                                )
                                            }
                                        }
                                    }
                                }

                                // 2. Look Title & Optional Link Preview Note
                                activeLook?.let { look ->
                                    val isCurrent = look.skin == savedSkin
                                    val isLocked = look.isLocked(hasPlus, savedSkin)
                                    Crossfade(look.skin, animationSpec = OnvoMotion.fade()) { _ ->
                                        Column(
                                            Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = look.name(language),
                                                    style = OnvoTheme.type.title2,
                                                    color = colors.text,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                when {
                                                    isCurrent && isPaused ->
                                                        Icon(OnvoIcon.Pause, tr("link.paused"), isSolid = true, size = 18.dp, tint = colors.glowText)
                                                    isCurrent -> Icon(OnvoIcon.CheckCircle, null, isSolid = true, size = 20.dp, tint = colors.ring)
                                                    isLocked -> LockMark(size = 20.dp)
                                                }
                                            }
                                            // Only shown under the short Link preview card so tall Story cards keep breathing room.
                                            if (activePlace == ProfileLook.Place.Link) {
                                                Text(
                                                    tr("looks.kind.linkNote"),
                                                    style = OnvoTheme.type.meta,
                                                    color = colors.glowText,
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }

                                // 3. Thumbnail Strip + All Looks Grid Button
                                if (!isLarge) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(end = OnvoSpacing.page),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        LookStrip(
                                            looks = looks,
                                            front = activeLook?.skin,
                                            newSkins = newSkins,
                                            onSelect = { skin ->
                                                haptics?.play(Haptic.Select)
                                                front = skin
                                            },
                                            modifier =
                                                Modifier
                                                    .weight(1f)
                                                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                                    .drawWithContent {
                                                        drawContent()
                                                        drawRect(
                                                            brush =
                                                                Brush.horizontalGradient(
                                                                    0.88f to Color.Black,
                                                                    1f to Color.Transparent,
                                                                ),
                                                            blendMode = BlendMode.DstIn,
                                                        )
                                                    },
                                        )
                                        val gridShape = RoundedCornerShape(12.dp)
                                        Box(
                                            Modifier
                                                .size(width = 46.dp, height = 57.5.dp)
                                                .pressable({ showAllLooks = true }, shape = gridShape, label = tr("looks.all"))
                                                .background(colors.plainFill, gridShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(OnvoIcon.Grid, null, size = 22.dp, tint = colors.text)
                                        }
                                    }
                                }

                                // 4. Bottom Adaptive Lemon CTA Row
                                activeLook?.let { look ->
                                    val isCurrent = look.skin == savedSkin
                                    val isLocked = look.isLocked(hasPlus, savedSkin)
                                    val fill = if (LocalIsOnGlow.current) colors.glowFill else colors.plainFill
                                    Row(
                                        Modifier
                                            .widthIn(max = 480.dp)
                                            .fillMaxWidth()
                                            .padding(horizontal = OnvoSpacing.page),
                                        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (isCurrent) {
                                            RoundGlowButton(
                                                icon = OnvoIcon.Copy,
                                                label = tr("share.copyLink"),
                                                fill = fill,
                                            ) {
                                                profileUrl?.let { url ->
                                                    clipboard.setText(AnnotatedString(url))
                                                    haptics?.play(Haptic.Success)
                                                    toasts.info(copiedMsg)
                                                }
                                            }
                                            OnvoButton(
                                                title = tr(if (isPaused) "link.resume" else "page.share"),
                                                onClick = {
                                                    if (isPaused) {
                                                        scope.launch {
                                                            val res = onTogglePause(false)
                                                            if (res is AppResult.Failure) toasts.error(res.error.text())
                                                        }
                                                    } else {
                                                        shareMessageLink?.let { navigator.present(Sheet.Share(it)) }
                                                    }
                                                },
                                                icon = if (isPaused) OnvoIcon.Play else OnvoIcon.Share,
                                                kind = ButtonKind.Primary,
                                                size = ButtonSize.Large,
                                                fullWidth = true,
                                                modifier = Modifier.weight(1f),
                                            )
                                            RoundGlowButton(
                                                icon = OnvoIcon.Eye,
                                                label = tr("page.open"),
                                                fill = fill,
                                            ) {
                                                profileUrl?.let { navigator.present(Sheet.Page(it)) }
                                            }
                                        } else {
                                            val preview = look.previewUrl
                                            if (preview != null) {
                                                val compactPreview = isLarge || containerWidth < 380.dp
                                                if (compactPreview) {
                                                    RoundGlowButton(
                                                        icon = OnvoIcon.Eye,
                                                        label = tr("editProfile.skin.preview"),
                                                        fill = fill,
                                                    ) { navigator.present(Sheet.Page(preview)) }
                                                } else {
                                                    OnvoButton(
                                                        title = tr("editProfile.skin.preview"),
                                                        onClick = { navigator.present(Sheet.Page(preview)) },
                                                        icon = OnvoIcon.Eye,
                                                        kind = ButtonKind.OnGlow,
                                                        size = ButtonSize.Large,
                                                    )
                                                }
                                            }
                                            OnvoButton(
                                                title = tr(if (isLocked) "membership.action.explorePlus" else "looks.use"),
                                                onClick = {
                                                    if (isLocked) {
                                                        navigator.present(Sheet.Membership(AppLink.Plan.Plus, MembershipTopic.Profile))
                                                    } else if (!isSaving) {
                                                        scope.launch {
                                                            isSaving = true
                                                            try {
                                                                when (val res = onSetSkin(look.skin)) {
                                                                    is AppResult.Success -> {
                                                                        haptics?.play(Haptic.Success)
                                                                        toasts.info(savedLookMsg)
                                                                    }
                                                                    is AppResult.Failure -> {
                                                                        if (res.error.status == 403) {
                                                                            navigator.present(
                                                                                Sheet.Membership(AppLink.Plan.Plus, MembershipTopic.Profile),
                                                                            )
                                                                        } else {
                                                                            toasts.error(res.error.text())
                                                                        }
                                                                    }
                                                                }
                                                            } finally {
                                                                isSaving = false
                                                            }
                                                        }
                                                    }
                                                },
                                                kind = ButtonKind.Primary,
                                                size = ButtonSize.Large,
                                                fullWidth = true,
                                                isLoading = isSaving,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    if (showAllLooks && account != null) {
        OnvoSheet(onDismiss = { showAllLooks = false }, style = SheetStyle.Tall) {
            AllLooksSheet(
                looks = looks,
                categories = account.lookCategories,
                current = savedSkin,
                selected = activeLook?.skin,
                hasPlus = hasPlus,
                newSkins = newSkins,
                onPick = { skin ->
                    front = skin
                    showAllLooks = false
                },
                onClose = { showAllLooks = false },
            )
        }
    }
}

@Composable
private fun RoundGlowButton(
    icon: OnvoIcon,
    label: String,
    fill: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(52.dp)
            .pressable(onClick, shape = CircleShape, label = label)
            .background(fill, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, size = 21.dp, tint = OnvoTheme.colors.text)
    }
}

@Composable
private fun LinkSkeleton(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 340.dp).fillMaxWidth().padding(horizontal = OnvoSpacing.page).skeleton(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            SkeletonBox(Modifier.fillMaxWidth().height(380.dp), radius = 30.dp)
            SkeletonLine(width = 150.dp, height = 20.dp)
            SkeletonBox(Modifier.fillMaxWidth().height(52.dp), radius = 26.dp)
        }
    }
}

@Composable
private fun LinkFallback(
    account: AccountDetails,
    username: String,
    url: String,
    hasError: Boolean,
    onShare: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = OnvoSpacing.page),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        ) {
            Avatar(
                url = account.avatarUrl,
                name = account.displayName ?: username,
                size = 118.dp,
                isBusiness = account.isBusiness,
            )
            PublicLinkPill(username = username, url = url)
            OnvoButton(
                title = tr("page.share"),
                onClick = onShare,
                icon = OnvoIcon.Share,
                kind = ButtonKind.Primary,
                size = ButtonSize.Large,
                fullWidth = true,
            )
            if (hasError) {
                OnvoButton(
                    title = tr("timeline.retry"),
                    onClick = onRetry,
                    icon = OnvoIcon.Refresh,
                    kind = ButtonKind.Secondary,
                )
            }
        }
    }
}
