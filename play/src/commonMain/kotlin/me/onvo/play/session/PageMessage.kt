package me.onvo.play.session

import kotlin.math.ceil
import kotlin.math.floor
import me.onvo.play.contract.GameViewport
import me.onvo.play.contract.GraphicsValue
import me.onvo.play.contract.PersonalLinkPort
import me.onvo.play.contract.RoomDataChange
import me.onvo.play.json.RawJSON

/** The messages a [GameSession] sends to a page, as `bridge.js` reads them. */
internal class PageMessage private constructor(
    val kind: PageOutbox.Kind,
    type: String,
    vararg fields: Pair<String, RawJSON?>,
) {
    val json = RawJSON.objectOf(listOf("type" to RawJSON.of(type)) + fields)

    companion object {
        fun view(
            view: RawJSON,
            storageMode: String,
            role: PersonalLinkPort.Role? = null,
        ): PageMessage {
            val instance =
                role?.let {
                    RawJSON.objectOf(
                        "role" to RawJSON.of(it.wire),
                        "preview" to RawJSON.of(false),
                    )
                }
            return PageMessage(
                PageOutbox.Kind.View,
                "view",
                "payload" to view,
                "storageMode" to RawJSON.of(storageMode),
                "instance" to instance,
            )
        }

        fun answer(
            id: Long,
            result: RawJSON?,
        ) = PageMessage(PageOutbox.Kind.Answer, "ack", "id" to RawJSON.of(id), "result" to result)

        fun refusal(
            id: Long,
            code: String,
        ) = PageMessage(PageOutbox.Kind.Answer, "ack", "id" to RawJSON.of(id), "error" to RawJSON.of(code))

        // Room

        fun event(
            from: String,
            data: RawJSON,
        ) = PageMessage(PageOutbox.Kind.News, "event", "from" to RawJSON.of(from), "payload" to data)

        fun signal(
            from: String,
            data: RawJSON,
        ) = PageMessage(PageOutbox.Kind.Motion(from, null), "signal", "from" to RawJSON.of(from), "payload" to data)

        fun sync(
            from: String,
            name: String,
            data: RawJSON,
            session: String,
        ) = PageMessage(
            PageOutbox.Kind.Motion(from, name),
            "sync",
            "session" to RawJSON.of(session),
            "from" to RawJSON.of(from),
            "name" to RawJSON.of(name),
            "payload" to data,
        )

        fun data(
            change: RoomDataChange,
            session: String,
        ) = PageMessage(
            PageOutbox.Kind.News,
            "data",
            "session" to RawJSON.of(session),
            "payload" to
                RawJSON.objectOf(
                    "collection" to RawJSON.of(change.collection),
                    "key" to RawJSON.of(change.key),
                    "revision" to (change.revision?.let { RawJSON.of(it) } ?: RawJSON.Null),
                ),
        )

        // Player

        fun viewport(viewport: GameViewport): PageMessage {
            // The browser reports whole CSS pixels, and insets that never fall short.
            fun size(value: Double) = RawJSON.of(maxOf(0.0, floor(value + 0.5)))

            fun inset(value: Double) = RawJSON.of(maxOf(0.0, ceil(value)))
            val insets = viewport.insets
            return PageMessage(
                PageOutbox.Kind.Setting("viewport"),
                "viewport",
                "payload" to
                    RawJSON.objectOf(
                        "width" to size(viewport.width),
                        "height" to size(viewport.height),
                        "insets" to
                            RawJSON.objectOf(
                                "top" to inset(insets.top),
                                "bottom" to inset(insets.bottom),
                                "left" to inset(insets.left),
                                "right" to inset(insets.right),
                            ),
                        "layout" to RawJSON.of(viewport.layout.wire),
                        "fullscreen" to RawJSON.of(viewport.fullscreen),
                        "collapsed" to RawJSON.of(viewport.collapsed),
                    ),
            )
        }

        fun focus(active: Boolean) = PageMessage(PageOutbox.Kind.Focus, "focus", "active" to RawJSON.of(active))

        fun sound(enabled: Boolean) = PageMessage(PageOutbox.Kind.Setting("sound"), "sound", "enabled" to RawJSON.of(enabled))

        /** Games only learn the sign. */
        fun look(
            x: Double,
            y: Double,
        ) = PageMessage(
            PageOutbox.Kind.Setting("look"),
            "look",
            "x" to RawJSON.of(if (x < 0) -1 else 1),
            "y" to RawJSON.of(if (y < 0) -1 else 1),
        )

        fun graphics(settings: List<Pair<String, GraphicsValue>>) = PageMessage(
            PageOutbox.Kind.Setting("graphics"),
            "graphics",
            "settings" to RawJSON.objectOf(settings.map { (name, value) -> name to value.raw }),
        )
    }
}
