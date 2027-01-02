package me.onvo.feature.games.store

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.OnvoPage
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.LocalHaptics
import me.onvo.domain.build.ProjectsRepository
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.LocalRoomsSearch
import me.onvo.navigation.RoomsSearchState
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent
import org.koin.compose.koinInject

internal enum class GamesPart { Games, Create, Rooms }

/** The Games tab: Games, Build, and Rooms side by side in the bar, matching `GamesView.swift`. */
@Composable
fun GamesRoot(
    projects: ProjectsRepository = koinInject(),
) {
    val navigator = LocalNavigator.current
    val haptics = LocalHaptics.current
    val isMember by navigator.isMember.collectAsStateWithLifecycle()
    val projectList by projects.projects.collectAsStateWithLifecycle()
    var part by rememberSaveable { mutableStateOf(GamesPart.Games) }
    var isSearchingRooms by rememberSaveable { mutableStateOf(false) }
    val header = remember { GamesHeaderState() }

    LaunchedEffect(isMember) {
        if (isMember) projects.load()
    }
    LaunchedEffect(part) {
        isSearchingRooms = false
        if (part != GamesPart.Games) {
            header.isOnArt = { false }
            header.isCovering = { false }
            header.below = null
            header.isBelowFloating = false
        }
    }
    LaunchedEffect(navigator) {
        navigator.retaps(AppTab.Games).collect {
            if (part != GamesPart.Games) {
                part = GamesPart.Games
            }
        }
    }

    val hasGames = isMember && projectList.isNotEmpty()
    val roomsSearch =
        remember(isSearchingRooms) {
            RoomsSearchState(
                isEmbedded = true,
                isSearching = isSearchingRooms,
                setSearching = { isSearchingRooms = it },
            )
        }

    OnvoPage(
        topBar = {
            GamesHeader(
                part = part,
                isMember = isMember,
                hasGames = hasGames,
                onSelectPart = { next ->
                    if (next != part) {
                        haptics?.play(Haptic.Select)
                        part = next
                    }
                },
                onSearchGames = { navigator.open(Route.GameSearch()) },
                onAnalytics = { navigator.asMember(SignInReason.Build) { navigator.open(Route.Analytics(null), AppTab.Games) } },
                onToggleRoomsSearch = { isSearchingRooms = !isSearchingRooms },
                onCreateRoom = { navigator.asMember(SignInReason.Host) { navigator.present(Sheet.CreateRoom()) } },
                onLibrary = { navigator.open(AppLink.Library(AppLink.LibraryShelf.Saved)) },
                onProjects = { navigator.open(AppLink.Projects(AppLink.ProjectFilter.All)) },
                onBuildChats = { navigator.open(Route.BuildChats, AppTab.Games) },
                state = header,
            )
        },
    ) { padding ->
        when (part) {
            GamesPart.Games -> StoreRoot(header, padding)
            GamesPart.Create ->
                Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                    SlotContent(Slot.GamesCreate)
                }
            GamesPart.Rooms ->
                CompositionLocalProvider(LocalRoomsSearch provides roomsSearch) {
                    Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                        SlotContent(Slot.GamesRooms)
                    }
                }
        }
    }
}
