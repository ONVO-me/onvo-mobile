package me.onvo.composeApp.arrivals

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import me.onvo.navigation.AppLink

fun Intent.arrival(
    context: Context,
    read: (String) -> AppLink?,
): Arrival? = arrivalOf(asked(context), read)

private fun Intent.asked(context: Context) = Asked(
    kind =
        when (action) {
            Intent.ACTION_VIEW -> Asked.Kind.View
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> Asked.Kind.Send
            else -> Asked.Kind.Other
        },
    address = data?.takeUnless { it.isOwn(context) }?.toString(),
    type = type,
    text = getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
    subject = getStringExtra(Intent.EXTRA_SUBJECT),
    files = streams().filterNot { it.isOwn(context) }.map(Uri::toString),
)

private fun Intent.streams(): List<Uri> = if (action == Intent.ACTION_SEND_MULTIPLE) {
    IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java).orEmpty().filterNotNull()
} else {
    listOfNotNull(IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java))
}

/** Another app must not make this one publish a file of its own. */
private fun Uri.isOwn(context: Context): Boolean =
    scheme == "content" && authority.orEmpty().substringAfter('@').startsWith(context.packageName)
