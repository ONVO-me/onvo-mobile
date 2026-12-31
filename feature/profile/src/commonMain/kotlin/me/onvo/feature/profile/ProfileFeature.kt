package me.onvo.feature.profile

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.feature.profile.edit.EditProfileRoot
import me.onvo.feature.profile.edit.EditProfileViewModel
import me.onvo.feature.profile.looks.LinkRoot
import me.onvo.feature.profile.page.AffiliatesRoot
import me.onvo.feature.profile.page.ProfileRoot
import me.onvo.feature.profile.page.ProfileTab
import me.onvo.feature.profile.page.ProfileTarget
import me.onvo.feature.profile.page.ProfileViewModel
import me.onvo.feature.profile.pins.PinGameSheetRoot
import me.onvo.feature.profile.you.SignOut
import me.onvo.feature.profile.you.YouRoot
import me.onvo.navigation.AppTab
import me.onvo.navigation.Feature
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Profiles, the You tab and editing the own profile. */
object ProfileFeature : Feature {
    override val modules =
        listOf(
            module {
                viewModel { (target: ProfileTarget) ->
                    ProfileViewModel(target, get(), get(), get(), get(), get(), get(), get(), get(), get(), get())
                }
                viewModel { EditProfileViewModel(get(), get(), get(), get(), get(), get(), get()) }
                single { SignOut(get(), get<AppCoroutineScope>().scope) }
            },
        )

    override val tabs =
        mapOf<AppTab, @Composable () -> Unit>(
            AppTab.Link to { LinkRoot() },
            AppTab.You to { YouRoot() },
        )

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Profile> { route ->
            ProfileRoot(ProfileTarget(route.handle, ProfileTab.of(route.section), route.asks, route.story))
        }
        entry<Route.Affiliates> { route ->
            AffiliatesRoot(route.username)
        }
    }

    override fun SheetScope.sheets() {
        sheet<Sheet.EditProfile> {
            val navigator = LocalNavigator.current
            EditProfileRoot(navigator::dismiss)
        }
        sheet<Sheet.PinGame> { sheet ->
            val navigator = LocalNavigator.current
            PinGameSheetRoot(sheet.gameId, navigator::dismiss)
        }
    }
}
