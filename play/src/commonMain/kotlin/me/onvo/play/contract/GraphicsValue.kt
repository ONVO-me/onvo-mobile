package me.onvo.play.contract

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import me.onvo.play.json.RawJSON

/**
 * One graphics choice. Games compare these values as they are, so a switch stays a JSON
 * boolean and a named quality such as `auto` or `low` stays a JSON string.
 */
@Serializable(with = GraphicsValueSerializer::class)
sealed interface GraphicsValue {
    data class Flag(
        val value: Boolean,
    ) : GraphicsValue

    data class Choice(
        val name: String,
    ) : GraphicsValue

    val raw: RawJSON
        get() =
            when (this) {
                is Flag -> RawJSON.of(value)
                is Choice -> RawJSON.of(name)
            }
}

internal object GraphicsValueSerializer : KSerializer<GraphicsValue> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("me.onvo.play.GraphicsValue", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: GraphicsValue,
    ) = when (value) {
        is GraphicsValue.Flag -> encoder.encodeBoolean(value.value)
        is GraphicsValue.Choice -> encoder.encodeString(value.name)
    }

    override fun deserialize(decoder: Decoder): GraphicsValue {
        val element = (decoder as? JsonDecoder)?.decodeJsonElement() as? JsonPrimitive
        val flag = element?.takeIf { !it.isString }?.booleanOrNull
        return when {
            flag != null -> GraphicsValue.Flag(flag)
            element != null && element.isString -> GraphicsValue.Choice(element.content)
            else -> throw SerializationException("Expected a flag or a name")
        }
    }
}
