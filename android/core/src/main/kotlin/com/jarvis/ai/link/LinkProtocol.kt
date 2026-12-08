package com.jarvis.ai.link

import com.jarvis.ai.core.common.bool
import com.jarvis.ai.core.common.long
import com.jarvis.ai.core.common.obj
import com.jarvis.ai.core.common.parseJson
import com.jarvis.ai.core.common.str
import java.nio.ByteBuffer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The phone <-> PC link protocol, shared by every transport: messages are JSON framed with a
 * 2-byte big-endian length prefix, so a receiver can accept bytes in any slice sizes (Bluetooth
 * notifications, TCP reads) and reassemble whole messages. The desktop agent
 * (`jarvis.phone_link` in the JARVIS desktop repo) implements the same framing.
 *
 * Directions:
 *  - the phone (TCP client, or BLE peripheral later) sends *requests* — ``ping``, ``status``,
 *    ``notify``, ``speak``, ``open-url``, ``open-file``, ``message`` — each with an id and the
 *    pairing code as ``token``; the peer answers with a ``result`` carrying the same id;
 *  - the PC can also *push* ``notify``/``speak`` frames down an open connection for the phone to
 *    act on (handled here), and the phone sends unsolicited ``event`` frames (no reply expected).
 */
data class LinkMessage(
    val v: Int = 1,
    val id: String,
    val type: String,
    val token: String? = null,
    val ok: Boolean? = null,
    val error: String? = null,
    val payload: JsonObject = JsonObject(emptyMap()),
)

object LinkFrames {
    /** Frames larger than this are dropped (the stream resets); real link messages are far smaller. */
    const val MAX_FRAME = 60_000

    fun encode(message: LinkMessage): ByteArray {
        val body = buildJsonObject {
            put("v", message.v)
            put("id", message.id)
            put("type", message.type)
            message.token?.let { put("token", it) }
            message.ok?.let { put("ok", it) }
            message.error?.let { put("error", it) }
            put("payload", message.payload)
        }.toString().toByteArray(Charsets.UTF_8)
        require(body.size <= MAX_FRAME) { "link message too large: ${body.size} bytes" }
        return ByteBuffer.allocate(2 + body.size).putShort(body.size.toShort()).put(body).array()
    }

    private fun decode(body: ByteArray): LinkMessage? {
        val o = (parseJson(body.decodeToString()) as? JsonObject) ?: return null
        val id = o.str("id") ?: return null
        val type = o.str("type") ?: return null
        return LinkMessage(
            v = o.long("v")?.toInt() ?: 1,
            id = id,
            type = type,
            token = o.str("token"),
            ok = o.bool("ok"),
            error = o.str("error"),
            payload = o.obj("payload") ?: JsonObject(emptyMap()),
        )
    }

    /** Reassembles frames from arbitrary slices. Mirror of the desktop agent's FrameBuffer. */
    class Buffer {
        private val pending = ArrayList<Byte>()

        fun feed(data: ByteArray): List<LinkMessage> {
            pending.addAll(data.toList())
            val out = ArrayList<LinkMessage>()
            while (pending.size >= 2) {
                val size = ((pending[0].toInt() and 0xFF) shl 8) or (pending[1].toInt() and 0xFF)
                if (size > MAX_FRAME) {
                    // A corrupt stream cannot be resynchronised; drop it and start over.
                    pending.clear()
                    break
                }
                if (pending.size < 2 + size) break
                val body = ByteArray(size) { pending[2 + it].toByte() }
                repeat(2 + size) { pending.removeAt(0) }
                val parsed = runCatching { decode(body) }.getOrNull()
                if (parsed != null) out += parsed
            }
            return out
        }
    }
}

/** What the phone can do for a linked computer. Implemented in `:app` with real Android APIs. */
interface LinkActions {
    fun status(): JsonObject

    fun notify(text: String)

    fun speak(text: String)
}

/** The text in a request payload ("text" or "target"), trimmed, or null when missing/blank. */
fun LinkMessage.payloadText(): String? {
    val raw = (payload["text"] ?: payload["target"])?.jsonPrimitive?.contentOrNull ?: return null
    return raw.trim().takeIf { it.isNotEmpty() }
}

/**
 * Handles frames arriving at the phone (PC pushes over the open connection, or any future
 * phone-as-server transport). Requests must carry the current pairing code as their token;
 * unsolicited ``event`` frames need no reply and return null.
 */
class LinkHandler(
    private val actions: LinkActions,
    private val expectedToken: () -> String,
) {
    fun handle(message: LinkMessage): LinkMessage? {
        if (message.type == "event") return null
        if (message.token.isNullOrEmpty() || message.token != expectedToken()) {
            return result(message.id, ok = false, error = "pairing code mismatch")
        }
        return when (message.type) {
            "ping" -> result(message.id, ok = true, payload = buildJsonObject { put("pong", true) })
            "status" -> result(message.id, ok = true, payload = actions.status())
            "notify" -> {
                val text = message.payloadText()
                if (text == null) {
                    result(message.id, ok = false, error = "notify needs text")
                } else {
                    actions.notify(text.take(MAX_TEXT))
                    result(message.id, ok = true, payload = buildJsonObject { put("notified", true) })
                }
            }
            "speak" -> {
                val text = message.payloadText()
                if (text == null) {
                    result(message.id, ok = false, error = "speak needs text")
                } else {
                    actions.speak(text.take(MAX_TEXT))
                    result(message.id, ok = true, payload = buildJsonObject { put("spoken", true) })
                }
            }
            else -> result(message.id, ok = false, error = "unknown request type '${message.type.take(40)}'")
        }
    }

    private fun result(id: String, ok: Boolean, payload: JsonObject = JsonObject(emptyMap()), error: String? = null) =
        LinkMessage(id = id, type = "result", ok = ok, error = error, payload = payload)

    companion object {
        const val MAX_TEXT = 500
    }
}
