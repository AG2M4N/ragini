package ragini.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive

/** The one JSON configuration used for everything the server sends or receives. */
val RaginiJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
}

/**
 * Reads a flag that is 0/1 in list responses (straight from SQLite) and
 * true/false in detail responses. Always writes true/false.
 */
object FlexBooleanSerializer : KSerializer<Boolean> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("ragini.FlexBoolean", PrimitiveKind.BOOLEAN)

    override fun serialize(encoder: Encoder, value: Boolean) {
        encoder.encodeBoolean(value)
    }

    override fun deserialize(decoder: Decoder): Boolean {
        val json = decoder as? JsonDecoder ?: return decoder.decodeBoolean()
        val text = (json.decodeJsonElement() as? JsonPrimitive)?.content ?: return false
        if (text.equals("true", ignoreCase = true)) return true
        val number = text.toDoubleOrNull() ?: return false
        return number != 0.0
    }
}

/**
 * Reads text that may arrive as a bare number. Used for fields that come out of
 * the parsed booking slip (serial number, age, ...), whose type the server does
 * not enforce.
 */
object FlexStringSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("ragini.FlexString", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: String) {
        encoder.encodeString(value)
    }

    override fun deserialize(decoder: Decoder): String {
        val json = decoder as? JsonDecoder ?: return decoder.decodeString()
        val element = json.decodeJsonElement()
        return (element as? JsonPrimitive)?.content ?: element.toString()
    }
}
