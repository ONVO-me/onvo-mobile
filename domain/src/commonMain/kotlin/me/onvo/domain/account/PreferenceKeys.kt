package me.onvo.domain.account

/** One thing in the settings that is saved by itself and can fail by itself. */
sealed interface PreferenceField {
    data object DirectMessages : PreferenceField

    data object PrivateAccount : PreferenceField

    data object Language : PreferenceField

    data object LinkCard : PreferenceField

    data object CreatorBadge : PreferenceField

    data object StoryRing : PreferenceField
}

/** A switch in one section of the preferences. [wire] is its name in the API. */
sealed interface PreferenceKey : PreferenceField {
    val wire: String

    /** What the server assumes for an account that never saved it. */
    val default: Boolean

    /** The switch that decides this one until it is saved for the first time. */
    val follows: PreferenceKey? get() = null
}

enum class SafetyPreference(
    override val wire: String,
    override val default: Boolean = false,
) : PreferenceKey {
    RegisteredOnly("allow_only_registered"),
    VerifiedOnly("allow_only_verified"),
    ProfanityFilter("profanity_filter", true),
    HideStoryViews("hide_stories_view"),
    HideLikes("hide_likes"),
    StoriesForGuests("allow_anon_stories", true),
}

enum class DirectAudience(
    val wire: String,
) {
    Everyone("everyone"),
    Followers("followers"),
    Following("following"),
    Plus("plus"),
    Nobody("nobody"),
    ;

    val titleKey get() = "settings.inbox.dm.$wire"
}

enum class InboxPreference(
    override val wire: String,
) : PreferenceKey {
    FollowingOnly("allow_only_following"),
    StopAnonymous("stop_anonymous"),
    PlusOnly("allow_only_plus"),
    Paused("stop_all"),
    NoImages("stop_images"),
    NoMusic("stop_music"),
    NoMovies("stop_movie"),
    FilterRequests("filter_requests"),
    ;

    override val default: Boolean get() = false
}

enum class NotificationPreference(
    override val wire: String,
) : PreferenceKey {
    Messages("notify_new_question"),
    Replies("notify_new_reply"),
    Likes("notify_new_like"),
    Followers("notify_new_follower"),
    Recommendations("notify_recommendation"),
    GameComments("notify_game_comment"),
    RoomReady("notify_room_ready"),
    StoryLikes("notify_story_like"),
    StoryViews("notify_story_views"),
    StoryComments("notify_story_comment"),
    ;

    override val default: Boolean get() = true

    /** Accounts from before games used the reply switch for these two. */
    override val follows: PreferenceKey? get() = if (this == GameComments || this == RoomReady) Replies else null
}
