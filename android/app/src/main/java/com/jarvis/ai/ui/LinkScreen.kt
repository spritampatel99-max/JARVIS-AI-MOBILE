package com.jarvis.ai.ui

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jarvis.ai.android.link.JarvisLinkService
import com.jarvis.ai.android.link.LinkStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Phone-PC link: keep one connection to the JARVIS desktop agent so this phone can operate the PC
 * from anywhere (over Tailscale on mobile data) and the PC can push notifications/speech to the phone.
 * The PC side runs `uv run python -m jarvis.phone_link serve` and prints the pairing code used here.
 */
@Composable
fun LinkScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var address by remember { mutableStateOf(LinkStore.address(context)) }
    var code by remember { mutableStateOf(LinkStore.code(context)) }
    var text by remember { mutableStateOf("") }
    var state by remember { mutableStateOf(LinkStore.state(context)) }
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            state = LinkStore.state(context)
            delay(1_500)
        }
    }

    fun doRequest(type: String, payload: Any) {
        scope.launch {
            busy = true
            try {
                val service = JarvisLinkService.instance
                if (service == null || !service.isConnected()) {
                    result = "Not connected yet. Tap Start link, wait for Connected, then try again."
                    return@launch
                }
                val jsonPayload = payload as? kotlinx.serialization.json.JsonObject ?: buildJsonObject {
                    put("text", payload.toString())
                }
                val reply = withTimeoutOrNull(20_000) { service.request(type, jsonPayload) }
                result = when {
                    reply == null -> "The PC did not answer within 20 seconds. Is the server still running there?"
                    reply.ok == true -> "PC answered: ${reply.payload}"
                    else -> "PC refused: ${reply.error}"
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                result = "Failed (${e.javaClass.simpleName}): ${e.message?.take(160)}"
            } finally {
                busy = false
            }
        }
    }

    PageColumn {
        SectionTitle(Glyph.HUB, "Phone-PC link", "operate your PC from anywhere")
        GlassCard {
            MutedText(
                "On the PC (left switched on at home), open the desktop JARVIS Phone-PC Link app — it shows the pairing code and the address to use below. " +
                    "Or run: uv run python -m jarvis.phone_link serve. " +
                    "Put Tailscale on both devices and sign in to the same account: the PC then has a private 100.x.x.x address that works over mobile data from anywhere, with no shared Wi-Fi or cable.",
            )
            MutedText("This phone: ${Build.MANUFACTURER} ${Build.MODEL} — the desktop Link app shows this name when connected.")
        }

        GlassCard {
            FormField(
                "PC address (Tailscale IP and port, e.g. 100.101.102.103:8799)",
                address,
                { address = it },
                maxLength = 120,
            )
            FormField("Pairing code printed by the PC server", code, { code = it }, maxLength = 12)
            MutedText("State: $state")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlowButton(
                    "Start link",
                    onClick = {
                        LinkStore.save(context, address.trim(), code.trim())
                        context.startService(Intent(context, JarvisLinkService::class.java))
                        result = "Starting…"
                    },
                    enabled = address.isNotBlank() && code.isNotBlank() && !busy,
                )
                GlowButton(
                    "Stop",
                    subtle = true,
                    onClick = {
                        context.stopService(Intent(context, JarvisLinkService::class.java))
                        result = "Stopping…"
                    },
                    enabled = !busy,
                )
            }
        }

        GlassCard {
            FormField("Text for the PC", text, { text = it }, maxLength = 500)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlowButton("Ping PC", onClick = { doRequest("ping", buildJsonObject {}) }, enabled = !busy)
                GlowButton(
                    "Send message to PC",
                    onClick = { doRequest("message", buildJsonObject { put("text", text) }) },
                    enabled = !busy && text.isNotBlank(),
                    subtle = true,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlowButton(
                    "Ask PC to speak",
                    onClick = { doRequest("speak", buildJsonObject { put("text", text) }) },
                    enabled = !busy && text.isNotBlank(),
                    subtle = true,
                )
                GlowButton(
                    "Ask PC status",
                    onClick = { doRequest("status", buildJsonObject {}) },
                    enabled = !busy,
                    subtle = true,
                )
            }
            result?.let { MutedText(it) }
            MutedText(
                "While the server runs on the PC, typing notify <text> or speak <text> at its console makes this phone show/speak it. " +
                    "Keep JARVIS installed and the link started; Android may stop the connection if the app is force-stopped.",
            )
        }
    }
}
