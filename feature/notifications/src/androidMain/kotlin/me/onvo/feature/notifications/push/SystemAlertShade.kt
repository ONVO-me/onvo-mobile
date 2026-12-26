package me.onvo.feature.notifications.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.MessagingStyle
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.os.bundleOf
import me.onvo.core.text.Strings
import me.onvo.design.theme.OnvoColors
import me.onvo.feature.notifications.R
import me.onvo.platform.AppContextHolder
import me.onvo.platform.system.AndroidActivityHolder

internal actual fun createAlertShade(): AlertShade = AppContextHolder.peek()?.let(::SystemAlertShade) ?: NoAlertShade

internal actual fun isAppInFront(): Boolean = AndroidActivityHolder.current() != null

internal class SystemAlertShade(
    private val context: Context,
) : AlertShade {
    private val manager = NotificationManagerCompat.from(context)
    private val faces = AlertFaces(context)
    private val intents = AlertIntents(context)
    private val shortcuts = ChatShortcuts(context, intents)

    private val mayShow: Boolean
        get() =
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    override fun prepare() {
        if (Build.VERSION.SDK_INT < 26) return
        val system = context.getSystemService(NotificationManager::class.java) ?: return
        val channels =
            AlertChannel.entries.map { kind ->
                NotificationChannel(kind.id, Strings.text(kind.nameKey), kind.weight.importance()).apply {
                    description = Strings.text(kind.textKey)
                    lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
                    setShowBadge(true)
                }
            }
        // Names follow the language. What the person has set stays.
        system.createNotificationChannels(channels)
        AlertChannel.retired.forEach(system::deleteNotificationChannel)
    }

    // Showing

    override suspend fun show(plan: AlertPlan) {
        if (!mayShow) return
        prepare()
        val face = plan.face?.let { faces.load(it) }
        val builder = builder(plan.channel, plan.section, plan.tag, plan.title, plan.text)
        builder
            .setContentIntent(intents.tap(plan))
            .setAutoCancel(true)
            .setCategory(plan.channel.category())
            .setPublicVersion(hidden(plan.channel))
        val talk = plan.talk
        if (talk != null) {
            chat(builder, plan, talk, face)
        } else {
            builder.setLargeIcon(face).setStyle(NotificationCompat.BigTextStyle().bigText(plan.text))
        }
        plan.joinUrl?.let { url ->
            intents.join(plan.tag, url)?.let { builder.addAction(0, Strings.text("rooms.join"), it) }
        }
        // A room does not stay open for long.
        if (plan.channel == AlertChannel.Rooms) builder.setTimeoutAfter(ROOM_LIFE)
        post(plan.tag, builder)
        summarize(plan.section)
    }

    private fun chat(
        builder: NotificationCompat.Builder,
        plan: AlertPlan,
        talk: Talk,
        face: Bitmap?,
    ) {
        val person =
            Person
                .Builder()
                .setKey(talk.personId ?: plan.tag)
                .setName(talk.person.name)
                .setIcon(face?.let(IconCompat::createWithBitmap))
                .build()
        val style = MessagingStyle(me()).setConversationTitle(talk.groupName).setGroupConversation(talk.groupName != null)
        // A push can come twice, and it can come again with the text that was missing.
        lines(plan.tag)
            .filter { talk.messageId == null || it.id != talk.messageId }
            .takeLast(MAX_LINES - 1)
            .forEach { style.addMessage(it) }
        val line = MessagingStyle.Message(plan.text, talk.time, person)
        line.extras.putString(MESSAGE, talk.messageId)
        style.addMessage(line)
        val account = plan.payload["recipient_id"]
        val shortcut = face?.let { shortcuts.remember(plan.tag, plan.title, talk, plan.payload, it) }
        builder
            .setStyle(style)
            .setLargeIcon(face)
            .setShortcutInfo(shortcut)
            .setNumber(talk.unread.coerceAtLeast(1))
            .setWhen(talk.time)
            .addExtras(bundleOf(MESSAGE to talk.messageId))
            .addAction(AlertActions.reply(context, talk.chat, account))
            .addAction(AlertActions.markRead(context, talk.chat, account))
    }

    private val MessagingStyle.Message.id: String? get() = extras.getString(MESSAGE)

    private fun lines(tag: String): List<MessagingStyle.Message> =
        active(tag)?.let { MessagingStyle.extractMessagingStyleFromNotification(it.notification) }?.messages.orEmpty()

    private fun me() = Person
        .Builder()
        .setKey("me")
        .setName(Strings.text("push.chat.you"))
        .build()

    override fun answered(
        tag: String,
        text: String?,
        isSent: Boolean,
    ) {
        if (!mayShow) return
        // The field of the system keeps turning until the alert is posted again.
        val shown = active(tag)?.notification ?: return
        val style = MessagingStyle.extractMessagingStyleFromNotification(shown) ?: return manager.cancel(tag, ID)
        if (text != null) style.addMessage(MessagingStyle.Message(text, System.currentTimeMillis(), null as Person?))
        val builder =
            NotificationCompat
                .Builder(context, shown)
                .setStyle(style)
                .setOnlyAlertOnce(true)
                .setSilent(true)
        if (!isSent) builder.setSubText(Strings.text("push.chat.notSent"))
        post(tag, builder)
    }

    private fun builder(
        channel: AlertChannel,
        section: AlertSection,
        tag: String,
        title: String,
        text: String,
    ) = NotificationCompat
        .Builder(context, channel.id)
        .setSmallIcon(R.drawable.onvo_alert)
        .setColor(OnvoColors.Light.ring.toArgb())
        .setContentTitle(title)
        .setContentText(text)
        .setPriority(channel.weight.priority())
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setGroup(section.id)
        .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
        .setSortKey(tag.takeIf { AlertTags.chat(it) == null })

    /** On a locked screen that hides private things there is no name and no text. */
    private fun hidden(channel: AlertChannel) = NotificationCompat
        .Builder(context, channel.id)
        .setSmallIcon(R.drawable.onvo_alert)
        .setColor(OnvoColors.Light.ring.toArgb())
        .setContentTitle(Strings.text("push.private"))
        .setContentText(Strings.text(channel.nameKey))
        .build()

    // Summaries

    private fun summarize(section: AlertSection) {
        val shown = active().filter { it.notification.group == section.id && it.tag != section.id }
        if (shown.isEmpty()) return manager.cancel(section.id, ID)
        val channel = if (section == AlertSection.Messages) AlertChannel.Messages else AlertChannel.Other
        val words = Strings.plural(if (section == AlertSection.Messages) "push.summary.chats" else "push.summary.activity", shown.size)
        val lines = NotificationCompat.InboxStyle().setSummaryText(words)
        shown.sortedByDescending { it.notification.`when` }.take(MAX_LINES).forEach {
            val extras = it.notification.extras
            lines.addLine(
                "${extras.getCharSequence(
                    NotificationCompat.EXTRA_TITLE,
                ) ?: ""}  ${extras.getCharSequence(NotificationCompat.EXTRA_TEXT) ?: ""}",
            )
        }
        val payload = if (section == AlertSection.Messages) mapOf("type" to "message") else emptyMap()
        post(
            section.id,
            builder(channel, section, section.id, words, "")
                .setStyle(lines)
                .setGroupSummary(true)
                .setSilent(true)
                .setAutoCancel(true)
                .setContentIntent(intents.tap(AlertPlan(section.id, channel, section, words, "", payload)))
                .setPublicVersion(hidden(channel)),
        )
    }

    // What is there

    override fun shown(): Map<String, String?> = active()
        .filter { it.tag != null && AlertSection.entries.none { section -> section.id == it.tag } }
        .associate { it.tag to it.notification.extras.getString(MESSAGE) }

    override fun cancel(tags: Collection<String>) {
        if (tags.isEmpty()) return
        tags.forEach { manager.cancel(it, ID) }
        val left = active().filter { it.tag !in tags }
        for (section in AlertSection.entries) {
            if (left.none { it.notification.group == section.id && it.tag != section.id }) manager.cancel(section.id, ID)
        }
    }

    override fun clear() {
        manager.cancelAll()
        shortcuts.clear()
    }

    private fun active(): List<StatusBarNotification> = manager.activeNotifications

    private fun active(tag: String): StatusBarNotification? = active().firstOrNull { it.tag == tag }

    private fun post(
        tag: String,
        builder: NotificationCompat.Builder,
    ) {
        try {
            manager.notify(tag, ID, builder.build())
        } catch (_: SecurityException) {
            // The permission was taken away in this moment.
        }
    }

    private fun AlertWeight.importance() = when (this) {
        AlertWeight.Heads -> NotificationManagerCompat.IMPORTANCE_HIGH
        AlertWeight.Sound -> NotificationManagerCompat.IMPORTANCE_DEFAULT
        AlertWeight.Quiet -> NotificationManagerCompat.IMPORTANCE_LOW
    }

    /** The same for systems without channels. */
    private fun AlertWeight.priority() = when (this) {
        AlertWeight.Heads -> NotificationCompat.PRIORITY_HIGH
        AlertWeight.Sound -> NotificationCompat.PRIORITY_DEFAULT
        AlertWeight.Quiet -> NotificationCompat.PRIORITY_LOW
    }

    private fun AlertChannel.category() = when (this) {
        AlertChannel.Messages, AlertChannel.Questions -> NotificationCompat.CATEGORY_MESSAGE
        AlertChannel.Rooms -> NotificationCompat.CATEGORY_EVENT
        AlertChannel.Other -> NotificationCompat.CATEGORY_STATUS
        else -> NotificationCompat.CATEGORY_SOCIAL
    }

    private companion object {
        /** The tag tells alerts apart, so one number is enough. */
        const val ID = 1
        const val MAX_LINES = 8
        const val MESSAGE = "onvo.message"
        const val ROOM_LIFE = 3 * 60 * 60 * 1_000L
    }
}
