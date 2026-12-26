package me.onvo.composeApp

import me.onvo.feature.agents.AgentsFeature
import me.onvo.feature.auth.AuthFeature
import me.onvo.feature.chat.ChatFeature
import me.onvo.feature.compose.ComposeFeature
import me.onvo.feature.extras.ExtrasFeature
import me.onvo.feature.games.GamesFeature
import me.onvo.feature.home.HomeFeature
import me.onvo.feature.inbox.InboxFeature
import me.onvo.feature.membership.MembershipFeature
import me.onvo.feature.notifications.NotificationsFeature
import me.onvo.feature.people.PeopleFeature
import me.onvo.feature.player.PlayerFeature
import me.onvo.feature.profile.ProfileFeature
import me.onvo.feature.projects.ProjectsFeature
import me.onvo.feature.questions.QuestionsFeature
import me.onvo.feature.rooms.RoomsFeature
import me.onvo.feature.search.SearchFeature
import me.onvo.feature.settings.SettingsFeature
import me.onvo.feature.share.ShareFeature
import me.onvo.feature.stories.StoriesFeature
import me.onvo.feature.studio.StudioFeature
import me.onvo.feature.thread.ThreadFeature
import me.onvo.navigation.Feature

/** Every part of the app. The shell knows them only through [Feature]. */
val features: List<Feature> =
    listOf(
        AgentsFeature,
        AuthFeature,
        ChatFeature,
        ComposeFeature,
        ExtrasFeature,
        GamesFeature,
        HomeFeature,
        InboxFeature,
        MembershipFeature,
        NotificationsFeature,
        PeopleFeature,
        PlayerFeature,
        ProfileFeature,
        ProjectsFeature,
        QuestionsFeature,
        RoomsFeature,
        SearchFeature,
        SettingsFeature,
        ShareFeature,
        StoriesFeature,
        StudioFeature,
        ThreadFeature,
    )
