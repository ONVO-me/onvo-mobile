package me.onvo.feature.profile.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.AppError
import me.onvo.core.text.Strings
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountLink
import me.onvo.domain.people.ProfileSkin
import me.onvo.feature.profile.edit.EditProfileContract.Games
import me.onvo.feature.profile.edit.EditProfileContract.Picture
import me.onvo.feature.profile.edit.EditProfileContract.State
import me.onvo.feature.profile.edit.EditProfileContract.UsernameCheck
import me.onvo.feature.profile.support.inApp
import me.onvo.feature.profile.support.sampleGames
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

class EditPictures {
    private val tall =
        listOf(
            ShotSpec(height = 1_000),
            ShotSpec(height = 1_000, isDark = false),
            ShotSpec(height = 1_000, language = "ar"),
            ShotSpec(width = 320, height = 1_000, fontScale = 2f),
        )

    private fun state(language: String): State {
        val account =
            AccountDetails(
                id = Samples.me.id,
                username = Samples.me.username,
                displayName = Samples.me.name(language),
                givenName = Samples.me.name(language).substringBefore(' '),
                avatarUrl = Samples.me.avatarUrl,
                bio = Samples.me.bio(language),
                country = "JO",
                showCountry = true,
                showRoom = true,
                interests = persistentListOf("gaming", "music", "art"),
                links =
                    persistentListOf(
                        AccountLink("ig", "https://instagram.com/nora"),
                        AccountLink("gh", "github"),
                    ),
            )
        val draft = ProfileDraft.of(account)
        return State(account, draft, draft.copy(isPrivate = false), games = Games.Loaded(sampleGames(language)), isCreator = true)
    }

    @Composable
    private fun Editor(state: State) = Box(Modifier.fillMaxSize().background(OnvoTheme.colors.sheet)) {
        EditProfileScreen(state, {}, EditDoors(onTakePhoto = {}))
    }

    @Test
    fun theTop() {
        shoot("edit-top", standardShots + extremeShots, theme = inApp) { Editor(state(Strings.language.value)) }
    }

    @Test
    fun whileThingsHappen() {
        shoot("edit-busy", theme = inApp) {
            val state = state(Strings.language.value)
            Editor(
                state.copy(
                    draft = state.draft?.withUsername("nora.plays"),
                    username = UsernameCheck.Free,
                    photo = Picture(progress = 0.6f),
                    cover = Picture(failed = true),
                    saveFailed = true,
                ),
            )
        }
        shoot("edit-loading", theme = inApp) { Editor(State()) }
        shoot("edit-offline", theme = inApp) { Editor(State(loadError = AppError.Network.NoConnection())) }
    }

    @Test
    fun theLowerSections() {
        shoot("edit-sections", tall, theme = inApp) {
            val state = state(Strings.language.value)
            val draft = state.draft ?: return@shoot
            Column(
                Modifier.fillMaxSize().background(OnvoTheme.colors.sheet).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                EditorLinks(draft) {}
                EditorDisplay(draft, {}) {}
            }
        }
        shoot("edit-taste", tall, theme = inApp) {
            val state = state(Strings.language.value)
            val draft = state.draft ?: return@shoot
            Column(
                Modifier.fillMaxSize().background(OnvoTheme.colors.sheet).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                EditorBadge(draft, state.account?.avatarUrl) {}
                EditorSkins(ProfileSkin.Gamer, canPreview = true, {}) {}
                EditorInterests(draft) {}
            }
        }
    }
}
