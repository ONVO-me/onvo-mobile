package me.onvo.play.session

import kotlin.random.Random

/** A page that sends anything but honest messages. The same seed always sends the same ones. */
class HostilePage(
    seed: Int,
) {
    val random = Random(seed)

    private fun chance(percent: Int) = random.nextInt(100) < percent

    /** Any JSON, and now and then something that is not. */
    private fun value(depth: Int = 0): String {
        if (depth < 4 && chance(30)) {
            val count = random.nextInt(5)
            return if (chance(50)) {
                (0 until count).joinToString(",", "[", "]") { value(depth + 1) }
            } else {
                (0 until count).joinToString(",", "{", "}") { "\"${Names.random(random)}\":${value(depth + 1)}" }
            }
        }
        if (chance(1)) {
            val levels = listOf(63, 64, 65, 5000).random(random)
            return "[".repeat(levels) + "]".repeat(levels)
        }
        if (chance(1)) return "\"" + listOf("x", "é", "\\u0041").random(random).repeat(listOf(64, 8190, 40_000).random(random)) + "\""
        if (chance(1)) return "9".repeat(20_000)
        return Scalars.random(random)
    }

    /** @param sessions the current session first, and some that are not. */
    fun message(sessions: List<String>): String {
        if (chance(5)) return value()
        // Correct apart from what is in it, so that enough gets past the first checks.
        if (chance(10)) {
            val type = listOf("event", "save", "storage", "signal").random(random)
            return """{"id":${random.nextInt(1, 10_000)},"type":"$type","session":"${sessions[0]}","version":0,${plausible()}}"""
        }
        val fields = mutableListOf<String>()
        if (chance(97)) fields += """"type":"${Types.random(random)}""""
        if (chance(90)) fields += """"session":"${sessions.random(random)}""""
        if (chance(70)) fields += """"id":${if (chance(85)) "${random.nextInt(1, 10_000)}" else value()}"""
        for (name in listOf("payload", "version", "to", "groupScope", "name", "seat", "positions")) {
            if (chance(50)) fields += if (name == "payload" && chance(40)) plausible() else """"$name":${value()}"""
        }
        if (chance(20)) fields += """"${Names.random(random)}":${value()}"""
        val text = fields.shuffled(random).joinToString(",", "{", "}")
        return if (chance(5)) damaged(text) else text
    }

    /** Payloads close enough to pass the first checks. */
    private fun plausible(): String {
        if (chance(50)) {
            val to = listOf("null", "\"@group\"", "\"other\"", "{}").random(random)
            return """"payload":{"data":${value()},"to":$to,"groupScope":"${listOf("s1", "s2", "s3").random(random)}"}"""
        }
        val operation = listOf("list", "get", "set", "delete", "sharedGet").random(random)
        val scope = listOf("\"room\"", "null", "7").random(random)
        val collection = listOf("coats", "plans", "x").random(random)
        return """"payload":{"op":"$operation","key":"map","value":${value()},"revision":${value()},""" +
            """"scope":$scope,"collection":"$collection","groupScope":"s1"}"""
    }

    private fun damaged(text: String): String {
        val place = random.nextInt(text.length)
        return when (random.nextInt(3)) {
            0 -> text.take(place)
            1 -> text.replaceRange(place, place + 1, random.nextInt(0x10000).toChar().toString())
            else -> text.replaceRange(place, place, Scalars.random(random))
        }
    }

    private companion object {
        val Types =
            (
                "ready failure room chat profile positions signal sync storage event save view ack constructor " +
                    "__proto__ "
            ).split(" ")
        val Names =
            (
                "id type session payload version to groupScope name seat positions op key value revision scope collection " +
                    "data me other graphics hasLook __proto__ constructor toString length "
            ).split(" ")
        val Scalars =
            listOf(
                "null",
                "true",
                "false",
                "0",
                "-0",
                "1",
                "-1",
                "1.5",
                "1e999",
                "-1e999",
                "1e-999",
                "9007199254740991",
                "9007199254740992",
                "-9223372036854775809",
                "18446744073709551616",
                "0.1e1",
                "NaN",
                "Infinity",
                "undefined",
                "01",
                "+1",
                ".5",
                "'x'",
                "\"\u0001\"",
            ) +
                listOf(
                    "",
                    "me",
                    "other",
                    "@group",
                    "@group:s2",
                    "host",
                    "s1",
                    "s2",
                    "play",
                    "sync.car",
                    "../../etc",
                    "room",
                    "coats",
                    "plans",
                    "list",
                    "get",
                    "set",
                    "delete",
                    "sharedGet",
                    FakeDocuments.Revision,
                    "\\ud800",
                    "\\u0000",
                    "\\udc00\\ud800é",
                    "\ud800",
                ).map { "\"$it\"" }
    }
}
