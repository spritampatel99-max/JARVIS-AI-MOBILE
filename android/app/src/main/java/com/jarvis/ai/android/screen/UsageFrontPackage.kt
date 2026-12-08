package com.jarvis.ai.android.screen

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process

/**
 * The package most recently used, from Android's usage stats — the fallback that lets the
 * [com.jarvis.ai.ai.tools.screen.OverlayShield] know which app is in front while the accessibility
 * service is off. Needs the person's Usage access grant; without it (or on any failure) this
 * returns null and the shield fails closed (no floating card) rather than guessing. Only package
 * names and last-used times are read; nothing about what was on screen.
 */
object UsageFrontPackage {

    fun frontPackage(context: Context): String? {
        return try {
            val ops = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return null
            val mode = ops.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
            if (mode != AppOpsManager.MODE_ALLOWED) return null
            val stats = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
            val now = System.currentTimeMillis()
            val recent = stats.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 60_000, now) ?: return null
            recent.maxByOrNull { it.lastTimeUsed }?.packageName?.takeIf { it.isNotBlank() }
        } catch (e: RuntimeException) {
            null
        }
    }
}
