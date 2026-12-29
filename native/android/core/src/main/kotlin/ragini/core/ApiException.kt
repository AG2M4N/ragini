package ragini.core

import java.io.IOException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The server answered, but not with success. [message] is fit to show. */
class ApiException(
    val status: Int,
    override val message: String,
) : Exception(message)

/** A sentence to show the user for any failure of a server call. */
fun Throwable.userMessage(): String = when (this) {
    is ApiException ->
        if (message == "session_superseded") {
            "This account was signed in on another device."
        } else {
            message
        }
    is NotConnectedException -> message.orEmpty()
    is IOException -> "Could not reach the clinic server. Check the connection and try again."
    else -> message?.takeIf { it.isNotBlank() } ?: toString()
}

/** Builds the exception from an error reply, using FastAPI's {"detail": ...}. */
internal fun apiException(status: Int, body: String): ApiException {
    val detail = try {
        (RaginiJson.parseToJsonElement(body) as? JsonObject)?.get("detail")
    } catch (e: IllegalArgumentException) { // includes SerializationException
        null
    }
    return ApiException(status, detailMessage(detail) ?: "HTTP $status")
}

// "detail" is a plain string, an object with a "message" (the sign-in
// conflict), or a list of {"loc": [...], "msg": "..."} when validation fails.
private fun detailMessage(detail: JsonElement?): String? {
    val text = when (detail) {
        null, JsonNull -> null
        is JsonPrimitive -> detail.content
        is JsonObject -> (detail["message"] as? JsonPrimitive)?.content ?: detail.toString()
        is JsonArray -> detail.joinToString("\n") { validationMessage(it) }
    }
    return text?.takeIf { it.isNotBlank() }
}

private fun validationMessage(item: JsonElement): String {
    val error = item as? JsonObject ?: return item.toString()
    val message = (error["msg"] as? JsonPrimitive)?.content ?: return item.toString()
    val field = ((error["loc"] as? JsonArray)?.lastOrNull() as? JsonPrimitive)?.content
    return if (field == null || field == "body") message else "$field: $message"
}
