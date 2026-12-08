package com.jarvis.ai.android.link

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.jarvis.ai.JarvisApplication
import com.jarvis.ai.link.LinkActions
import com.jarvis.ai.link.LinkFrames
import com.jarvis.ai.link.LinkHandler
import com.jarvis.ai.link.LinkMessage
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The link settings and live state, kept in private preferences the Link screen reads. */
object LinkStore {
    private const val PREFS = "jarvis_link"
    private const val KEY_ADDRESS = "address"
    private const val KEY_CODE = "code"
    private const val KEY_STATE = "state"

    fun address(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ADDRESS, "").orEmpty()

    fun code(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CODE, "").orEmpty()

    fun state(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STATE, "Not started").orEmpty()

    fun save(context: Context, address: String, code: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ADDRESS, address)
            .putString(KEY_CODE, code)
            .apply()
    }

    fun setState(context: Context, state: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_STATE, state).apply()
    }
}

/**
 * Keeps one TCP connection to the PC link server (over Tailscale/the internet, or the LAN for
 * testing) and carries the shared link protocol both ways: the person asks the PC to do things
 * from the Link screen, and PC pushes (notify/speak) arrive here and are acted on. Reconnects with
 * backoff while started. Started and stopped from Prefs > Phone-PC Link.
 */
class JarvisLinkService : Service() {

    companion object {
        @Volatile
        var instance: JarvisLinkService? = null
            private set
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null
    private val writeLock = Any()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<LinkMessage>>()
    private val buffer = LinkFrames.Buffer()

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var connected = false

    @Volatile
    private var running = false

    private lateinit var handler: LinkHandler
    private lateinit var actions: AndroidLinkActions

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        val container = (application as JarvisApplication).container
        actions = AndroidLinkActions(this, container)
        handler = LinkHandler(actions) { LinkStore.code(this) }
        // The voice stack must be created on the main thread (its recogniser requires it); opening
        // the service from the UI thread is the safe moment to touch it.
        runCatching { container.voice }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        running = true
        loopJob?.cancel()
        loopJob = scope.launch { connectLoop() }
        return START_STICKY
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        running = false
        loopJob?.cancel()
        closeSocket()
        failPending(IOException("link stopped"))
        LinkStore.setState(this, "Stopped")
        scope.cancel()
        super.onDestroy()
    }

    fun isConnected(): Boolean = connected && socket?.isClosed == false

    /** Sends one request (ping/status/notify/speak/message/open-url/open-file) and awaits its result. */
    suspend fun request(type: String, payload: JsonObject): LinkMessage {
        val s = socket
        if (s == null || s.isClosed || !connected) {
            throw IOException("Not connected to the PC. Tap Start link and check the address.")
        }
        val message = LinkMessage(
            id = UUID.randomUUID().toString(),
            type = type,
            token = LinkStore.code(this),
            payload = payload,
        )
        val deferred = CompletableDeferred<LinkMessage>()
        pending[message.id] = deferred
        try {
            // Socket writes must not run on the caller's (main) thread.
            withContext(Dispatchers.IO) { sendFrame(message) }
            return deferred.await()
        } finally {
            pending.remove(message.id)
        }
    }

    private suspend fun connectLoop() {
        var attempt = 0
        while (running) {
            val parsed = parseAddress(LinkStore.address(this))
            if (parsed == null) {
                LinkStore.setState(this, "Enter the PC address as host:port, then tap Start link.")
                delay(2_000)
                continue
            }
            val (host, port) = parsed
            try {
                LinkStore.setState(this, "Connecting to $host:$port…")
                val s = Socket()
                socket = s
                s.connect(InetSocketAddress(host, port), 10_000)
                connected = true
                attempt = 0
                LinkStore.setState(this, "Connected to $host:$port")
                sendFrame(
                    LinkMessage(
                        id = UUID.randomUUID().toString(),
                        type = "event",
                        payload = buildJsonObject {
                            put("name", "hello")
                            put("status", handlerStatus())
                        },
                    ),
                )
                val input = s.getInputStream()
                val chunk = ByteArray(4096)
                while (running) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    for (message in buffer.feed(chunk.copyOf(n))) handleIncoming(message)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (running) LinkStore.setState(this, "Disconnected (${e.javaClass.simpleName}: ${e.message?.take(80)}). Retrying…")
            } finally {
                connected = false
                closeSocket()
                failPending(IOException("connection to the PC closed"))
            }
            if (!running) break
            delay(backoffMs(attempt))
            attempt++
        }
    }

    private fun handlerStatus(): JsonObject = actions.status()

    private fun handleIncoming(message: LinkMessage) {
        if (message.type == "result") {
            pending.remove(message.id)?.complete(message)
            return
        }
        val response = runCatching { handler.handle(message) }.getOrNull()
        if (response != null) runCatching { sendFrame(response) }
    }

    private fun sendFrame(message: LinkMessage) {
        val s = socket ?: throw IOException("socket is closed")
        synchronized(writeLock) {
            s.getOutputStream().apply {
                write(LinkFrames.encode(message))
                flush()
            }
        }
    }

    private fun failPending(error: Throwable) {
        val waiting = pending.values.toList()
        pending.clear()
        waiting.forEach { it.completeExceptionally(error) }
    }

    private fun closeSocket() {
        connected = false
        runCatching { socket?.close() }
        socket = null
    }

    private fun parseAddress(address: String): Pair<String, Int>? {
        val sep = address.lastIndexOf(':')
        if (sep <= 0) return null
        val port = address.substring(sep + 1).trim().toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        val host = address.substring(0, sep).trim()
        return host.takeIf { it.isNotEmpty() }?.let { it to port }
    }

    private fun backoffMs(attempt: Int): Long = when (attempt) {
        0 -> 1_000L
        1 -> 2_000L
        2 -> 4_000L
        3 -> 8_000L
        else -> 15_000L
    }
}

/** The phone-side actions a linked PC can ask for, using real Android APIs. */
private class AndroidLinkActions(
    private val context: Context,
    private val container: com.jarvis.ai.AppContainer,
) : LinkActions {

    override fun status(): JsonObject {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else null
        return buildJsonObject {
            put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            put("android", Build.VERSION.RELEASE.orEmpty())
            if (percent != null) put("batteryPercent", percent)
            put("charging", status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
            put("time", Instant.now().toString())
            put("appVersion", container.appVersion)
        }
    }

    override fun notify(text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channelId = "jarvis_link"
        manager.createNotificationChannel(
            NotificationChannel(channelId, "Phone-PC link", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val icon = context.applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.ic_dialog_info
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(icon)
            .setContentTitle("JARVIS Link")
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(text.hashCode() and 0x7fffffff, notification) }
    }

    override fun speak(text: String) {
        runCatching { container.voice.speakPrivately(text) }
    }
}
