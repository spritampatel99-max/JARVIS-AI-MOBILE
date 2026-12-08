package com.jarvis.ai

import com.jarvis.ai.link.LinkActions
import com.jarvis.ai.link.LinkFrames
import com.jarvis.ai.link.LinkHandler
import com.jarvis.ai.link.LinkMessage
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkProtocolTest {

    private class FakeActions : LinkActions {
        val notifications = mutableListOf<String>()
        val spoken = mutableListOf<String>()
        override fun status(): JsonObject = buildJsonObject {
            put("device", "Test Phone")
            put("batteryPercent", 42)
        }
        override fun notify(text: String) { notifications += text }
        override fun speak(text: String) { spoken += text }
    }

    private fun msg(type: String, token: String? = "123456", text: String? = null, id: String = "m1") = LinkMessage(
        id = id,
        type = type,
        token = token,
        payload = if (text == null) JsonObject(emptyMap()) else buildJsonObject { put("text", text) },
    )

    // ---- framing ----

    @Test fun `a frame round trips through the buffer`() {
        val buf = LinkFrames.Buffer()
        val message = msg("notify", text = "héllo — phone")
        assertEquals(listOf(message), buf.feed(LinkFrames.encode(message)))
    }

    @Test fun `a frame survives byte at a time delivery`() {
        val buf = LinkFrames.Buffer()
        val message = msg("status")
        val got = mutableListOf<LinkMessage>()
        for (b in LinkFrames.encode(message)) got += buf.feed(byteArrayOf(b))
        assertEquals(listOf(message), got)
    }

    @Test fun `two frames in one feed and a partial third`() {
        val buf = LinkFrames.Buffer()
        val a = LinkFrames.encode(msg("ping", id = "1"))
        val b = LinkFrames.encode(msg("status", id = "2"))
        val c = LinkFrames.encode(msg("notify", text = "x".repeat(50), id = "3"))
        val out = buf.feed(a + b + c.copyOfRange(0, 7)).toMutableList()
        assertEquals(listOf("1", "2"), out.map { it.id })
        out += buf.feed(c.copyOfRange(7, c.size))
        assertEquals(listOf("1", "2", "3"), out.map { it.id })
    }

    @Test fun `an oversized length prefix resets the buffer`() {
        val buf = LinkFrames.Buffer()
        val corrupt = byteArrayOf(0xFF.toByte(), 0xFF.toByte()) + ByteArray(10) { 0x78 }
        assertTrue(buf.feed(corrupt).isEmpty())
        assertEquals(listOf(msg("ping")), buf.feed(LinkFrames.encode(msg("ping"))))
    }

    @Test fun `encoding an oversized message is rejected`() {
        val huge = msg("notify", text = "x".repeat(70_000))
        kotlin.test.assertFailsWith<IllegalArgumentException> { LinkFrames.encode(huge) }
    }

    // ---- handler ----

    private val actions = FakeActions()
    private val handler = LinkHandler(actions) { "123456" }

    @Test fun `events need no reply`() {
        assertNull(handler.handle(msg("event", token = null)))
    }

    @Test fun `a wrong or missing pairing code is refused without acting`() {
        val wrong = handler.handle(msg("notify", token = "000000", text = "hi"))!!
        assertFalse(wrong.ok!!)
        assertTrue(wrong.error!!.contains("pairing code"))
        val missing = handler.handle(msg("speak", token = null, text = "hi"))!!
        assertFalse(missing.ok!!)
        assertTrue(actions.notifications.isEmpty() && actions.spoken.isEmpty())
    }

    @Test fun `ping and status answer with the actions payload`() {
        val ping = handler.handle(msg("ping"))!!
        assertTrue(ping.ok!!)
        assertEquals("result", ping.type)
        val status = handler.handle(msg("status"))!!
        assertTrue(status.ok!!)
        assertEquals("Test Phone", status.payload["device"].toString().trim('"'))
    }

    @Test fun `notify and speak act and confirm`() {
        assertTrue(handler.handle(msg("notify", text = "hello"))!!.ok!!)
        assertTrue(handler.handle(msg("speak", text = "say this"))!!.ok!!)
        assertEquals(listOf("hello"), actions.notifications)
        assertEquals(listOf("say this"), actions.spoken)
    }

    @Test fun `notify without text is refused honestly`() {
        val reply = handler.handle(msg("notify"))!!
        assertFalse(reply.ok!!)
        assertTrue(reply.error!!.contains("needs text"), reply.error!!)
    }

    @Test fun `an unknown request type is refused by name`() {
        val reply = handler.handle(msg("launch-missiles"))!!
        assertFalse(reply.ok!!)
        assertTrue(reply.error!!.contains("launch-missiles"), reply.error!!)
    }

    @Test fun `long texts are capped before they reach the phone`() {
        handler.handle(msg("notify", text = "y".repeat(2_000)))
        assertEquals(LinkHandler.MAX_TEXT, actions.notifications.single().length)
    }
}
