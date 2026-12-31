package me.onvo.feature.settings.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.Strings
import me.onvo.design.components.ActionRow
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SearchField
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.membership.Membership
import me.onvo.domain.settings.ThemePreference
import me.onvo.feature.settings.common.AccountExit
import me.onvo.feature.settings.common.AppVersion
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.SettingsSkeleton
import me.onvo.feature.settings.common.SettingsSystem
import me.onvo.feature.settings.common.rememberProductMail
import me.onvo.feature.settings.common.rememberSay
import me.onvo.navigation.AppLink.SettingsSection
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.Route
import me.onvo.navigation.SettingsSubpage
import me.onvo.navigation.Sheet
import me.onvo.platform.system.Clipboard
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Where the rows of the home page lead. */
@Immutable
class SettingsHomeActions(
    val onOpen: (Route) -> Unit = {},
    val onBack: () -> Unit = {},
    val onOpenLink: () -> Unit = {},
    val onOpenLooks: () -> Unit = {},
    val onOpenRing: () -> Unit = {},
    val onCopyLink: () -> Unit = {},
    val onOpenPage: (name: String) -> Unit = {},
    val onAskForData: () -> Unit = {},
    val onCopyVersion: () -> Unit = {},
    val onSignOut: () -> Unit = {},
) {
    val onEditProfile = { open(SettingsSection.Profile) }
    val onChooseUsername = { onOpen(Route.Settings(SettingsSection.Account, "settings.account.username")) }

    fun open(section: SettingsSection) = onOpen(Route.Settings(section))
}

@Composable
fun SettingsHomeRoot(
    model: SettingsHomeViewModel = koinViewModel(),
    exit: AccountExit = koinInject(),
    system: SettingsSystem = koinInject(),
    clipboard: Clipboard = koinInject(),
    public: PublicAddress = koinInject(),
) {
    val state by model.state.collectAsStateWithLifecycle()
    val leaving by exit.running.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val mail = rememberProductMail()
    val say = rememberSay()
    val app = system.app
    val address = public.profile(state.username.orEmpty())
    SettingsEffects(model.effects)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.onIntent(SettingsHomeIntent.Look) }
    SettingsHomeScreen(
        state = state,
        onIntent = model::onIntent,
        address = address,
        app = app,
        actions =
            SettingsHomeActions(
                onOpen = navigator::open,
                onBack = navigator::back,
                onOpenLink = { navigator.present(Sheet.MyLink) },
                onOpenLooks = { navigator.open(null, AppTab.Link) },
                onOpenRing = { navigator.present(Sheet.StoryRing()) },
                onCopyLink = { clipboard.copy(address) },
                onOpenPage = { navigator.present(Sheet.Page(public.page(it))) },
                onAskForData = mail::askForData,
                onCopyVersion = {
                    clipboard.copy("ONVO ${app.name} (${app.build}), ${app.device}")
                    toasts.success(Strings.text("settings.about.versionCopied"))
                },
                onSignOut = { exit.signOut(say = say) },
            ),
        isSigningOut = leaving == AccountExit.Step.SigningOut,
        isInRoom = exit.isInRoom,
    )
}

@Composable
fun SettingsHomeScreen(
    state: SettingsHomeState,
    onIntent: (SettingsHomeIntent) -> Unit,
    address: String,
    app: AppVersion,
    actions: SettingsHomeActions,
    isSigningOut: Boolean = false,
    isInRoom: Boolean = false,
) {
    var asksToLeave by rememberSaveable { mutableStateOf(false) }
    val search = { text: String -> onIntent(SettingsHomeIntent.Search(text)) }
    SettingsPage(
        title = tr("settings.title"),
        onBack = actions.onBack,
        isRefreshing = state.isRefreshing,
        onRefresh = { onIntent(SettingsHomeIntent.Refresh) },
    ) {
        SearchField(state.query, search, tr("settings.search.prompt"), onCancel = { search("") })
        when {
            state.query.isNotBlank() -> Results(state, actions.onOpen)
            state.isWaiting -> SettingsSkeleton(2, 5, 3)
            else -> {
                SettingsHero(state, actions, address)
                Account(state, actions)
                Preferences(state, actions)
                About(app, actions)
                GroupedSection {
                    ActionRow(
                        title = tr("shell.signOut"),
                        onClick = { asksToLeave = true },
                        icon = OnvoIcon.SignOut,
                        isDestructive = true,
                        isLoading = isSigningOut,
                    )
                }
            }
        }
    }
    if (asksToLeave) {
        ConfirmDialog(
            title = tr("settings.signOut.title"),
            message = tr("settings.signOut.text") + if (isInRoom) " " + tr("settings.signOut.roomText") else "",
            confirmTitle = tr("shell.signOut"),
            onConfirm = actions.onSignOut,
            onDismiss = { asksToLeave = false },
            isDestructive = true,
        )
    }
}

@Composable
private fun Results(
    state: SettingsHomeState,
    onOpen: (Route) -> Unit,
) {
    if (state.results.isEmpty()) {
        EmptyState(
            title = tr("settings.search.empty", "query" to state.query.trim()),
            modifier = Modifier.fillMaxWidth(),
            art = EmptyArt.Search,
            message = tr("settings.search.emptyText"),
        ) {
            OnvoButton(
                title = tr("settings.about.help"),
                onClick = { onOpen(Route.SettingsPage(SettingsSubpage.Help)) },
                icon = OnvoIcon.Support,
                kind = ButtonKind.Secondary,
            )
        }
        return
    }
    GroupedSection {
        for (entry in state.results) {
            ActionRow(
                title = tr(entry.title),
                onClick = { onOpen(entry.route) },
                detail = if (entry.place == entry.title) null else tr(entry.place),
                icon = entry.icon,
                accessory = RowAccessory.Chevron,
            )
        }
    }
}

@Composable
private fun SectionRow(
    title: String,
    icon: OnvoIcon,
    onOpen: () -> Unit,
    detail: String? = null,
    value: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) = ActionRow(
    title = tr(title),
    onClick = onOpen,
    detail = detail,
    icon = icon,
    value = value,
    accessory = RowAccessory.Chevron,
    trailing = trailing,
)

@Composable
private fun Account(
    state: SettingsHomeState,
    actions: SettingsHomeActions,
) = GroupedSection(title = tr("settings.account.title")) {
    SectionRow(
        title = "settings.home.signIn",
        icon = OnvoIcon.Key,
        onOpen = { actions.open(SettingsSection.Account) },
        detail = tr("settings.home.signInText"),
        trailing =
            if (state.needsVerification) {
                { UnverifiedDot() }
            } else {
                null
            },
    )
    SectionRow("settings.home.sessions", OnvoIcon.Computer, { actions.open(SettingsSection.Sessions) })
    SectionRow(
        title = "settings.home.safety",
        icon = OnvoIcon.Shield,
        onOpen = { actions.open(SettingsSection.Safety) },
        value = state.preferences?.let { tr(if (it.isPrivate) "settings.value.private" else "settings.value.public") },
    )
    SectionRow(
        title = "settings.home.agents",
        icon = OnvoIcon.Bot,
        onOpen = { actions.open(SettingsSection.Agents) },
        detail =
            when {
                state.connectedAgents > 0 -> trPlural("agents.entry.count", state.connectedAgents)
                state.isAgentWaiting -> tr("agents.entry.waiting")
                else -> tr("settings.home.agentsText")
            },
    )
    SectionRow(
        title = "membership.title",
        icon = OnvoIcon.Crown,
        onOpen = { actions.open(SettingsSection.Membership) },
        detail = tr("settings.home.membershipText"),
        value =
            when {
                !state.isPlanKnown -> null
                state.plan == Membership.Creator -> tr("membership.plan.creator")
                state.plan == Membership.Plus -> tr("membership.plan.plus")
                else -> tr("membership.plan.free")
            },
    )
    SectionRow(
        title = "crew.title",
        icon = OnvoIcon.People,
        onOpen = { actions.open(SettingsSection.Crew) },
        detail = tr("crew.settings"),
    )
}

@Composable
private fun UnverifiedDot() {
    val label = tr("settings.security.notVerified")
    Box(Modifier.size(9.dp).background(OnvoTheme.colors.danger, CircleShape).semantics { contentDescription = label })
}

@Composable
private fun Preferences(
    state: SettingsHomeState,
    actions: SettingsHomeActions,
) = GroupedSection(title = tr("settings.home.preferences")) {
    SectionRow(
        title = "looks.title",
        icon = OnvoIcon.Sparkles,
        onOpen = actions.onOpenLooks,
    )
    SectionRow(
        title = "stories.ring.title",
        icon = OnvoIcon.Circle,
        onOpen = actions.onOpenRing,
    )
    SectionRow(
        title = "settingsNav.inbox",
        icon = OnvoIcon.Mail,
        onOpen = { actions.open(SettingsSection.Inbox) },
        value = if (state.isInboxPaused) tr("settings.value.paused") else null,
    )
    SectionRow(
        title = "settingsNav.notifications",
        icon = if (state.areNotificationsOff) OnvoIcon.BellOff else OnvoIcon.Bell,
        onOpen = { actions.open(SettingsSection.Notifications) },
        value = if (state.areNotificationsOff) tr("settings.value.off") else null,
    )
    SectionRow(
        title = "settings.home.appearance",
        icon = OnvoIcon.Palette,
        onOpen = { actions.open(SettingsSection.Appearance) },
        value =
            when (state.theme) {
                ThemePreference.Light -> tr("appearance.light")
                ThemePreference.Dark -> tr("appearance.dark")
                ThemePreference.System -> null
            },
    )
}

@Composable
private fun About(
    app: AppVersion,
    actions: SettingsHomeActions,
) {
    GroupedSection(title = tr("settings.about.title")) {
        SectionRow("settings.about.help", OnvoIcon.Support, { actions.onOpen(Route.SettingsPage(SettingsSubpage.Help)) })
        SectionRow("settings.about.terms", OnvoIcon.Document, { actions.onOpenPage("terms") })
        SectionRow("settings.about.privacy", OnvoIcon.Lock, { actions.onOpenPage("privacy") })
        ActionRow(
            title = tr("settings.about.data"),
            onClick = actions.onAskForData,
            detail = tr("settings.about.dataText"),
            icon = OnvoIcon.Download,
            accessory = RowAccessory.External,
        )
        SectionRow("settings.about.licenses", OnvoIcon.Code, { actions.onOpen(Route.SettingsPage(SettingsSubpage.Licenses)) })
        Box(
            Modifier.fillMaxWidth().pressable(actions.onCopyVersion).heightIn(min = OnvoSize.touch),
            Alignment.Center,
        ) {
            Text(
                text =
                    tr(
                        "settings.about.version",
                        "version" to OnvoFormat.leftToRight(app.name),
                        "build" to OnvoFormat.leftToRight(app.build),
                    ),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textTertiary,
            )
        }
    }
}
