package me.onvo.feature.notifications

import me.onvo.core.text.Strings
import me.onvo.design.controls.Toast
import me.onvo.design.controls.ToastCenter
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.people.Author

/** What the screens of this feature say after something was done. */
sealed interface AlertMessage {
    data class Approved(
        val person: Author,
    ) : AlertMessage

    data class Declined(
        val person: Author,
    ) : AlertMessage

    data object RequestGone : AlertMessage

    data class Removed(
        val notice: AppNotification,
    ) : AlertMessage

    data object SourceMuted : AlertMessage

    data object KindOff : AlertMessage

    data object TooLate : AlertMessage

    /** The change was taken back. */
    data object Failed : AlertMessage
}

/** [onUndo] runs for the messages that can be taken back. */
internal fun ToastCenter.say(
    message: AlertMessage,
    onUndo: () -> Unit = {},
) {
    val undo = Toast.Action(Strings.text("alerts.undo"), onUndo)
    when (message) {
        is AlertMessage.Approved -> success(Strings.text("alerts.requests.approved", "name" to message.person.name))
        is AlertMessage.Declined -> info(Strings.text("alerts.requests.declined"), undo)
        AlertMessage.RequestGone -> info(Strings.text("alerts.requests.gone"))
        is AlertMessage.Removed -> info(Strings.text("notif.removed"), undo)
        AlertMessage.SourceMuted -> success(Strings.text("notif.mutedSource"))
        AlertMessage.KindOff -> success(Strings.text("notif.turnedOff"))
        AlertMessage.TooLate -> info(Strings.text("alerts.undo.late"))
        AlertMessage.Failed -> error(Strings.text("toast.networkError"))
    }
}
