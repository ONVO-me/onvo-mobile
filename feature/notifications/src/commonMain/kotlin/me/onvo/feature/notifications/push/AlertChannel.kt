package me.onvo.feature.notifications.push

/** How much a kind of news may disturb. People change it for each one in the settings of the system. */
internal enum class AlertWeight {
    /** Appears above other apps. */
    Heads,

    /** Makes a sound. */
    Sound,

    /** Only waits in the list. */
    Quiet,
}

/** The kinds in the settings of the system. The [id] stays forever, the names follow the language. */
internal enum class AlertChannel(
    val id: String,
    val weight: AlertWeight,
) {
    Messages("messages", AlertWeight.Heads),
    Questions("questions", AlertWeight.Sound),
    Replies("replies", AlertWeight.Sound),
    Rooms("rooms", AlertWeight.Heads),
    People("people", AlertWeight.Sound),
    Likes("likes", AlertWeight.Quiet),
    Stories("stories", AlertWeight.Quiet),
    Other("other", AlertWeight.Sound),
    ;

    val nameKey get() = "push.channel.$id"
    val textKey get() = "push.channel.$id.text"

    companion object {
        /** Used by versions before this one. The app removes them. */
        val retired = listOf("onvo_activity")
    }
}

/** Alerts of one section are shown together under one summary. */
internal enum class AlertSection(
    val id: String,
) {
    Messages("onvo.messages"),
    Activity("onvo.activity"),
}
