package me.onvo.composeApp.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import kotlin.test.Test
import kotlin.test.assertTrue
import me.onvo.core.text.Strings
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.controls.ToastCenter
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.play.PlayStage
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.LocalSlots
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** The frame of the app as pictures in build/shots. */
class ShellPicturesTest {
    private val busy = ShellStatus(mia.author, AccountCounts(unreadMessages = 12, unreadNotifications = 3), stage = PlayStage.Minimized)
    private val tablet = listOf(ShotSpec(1180, 820), ShotSpec(1180, 820, isDark = false, language = "ar"))

    private fun shootShell(
        name: String,
        specs: List<ShotSpec> = standardShots,
        status: ShellStatus = ShellStatus(mia.author),
        account: String? = "1",
        start: OnvoRouter.() -> Unit = {},
    ) = check(
        name,
        specs,
    ) {
        val router = remember { OnvoRouter().apply { setAccount(account) }.apply(start) }
        val screens = remember { Screens(listOf(FakeFeature())) }
        CompositionLocalProvider(LocalNavigator provides router, LocalSlots provides screens.slots) {
            OnvoSheetHost(toasts = remember { ToastCenter() }) { AppShell(router, screens, status) }
        }
    }

    private fun check(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable () -> Unit,
    ) {
        val files =
            specs.flatMap { spec ->
                Strings.setLanguage(spec.language)
                shoot(name, listOf(spec), theme = {
                    shot,
                    page,
                    ->
                    OnvoTheme(isDark = shot.isDark, language = shot.language) { page() }
                }) { content() }
            }
        assertTrue(files.all { it.length() > 5_000 })
    }

    @Test
    fun aTab() = shootShell("shell-home")

    @Test
    fun badgesAndAPausedGame() = shootShell("shell-busy", status = busy.copy(isOnline = false)) { select(AppTab.Inbox) }

    @Test
    fun aPageAndASheet() {
        shootShell("shell-page", listOf(ShotSpec())) { open(Route.Game("game-2")) }
        shootShell("shell-sheet", listOf(ShotSpec(), ShotSpec(isDark = false))) { present(Sheet.CreateRoom()) }
    }

    @Test
    fun placeholders() {
        shootShell("shell-guest", account = null) { select(AppTab.You) }
        shootShell("shell-missing", listOf(ShotSpec())) { select(AppTab.Link) }
        check("shell-launch") { LaunchScreen() }
        check("shell-region") { RegionScreen({}, {}) }
    }

    @Test
    fun aTablet() = shootShell("shell-tablet", tablet, busy)

    @Test
    fun aListAndItsPage() = shootShell("shell-split", tablet, busy) {
        setWide(true)
        select(AppTab.Inbox)
        choose(Route.Direct("sam"))
    }

    @Test
    fun aPhoneOnItsSide() = shootShell("shell-landscape", listOf(ShotSpec(915, 412)), busy)

    @Test
    fun largeText() = shootShell("shell-large", listOf(ShotSpec(width = 360, height = 740, fontScale = 2f)), busy)
}
