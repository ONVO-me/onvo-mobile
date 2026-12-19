package me.onvo.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import me.onvo.domain.repository.ReportTarget

class OnvoRouteSerializationTest {
    @Test
    fun canonical_ios_routes_round_trip_through_json() {
        val routes: List<OnvoRoute> =
            listOf(
                Auth,
                ForgotPassword,
                Timeline,
                Discover,
                Inbox,
                Notifications,
                ProfileTab,
                Thread(postId = "post-1", messageId = "msg-2"),
                Thread(postId = "post-3"),
                Profile(userId = "42", username = "maya"),
                Profile(username = "noah"),
                Category(slug = "movies"),
                Question(messageId = "q-99"),
                DirectMessages,
                DirectThread(userId = "7", username = "alex"),
                DirectThread(userId = "8"),
                Bookmarks,
                MyComments,
                Settings,
                SettingsEditProfile,
                SettingsAccount,
                SettingsAppearance,
                SettingsUsername(initial = "maya"),
                SettingsEmail(initial = "maya@onvo.me"),
                SettingsPhone(initial = "+15551234"),
                SettingsSafety,
                SettingsBlockedWords,
                SettingsBlockedAccounts,
                SettingsInbox,
                SettingsNotifications,
                SettingsQuietHours,
                SettingsAutoArchive,
                SettingsSessions,
                SettingsOgLinkCard,
                ProfileTheme,
                ProfileCharm,
                Subscription,
                SettingsChangePassword,
                SettingsDeleteAccount,
                OnvoLink,
                Premium,
                Followers(userId = "12", showFollowing = true),
                Compose,
                AnswerQuestion(messageId = "q-10"),
                QuotePost(postId = "p-20"),
                AskQuestion(recipientId = "u-1", recipientName = "Maya"),
                StoryViewer(authorId = "u-2", startIndex = 3),
                StoryDeepLink(storyId = "s-44"),
                AddStory,
                Browser(url = "https://onvo.me/terms"),
            ) +
                ReportTarget.entries.map { target ->
                    Report(targetId = "t-${target.wire}", targetType = target)
                }

        for (route in routes) {
            val encoded = OnvoRouteJson.encodeToString(OnvoRoute.serializer(), route)
            val decoded = OnvoRouteJson.decodeFromString(OnvoRoute.serializer(), encoded)
            assertEquals(route, decoded, "Round-trip failed for $route ($encoded)")
        }
    }

    @Test
    fun back_stack_json_round_trip_preserves_multi_tab_history_and_active_tab() {
        val stack = TopLevelBackStack<OnvoRoute>(Timeline)
        stack.add(Thread(postId = "10", messageId = "11"))
        stack.switchTopLevel(Inbox)
        stack.add(DirectMessages)
        stack.add(DirectThread(userId = "2", username = "noah"))
        stack.switchTopLevel(Discover)
        stack.add(Category(slug = "music"))
        stack.switchTopLevel(Timeline)

        val encoded = stack.encodeToJson()
        val restored = decodeTopLevelBackStack(encoded, fallbackStart = Timeline)

        assertEquals(stack.topLevelKey, restored.topLevelKey)
        assertEquals(stack.activeStackDepth, restored.activeStackDepth)
        assertEquals(stack.backStack.toList(), restored.backStack.toList())
        assertEquals(stack.snapshot(), restored.snapshot())
    }

    @Test
    fun corrupt_or_unknown_back_stack_json_falls_back_cleanly() {
        val corrupt = decodeTopLevelBackStack("{not-json", fallbackStart = Timeline)
        assertEquals(listOf<OnvoRoute>(Timeline), corrupt.backStack.toList())
        assertEquals(Timeline, corrupt.topLevelKey)

        val unknownType = decodeTopLevelBackStack("""[[{"t":"deleted_route_v0"}]]""", fallbackStart = Timeline)
        assertEquals(listOf<OnvoRoute>(Timeline), unknownType.backStack.toList())
        assertEquals(Timeline, unknownType.topLevelKey)

        val empty = decodeTopLevelBackStack("[]", fallbackStart = Timeline)
        assertEquals(listOf<OnvoRoute>(Timeline), empty.backStack.toList())
    }
}
