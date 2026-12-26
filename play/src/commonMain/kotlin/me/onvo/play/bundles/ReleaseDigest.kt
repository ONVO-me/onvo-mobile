package me.onvo.play.bundles

/** 64 lowercase hex digits. Digests name files as well, so everything else is refused. */
internal fun isReleaseDigest(text: String): Boolean = text.length == 64 && text.all { it in '0'..'9' || it in 'a'..'f' }
