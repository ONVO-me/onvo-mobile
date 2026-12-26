package me.onvo.platform.push

actual fun createNotificationChannels(): NotificationChannels = object : NotificationChannels {
    override fun all() = emptyList<NotificationChannels.Channel>()

    override fun open(id: String) = false
}
