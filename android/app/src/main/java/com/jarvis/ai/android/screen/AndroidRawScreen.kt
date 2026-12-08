package com.jarvis.ai.android.screen

import android.accessibilityservice.AccessibilityService
import com.jarvis.ai.ai.tools.screen.FrontApp
import com.jarvis.ai.ai.tools.screen.PhoneAction
import com.jarvis.ai.ai.tools.screen.RawBox
import com.jarvis.ai.ai.tools.screen.RawResult
import com.jarvis.ai.ai.tools.screen.RawRows
import com.jarvis.ai.ai.tools.screen.ScreenRow
import com.jarvis.ai.ai.tools.screen.RawScreen
import com.jarvis.ai.ai.tools.screen.RawTap
import com.jarvis.ai.ai.tools.screen.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The accessibility service seen as the core's [RawScreen]. It is only ever handed to the core inside a GuardedScreenControl,
 * which supplies the package check and refuses actions on protected apps. Every call asks Android for the service afresh, so
 * a service the person switched off is noticed on the next request.
 */
class AndroidRawScreen : RawScreen {

    override val connected: Boolean get() = ScreenHub.accessibility != null

    override fun front(): FrontApp? {
        val service = ScreenHub.accessibility ?: return null
        val pkg = service.frontPackage() ?: return null
        return FrontApp(pkg, service.labelOf(pkg))
    }

    override suspend fun snapshot(allow: (String) -> Boolean): Snapshot {
        val service = ScreenHub.accessibility ?: return Snapshot.None.also { note("read_screen: accessibility service is not running") }
        return withContext(Dispatchers.Default) {
            when (val read = service.read(allow)) {
                is JarvisAccessibilityService.Read.Text -> Snapshot.Text(read.app, read.lines).also {
                    note("read_screen: read ${read.lines.size} lines from ${read.app.label}")
                }
                is JarvisAccessibilityService.Read.Refused -> Snapshot.Refused(read.app).also {
                    note("read_screen: refused for ${read.app.label} (protected app)")
                }
                JarvisAccessibilityService.Read.None -> Snapshot.None.also { note("read_screen: no readable window") }
            }
        }
    }

    override suspend fun scroll(down: Boolean, allow: (String) -> Boolean): RawResult {
        val service = ScreenHub.accessibility ?: return RawResult.Failed("The accessibility service is not running.").also {
            note("scroll: accessibility service is not running")
        }
        return withContext(Dispatchers.Default) {
            when (val result = service.scroll(down, allow)) {
                is JarvisAccessibilityService.Scroll.Done -> RawResult.Done(result.app).also {
                    note("scroll ${if (down) "down" else "up"}: asked ${result.app.label} (Android does not report the result)")
                }
                is JarvisAccessibilityService.Scroll.Refused -> RawResult.Refused(result.app).also {
                    note("scroll: refused for ${result.app.label} (protected app)")
                }
                is JarvisAccessibilityService.Scroll.NothingToScroll -> RawResult.Failed("There is nothing to scroll in ${result.app.label}.").also {
                    note("scroll: nothing scrollable in ${result.app.label}")
                }
                is JarvisAccessibilityService.Scroll.CouldNot -> RawResult.Failed("${result.app.label} did not scroll.").also {
                    note("scroll: ${result.app.label} did not accept the scroll")
                }
                JarvisAccessibilityService.Scroll.NoWindow -> RawResult.Failed("No window could be read.").also {
                    note("scroll: no readable window")
                }
            }
        }
    }

    override suspend fun tap(label: String, allow: (String) -> Boolean): RawTap {
        val service = ScreenHub.accessibility ?: return RawTap.Failed("The accessibility service is not running.").also {
            note("tap \"$label\": accessibility service is not running")
        }
        val result = withContext(Dispatchers.Default) { service.tap(label, allow) }
        noteTap(label, result)
        return result
    }

    override suspend fun type(text: String, allow: (String) -> Boolean): RawResult {
        val service = ScreenHub.accessibility ?: return RawResult.Failed("The accessibility service is not running.").also {
            note("type_text: accessibility service is not running")
        }
        val result = withContext(Dispatchers.Default) { service.type(text, allow) }
        note(
            when (result) {
                is RawResult.Done -> "type_text: typed into ${result.app?.label ?: "the app in front"}"
                is RawResult.Refused -> "type_text: refused for ${result.app.label} (protected app)"
                is RawResult.Failed -> "type_text: ${result.reason}"
            },
        )
        return result
    }

    override suspend fun box(allow: (String) -> Boolean): RawBox {
        val service = ScreenHub.accessibility ?: return RawBox.None
        return withContext(Dispatchers.Default) { service.box(allow) }
    }

    override suspend fun rows(allow: (String) -> Boolean): RawRows {
        val service = ScreenHub.accessibility ?: return RawRows.None.also { note("rows: accessibility service is not running") }
        val result = withContext(Dispatchers.Default) { service.rows(allow) }
        note(
            when (result) {
                is RawRows.Found -> "read_screen_rows: ${result.rows.size} rows from ${result.app.label}"
                is RawRows.Refused -> "read_screen_rows: refused for ${result.app.label} (protected app)"
                RawRows.None -> "read_screen_rows: no list found on screen"
            },
        )
        return result
    }

    override suspend fun pressRow(allow: (String) -> Boolean, inApps: Set<String>, pick: (ScreenRow) -> Boolean): RawTap {
        val service = ScreenHub.accessibility ?: return RawTap.Failed("The accessibility service is not running.").also {
            note("row press: accessibility service is not running")
        }
        val result = withContext(Dispatchers.Default) { service.pressRow(allow, inApps, pick) }
        noteTap("row", result)
        return result
    }

    override suspend fun perform(action: PhoneAction): RawResult {
        val service = ScreenHub.accessibility ?: return RawResult.Failed("The accessibility service is not running.").also {
            note("navigate $action: accessibility service is not running")
        }
        val accepted = service.press(globalAction(action))
        note(if (accepted) "navigate $action: Android accepted" else "navigate $action: Android refused")
        return if (accepted) RawResult.Done(front()) else RawResult.Failed("Android did not accept that.")
    }

    private fun note(message: String) = ScreenHub.noteScreenDiagnostic(message)

    private fun noteTap(label: String, result: RawTap) {
        note(
            when (result) {
                is RawTap.Done -> "tap \"$label\": pressed in ${result.app.label}"
                is RawTap.Refused -> "tap \"$label\": refused for ${result.app.label} (protected app)"
                RawTap.NotFound -> "tap \"$label\": no matching control on screen"
                is RawTap.Ambiguous -> "tap \"$label\": ${result.count} matches, none pressed"
                is RawTap.Failed -> "tap \"$label\": ${result.reason}"
            },
        )
    }

    private fun globalAction(action: PhoneAction): Int = when (action) {
        PhoneAction.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
        PhoneAction.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
        PhoneAction.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
        PhoneAction.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
        PhoneAction.QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
        PhoneAction.LOCK -> AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
        PhoneAction.SCREENSHOT -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
    }
}
