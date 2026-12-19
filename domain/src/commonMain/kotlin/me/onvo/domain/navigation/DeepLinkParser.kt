package me.onvo.domain.navigation

/**
 * Pure KMP parser for push notification payloads, `onvo://` custom-scheme URLs,
 * and `https://onvo.me/...` web/universal links.
 *
 * Mirrors iOS `PushNotifications.swift` + `AppShell.consumePending()`, including
 * mapping `"bookmark"` push payloads to [DeepLinkTarget.Thread] (iOS bug #19).
 */
object DeepLinkParser {
    private val WEB_HOSTS: Set<String> = setOf("onvo.me", "www.onvo.me")

    private val RESERVED_WEB_SEGMENTS: Set<String> =
        setOf(
            "about",
            "api",
            "ask",
            "authorize",
            "blog",
            "bookmarks",
            "category",
            "discover",
            "dm",
            "features",
            "forgot-password",
            "id",
            "inbox",
            "login",
            "messages",
            "notifications",
            "oauth",
            "p",
            "post",
            "pricing",
            "privacy",
            "profile",
            "question",
            "reset-password",
            "search",
            "settings",
            "signup",
            "stories",
            "story",
            "terms",
            "thread",
            "timeline",
            "verify-code",
            "verify-email",
        )

    /**
     * Parses a flat push notification data map (APNs / FCM `userInfo`) into a
     * [DeepLink]. Returns `null` when `type` is absent/blank or when a message
     * push lacks the identifier required to route.
     */
    fun parsePush(data: Map<String, String?>): DeepLink? {
        val type = data.nonBlank("type")?.lowercase() ?: return null
        val recipientId = data.nonBlank("recipient_id")
        val targetId = data.nonBlank("post_id") ?: data.nonBlank("target_id")
        val messageId = data.nonBlank("message_id")
        val actorId = data.nonBlank("actor_id")
        val kind = data.nonBlank("kind")?.lowercase()
        val actorUsername = data.nonBlank("actor_username")

        val target: DeepLinkTarget =
            when (type) {
                "reply", "like", "repost", "bookmark" -> {
                    if (targetId != null) {
                        DeepLinkTarget.Thread(postId = targetId, messageId = messageId)
                    } else {
                        DeepLinkTarget.Notifications
                    }
                }
                "follow", "follow_request" -> {
                    val who = actorId ?: actorUsername
                    if (who != null) {
                        DeepLinkTarget.Profile(usernameOrId = who)
                    } else {
                        DeepLinkTarget.Notifications
                    }
                }
                "message" -> {
                    if (kind == "dm") {
                        val uid = actorId ?: return null
                        DeepLinkTarget.Dm(userId = uid, username = actorUsername.orEmpty())
                    } else {
                        val questionId = targetId ?: messageId ?: return null
                        DeepLinkTarget.Question(messageId = questionId)
                    }
                }
                "story_like", "story_view", "story_comment" -> {
                    if (targetId != null) {
                        DeepLinkTarget.Story(storyId = targetId)
                    } else {
                        DeepLinkTarget.Notifications
                    }
                }
                else -> DeepLinkTarget.Notifications
            }
        return DeepLink(target = target, recipientId = recipientId)
    }

    /**
     * Parses an `onvo://` custom-scheme URL or an `https://onvo.me/...` web URL
     * into a [DeepLink], or returns `null` for unsupported, OAuth, or unrecognized URLs.
     */
    fun parseUrl(url: String): DeepLink? {
        val parsed = ParsedUrl.parse(url) ?: return null
        val target =
            when (parsed.scheme) {
                "onvo" -> parseCustomScheme(parsed)
                "https", "http" -> {
                    if (parsed.host !in WEB_HOSTS) return null
                    parseWebPath(parsed.segments, parsed.query)
                }
                else -> null
            } ?: return null
        return DeepLink(target = target, recipientId = null)
    }

    /**
     * Returns `true` when [link] should be delivered to [currentUserId].
     *
     * Links without a [DeepLink.recipientId] always deliver. Recipient-scoped
     * links drop when [currentUserId] is null (signed out) or does not match.
     */
    fun shouldDeliver(
        link: DeepLink,
        currentUserId: String?,
    ): Boolean {
        val recipient = link.recipientId ?: return true
        return currentUserId != null && recipient == currentUserId
    }

    /**
     * Convenience helper that parses a push payload and filters by [currentUserId].
     */
    fun routeFor(
        data: Map<String, String?>,
        currentUserId: String?,
    ): DeepLinkTarget? {
        val link = parsePush(data) ?: return null
        return link.target.takeIf { shouldDeliver(link, currentUserId) }
    }

    private fun parseCustomScheme(parsed: ParsedUrl): DeepLinkTarget? {
        // Combine host + path segments because `onvo://thread/42` puts "thread" in host.
        val allSegments =
            buildList {
                if (parsed.host.isNotEmpty()) add(parsed.host)
                addAll(parsed.segments)
            }
        if (allSegments.isEmpty()) return null
        val head = allSegments[0].lowercase()
        val second = allSegments.getOrNull(1)
        val third = allSegments.getOrNull(2)

        return when (head) {
            // OAuth callbacks belong to the OAuth session handler, not app navigation.
            "oauth" -> null
            "thread", "post", "p" -> {
                val postId = second ?: return null
                val msgId =
                    if (third?.lowercase() == "msg") {
                        allSegments.getOrNull(3)
                    } else {
                        queryMessageId(parsed.query)
                    }
                DeepLinkTarget.Thread(postId = postId, messageId = msgId)
            }
            "profile", "user", "u" -> {
                val handle = second?.trimStart('@')?.takeIf { it.isNotEmpty() } ?: return null
                DeepLinkTarget.Profile(usernameOrId = handle)
            }
            "category", "discover" -> {
                val slug = second ?: return null
                DeepLinkTarget.Category(slug = slug)
            }
            "question", "inbox" -> {
                val messageId = second ?: return null
                DeepLinkTarget.Question(messageId = messageId)
            }
            "dm", "messages" -> {
                val userId = second ?: return null
                DeepLinkTarget.Dm(userId = userId, username = parsed.query["username"].orEmpty())
            }
            "story", "stories" -> {
                val storyId = second ?: return null
                DeepLinkTarget.Story(storyId = storyId)
            }
            "bookmarks" -> DeepLinkTarget.Bookmarks
            "notifications" -> DeepLinkTarget.Notifications
            else -> null
        }
    }

    private fun parseWebPath(
        segments: List<String>,
        query: Map<String, String>,
    ): DeepLinkTarget? {
        if (segments.isEmpty()) return null
        val first = segments[0]
        val firstLower = first.lowercase()
        val second = segments.getOrNull(1)
        val third = segments.getOrNull(2)

        return when {
            firstLower in setOf("thread", "timeline", "p", "post") && second != null -> {
                DeepLinkTarget.Thread(postId = second, messageId = queryMessageId(query))
            }
            firstLower == "profile" && second != null -> {
                val handle = second.trimStart('@').takeIf { it.isNotEmpty() } ?: return null
                DeepLinkTarget.Profile(usernameOrId = handle)
            }
            firstLower in setOf("discover", "category") && second != null -> {
                DeepLinkTarget.Category(slug = second)
            }
            firstLower == "inbox" && second?.lowercase() == "messages" && third != null -> {
                DeepLinkTarget.Dm(userId = third, username = query["username"].orEmpty())
            }
            firstLower in setOf("inbox", "question") && second != null -> {
                DeepLinkTarget.Question(messageId = second)
            }
            firstLower in setOf("story", "stories") && second != null -> {
                DeepLinkTarget.Story(storyId = second)
            }
            firstLower == "bookmarks" && segments.size == 1 -> DeepLinkTarget.Bookmarks
            firstLower == "notifications" && segments.size == 1 -> DeepLinkTarget.Notifications
            // Canonical web thread URL: https://onvo.me/{username}/msg/{postId}
            segments.size == 3 &&
                second?.lowercase() == "msg" &&
                third != null &&
                firstLower !in RESERVED_WEB_SEGMENTS -> {
                DeepLinkTarget.Thread(postId = third, messageId = queryMessageId(query))
            }
            // Public profile URL: https://onvo.me/{username} or https://onvo.me/@{username}
            segments.size == 1 -> {
                val handle = first.trimStart('@')
                if (handle.isEmpty() || handle.lowercase() in RESERVED_WEB_SEGMENTS) {
                    null
                } else {
                    DeepLinkTarget.Profile(usernameOrId = handle)
                }
            }
            else -> null
        }
    }

    private fun queryMessageId(query: Map<String, String>): String? =
        query["message_id"]?.takeIf { it.isNotEmpty() }
            ?: query["messageId"]?.takeIf { it.isNotEmpty() }
            ?: query["m"]?.takeIf { it.isNotEmpty() }

    private fun Map<String, String?>.nonBlank(key: String): String? =
        this[key]?.trim()?.takeIf { it.isNotEmpty() }
}

private data class ParsedUrl(
    val scheme: String,
    val host: String,
    val segments: List<String>,
    val query: Map<String, String>,
) {
    companion object {
        fun parse(raw: String): ParsedUrl? {
            val trimmed = raw.trim()
            val schemeSep = trimmed.indexOf("://")
            if (schemeSep <= 0) return null
            val scheme = trimmed.substring(0, schemeSep).lowercase()
            if (!scheme.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) {
                return null
            }

            // Strip fragment (#...) first.
            val withoutFragment = trimmed.substring(schemeSep + 3).substringBefore('#')
            val queryIdx = withoutFragment.indexOf('?')
            val authorityAndPath = if (queryIdx >= 0) withoutFragment.substring(0, queryIdx) else withoutFragment
            val queryString = if (queryIdx >= 0) withoutFragment.substring(queryIdx + 1) else ""

            val slashIdx = authorityAndPath.indexOf('/')
            val rawAuthority = if (slashIdx >= 0) authorityAndPath.substring(0, slashIdx) else authorityAndPath
            val rawPath = if (slashIdx >= 0) authorityAndPath.substring(slashIdx + 1) else ""

            // Strip optional port from host (for http/https); keep case-insensitive host.
            val host = percentDecode(rawAuthority.substringBefore(':')).lowercase()
            val segments =
                rawPath
                    .split('/')
                    .filter { it.isNotEmpty() }
                    .map { percentDecode(it) }
                    .filter { it.isNotEmpty() }

            val query = parseQuery(queryString)
            return ParsedUrl(scheme = scheme, host = host, segments = segments, query = query)
        }

        private fun parseQuery(queryString: String): Map<String, String> {
            if (queryString.isEmpty()) return emptyMap()
            val result = LinkedHashMap<String, String>()
            for (pair in queryString.split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                val key = if (eq >= 0) percentDecode(pair.substring(0, eq)) else percentDecode(pair)
                val value = if (eq >= 0) percentDecode(pair.substring(eq + 1)) else ""
                if (key.isNotEmpty() && key !in result) {
                    result[key] = value
                }
            }
            return result
        }

        private fun percentDecode(input: String): String {
            if ('%' !in input && '+' !in input) return input
            val bytes = ByteArray(input.length)
            var outLen = 0
            var i = 0
            while (i < input.length) {
                val c = input[i]
                if (c == '%' && i + 2 < input.length) {
                    val hi = hexDigit(input[i + 1])
                    val lo = hexDigit(input[i + 2])
                    if (hi >= 0 && lo >= 0) {
                        bytes[outLen++] = ((hi shl 4) or lo).toByte()
                        i += 3
                        continue
                    }
                }
                val encoded = if (c == '+') " " else c.toString()
                val utf8 = encoded.encodeToByteArray()
                // Rare expansion for non-ASCII literal chars mixed with %XX; handle via fallback.
                if (outLen + utf8.size > bytes.size) {
                    return percentDecodeGeneral(input)
                }
                utf8.copyInto(bytes, outLen)
                outLen += utf8.size
                i++
            }
            return bytes.decodeToString(0, outLen)
        }

        private fun percentDecodeGeneral(input: String): String {
            val out = mutableListOf<Byte>()
            var i = 0
            while (i < input.length) {
                val c = input[i]
                if (c == '%' && i + 2 < input.length) {
                    val hi = hexDigit(input[i + 1])
                    val lo = hexDigit(input[i + 2])
                    if (hi >= 0 && lo >= 0) {
                        out.add(((hi shl 4) or lo).toByte())
                        i += 3
                        continue
                    }
                }
                val s = if (c == '+') " " else c.toString()
                for (b in s.encodeToByteArray()) out.add(b)
                i++
            }
            return out.toByteArray().decodeToString()
        }

        private fun hexDigit(c: Char): Int =
            when (c) {
                in '0'..'9' -> c - '0'
                in 'a'..'f' -> c - 'a' + 10
                in 'A'..'F' -> c - 'A' + 10
                else -> -1
            }
    }
}
