package me.onvo.feature.people

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import kotlin.test.Test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.core.text.Strings
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.controls.ToastCenter
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.feature.people.follows.FollowsScreen
import me.onvo.feature.people.follows.FollowsSide
import me.onvo.feature.people.follows.FollowsState
import me.onvo.navigation.LocalNavigator
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.navigation.FakeNavigator
import me.onvo.testkit.people.authors
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Pictures for the eyes. They fail only when something can not be drawn. */
class FollowsShots {
    private fun picture(
        name: String,
        specs: List<ShotSpec> = listOf(ShotSpec()),
        content: @Composable (List<Author>) -> Unit,
    ) = shoot(name, specs, theme = { spec, inner ->
        Strings.setLanguage(spec.language)
        OnvoTheme(spec.isDark, spec.language) {
            CompositionLocalProvider(
                LocalNavigator provides FakeNavigator(),
            ) { OnvoSheetHost(toasts = remember { ToastCenter() }) { inner() } }
        }
    }) { content(Samples.authors(Strings.language.value)) }

    private fun loaded(people: List<Author>) = PagedState(people.toImmutableList(), PagedPhase.Loaded)

    @Test
    fun lists() {
        picture("follows", standardShots + extremeShots) { people ->
            FollowsScreen(FollowsState("kaito", FollowsSide.Followers, true, 48_210, 7, followers = loaded(people))) {}
        }
        picture("follows-own", standardShots) { people ->
            FollowsScreen(FollowsState("nora", FollowsSide.Followers, true, 7, 0, isOwn = true, followers = loaded(people.drop(1)))) {}
        }
    }

    @Test
    fun states() {
        picture("follows-guest") { FollowsScreen(FollowsState("kaito", FollowsSide.Followers, isMember = false)) {} }
        picture("follows-waiting") { FollowsScreen(FollowsState("kaito", FollowsSide.Followers)) {} }
        picture("follows-offline") {
            FollowsScreen(FollowsState("kaito", FollowsSide.Followers, error = AppError.Network.NoConnection())) {}
        }
        picture("follows-missing") {
            FollowsScreen(FollowsState("kaito", FollowsSide.Followers, error = AppError.Network.ClientError(404))) {}
        }
        picture("follows-empty") {
            FollowsScreen(
                FollowsState(
                    "nora",
                    FollowsSide.Followers,
                    true,
                    0,
                    0,
                    isOwn = true,
                    followers = PagedState(persistentListOf(), PagedPhase.Loaded),
                ),
            ) {}
        }
    }
}
