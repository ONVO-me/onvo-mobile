package me.onvo.feature.notifications.push

/** The notification list of the system. */
internal interface AlertShade {
    /** Names the kinds of alerts in the settings of the system, in the language of the app. */
    fun prepare()

    suspend fun show(plan: AlertPlan)

    /** Adds the answer that was typed into an alert, or says that it could not be sent. */
    fun answered(
        tag: String,
        text: String?,
        isSent: Boolean,
    )

    /** The tags on display, each with the newest message it shows. */
    fun shown(): Map<String, String?>

    fun cancel(tags: Collection<String>)

    /** Takes everything away that belongs to an account, shortcuts to its chats too. */
    fun clear()
}

/** For systems without one. */
internal object NoAlertShade : AlertShade {
    override fun prepare() = Unit

    override suspend fun show(plan: AlertPlan) = Unit

    override fun answered(
        tag: String,
        text: String?,
        isSent: Boolean,
    ) = Unit

    override fun shown(): Map<String, String?> = emptyMap()

    override fun cancel(tags: Collection<String>) = Unit

    override fun clear() = Unit
}

internal expect fun createAlertShade(): AlertShade

/** False while another app or the lock screen is on display. */
internal expect fun isAppInFront(): Boolean
