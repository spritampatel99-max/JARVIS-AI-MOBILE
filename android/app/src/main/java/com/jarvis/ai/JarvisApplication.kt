package com.jarvis.ai

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.jarvis.ai.android.device.ForegroundTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class JarvisApplication : Application() {

    private val foreground = ForegroundTracker()

    val container: AppContainer by lazy { AppContainer(this, foreground) }

    /** Power/battery events for event-triggered automations. The sticky battery broadcast also delivers the current level at registration. */
    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> container.onAutomationChargingChanged(true)
                Intent.ACTION_POWER_DISCONNECTED -> container.onAutomationChargingChanged(false)
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    if (level >= 0 && scale > 0) container.onAutomationBatteryLevel(level * 100 / scale)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(foreground)
        registerReceiver(
            powerReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_BATTERY_CHANGED)
            },
        )
        // Deliver anything that came due while the app was not running and ask Android for the next wake-up.
        CoroutineScope(Dispatchers.Default).launch {
            try {
                container.schedule.tick()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // A problem here must never stop the app from opening; the wake-up is asked for again the next time anything runs.
            }
        }
    }
}
