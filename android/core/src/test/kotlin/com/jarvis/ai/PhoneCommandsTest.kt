package com.jarvis.ai

import com.jarvis.ai.ai.intent.NativeCommands
import com.jarvis.ai.ai.tools.ToolArgs
import com.jarvis.ai.ai.tools.ToolError
import com.jarvis.ai.ai.tools.ToolResult
import com.jarvis.ai.ai.tools.Verification
import com.jarvis.ai.ai.tools.WebLinks
import com.jarvis.ai.ai.tools.builtin.AccessLine
import com.jarvis.ai.ai.tools.builtin.AccessReporter
import com.jarvis.ai.ai.tools.builtin.AppLauncher
import com.jarvis.ai.ai.tools.builtin.BrightnessResult
import com.jarvis.ai.ai.tools.builtin.CalculateTool
import com.jarvis.ai.ai.tools.builtin.Calculator
import com.jarvis.ai.ai.tools.builtin.CheckAccessTool
import com.jarvis.ai.ai.tools.builtin.ConvertUnitsTool
import com.jarvis.ai.ai.tools.builtin.CopyToClipboardTool
import com.jarvis.ai.ai.tools.builtin.DaysUntilTool
import com.jarvis.ai.ai.tools.builtin.ReadClipboardTool
import com.jarvis.ai.ai.tools.builtin.AddCalendarEventTool
import com.jarvis.ai.ai.tools.builtin.CalendarAddResult
import com.jarvis.ai.ai.tools.builtin.CalendarEventHit
import com.jarvis.ai.ai.tools.builtin.CalendarListResult
import com.jarvis.ai.ai.tools.builtin.CalendarPort
import com.jarvis.ai.ai.tools.builtin.DeleteCalendarEventTool
import com.jarvis.ai.ai.tools.builtin.ListCalendarEventsTool
import com.jarvis.ai.ai.tools.builtin.CountAppsTool
import com.jarvis.ai.ai.tools.builtin.DismissAlarmTool
import com.jarvis.ai.ai.tools.builtin.InstalledApp
import com.jarvis.ai.ai.tools.builtin.LaunchResult
import com.jarvis.ai.ai.tools.builtin.OpenMapsTool
import com.jarvis.ai.ai.tools.builtin.OpenSettingsTool
import com.jarvis.ai.ai.tools.builtin.PhoneSettingsPort
import com.jarvis.ai.ai.tools.builtin.RandomPickTool
import com.jarvis.ai.ai.tools.builtin.SetVolumeTool
import com.jarvis.ai.ai.tools.builtin.TimeTool
import com.jarvis.ai.ai.tools.builtin.SetBrightnessTool
import com.jarvis.ai.ai.tools.builtin.SetSoundModeTool
import com.jarvis.ai.ai.tools.builtin.SettingsPage
import com.jarvis.ai.ai.tools.builtin.SoundMode
import com.jarvis.ai.ai.tools.builtin.SoundResult
import com.jarvis.ai.ai.tools.builtin.UnitConverter
import com.jarvis.ai.ai.tools.builtin.UrlOpener
import com.jarvis.ai.ai.tools.builtin.VolumePort
import com.jarvis.ai.ai.tools.builtin.VolumeSetResult
import com.jarvis.ai.ai.tools.builtin.VolumeStream
import com.jarvis.ai.ai.tools.screen.ClearResult
import com.jarvis.ai.ai.tools.screen.GuardedNotifications
import com.jarvis.ai.ai.tools.screen.MarkNotificationsReadTool
import com.jarvis.ai.ai.tools.screen.NotificationInfo
import com.jarvis.ai.ai.tools.screen.NotificationMarkResult
import com.jarvis.ai.ai.tools.screen.NotificationPort
import com.jarvis.ai.ai.tools.screen.NotificationReplyResult
import com.jarvis.ai.ai.tools.screen.ReplyNotificationTool
import com.jarvis.ai.ai.tools.screen.ScreenGuard
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive

class PhoneCommandsTest {

    private fun value(text: String): String = assertIs<Calculator.Outcome.Value>(Calculator.evaluate(text), text).text
    private fun error(text: String): String = assertIs<Calculator.Outcome.Error>(Calculator.evaluate(text), text).message

    // ---- calculator ------------------------------------------------------------------------------------------------------

    @Test
    fun spokenArithmeticIsWorkedOutExactly() {
        assertEquals("360", value("15 percent of 2400"))
        assertEquals("20", value("(2 + 3) * 4"))
        assertEquals("1024", value("2 to the power of 10"))
        assertEquals("12", value("square root of 144"))
        assertEquals("9", value("3 squared"))
        assertEquals("0.3", value("0.1 + 0.2"))
        assertEquals("5", value("10 divided by 2"))
        assertEquals("14", value("2 plus 3 times 4"))
        assertEquals("1500", value("1,000 plus 500"))
        assertEquals("-3", value("2 minus 5"))
        assertEquals("6", value("2 x 3"))
        assertEquals("3.33333333333", value("10 / 3"))
        assertEquals("0.5", value("50%"))
    }

    @Test
    fun badOrDangerousArithmeticIsRefusedNotGuessed() {
        assertTrue(error("1 / 0").contains("zero"))
        assertTrue(error("square root of -4").contains("negative"))
        assertTrue(error("10 ^ 500").contains("large"))
        assertTrue(error("9 ^ 9 ^ 9").isNotEmpty())
        assertTrue(error("(".repeat(60) + "1" + ")".repeat(60)).isNotEmpty())
        assertTrue(error("1 + ".repeat(80) + "1").isNotEmpty())
        assertTrue(error("2 + System.exit(0)").isNotEmpty())
        assertTrue(error("2; rm -rf /").isNotEmpty())
        assertTrue(error("2 +").isNotEmpty())
        assertTrue(error("").isNotEmpty())
        assertTrue(error("1".repeat(200)).isNotEmpty())
    }

    @Test
    fun aSentenceIsNeverTakenForASum() {
        assertFalse(Calculator.looksLikeArithmetic("call mom"))
        assertFalse(Calculator.looksLikeSum("2024"))
        assertFalse(Calculator.looksLikeSum("hello 5"))
        assertTrue(Calculator.looksLikeSum("5 plus 5"))
    }

    // ---- productivity (tasks, notes, reminders, overview) ------------------------------------------------------------------

    @Test
    fun productivityPhrasesRunThePlannerTools() {
        assertEquals("add_task", tool("add a task to buy milk"))
        assertEquals("buy milk", arg("add a task to buy milk", "title"))
        assertEquals("add_task", tool("new task call the bank"))
        assertEquals("call the bank", arg("new task call the bank", "title"))
        assertEquals("buy milk", arg("add a task to buy milk tomorrow", "title"))
        assertEquals(java.time.LocalDate.now().plusDays(1).toString(), arg("add a task to buy milk tomorrow", "due_date"))
        assertNull(tool("add a task"))
        assertEquals("add_note", tool("add a note that the car is red"))
        assertEquals("the car is red", arg("add a note that the car is red", "text"))
        assertEquals("add_note", tool("note that the car is red"))
        assertEquals("daily_overview", tool("show my daily overview"))
        assertEquals("daily_overview", tool("daily overview"))
        assertEquals("daily_overview", tool("what is my daily overview"))
    }

    @Test
    fun reminderPhrasesParseHourMinuteAndDate() {
        assertEquals("add_reminder", tool("remind me to call mom at 9 am"))
        assertEquals("call mom", arg("remind me to call mom at 9 am", "text"))
        assertEquals("9", arg("remind me to call mom at 9 am", "hour"))
        assertEquals("0", arg("remind me to call mom at 9 am", "minute"))
        assertEquals("21", arg("remind me to call mom at 9 pm", "hour"))
        assertEquals("30", arg("remind me to call mom at 21:30", "minute"))
        assertEquals("add_reminder", tool("remind me tomorrow at 9 am to call mom"))
        assertEquals(java.time.LocalDate.now().plusDays(1).toString(), arg("remind me tomorrow at 9 am to call mom", "date"))
        assertEquals("add_reminder", tool("remind me to stretch in 20 minutes"))
        assertEquals("stretch", arg("remind me to stretch in 20 minutes", "text"))
        assertNull(tool("remind me"))
        assertNull(tool("remind me to call mom at 25 am"))
    }

    @Test
    fun volumeAndClipboardPhrasesRunTheirTools() {
        assertEquals("set_volume", tool("set volume to 40"))
        assertEquals("media", arg("set volume to 40", "stream"))
        assertEquals("40", arg("set volume to 40", "percent"))
        assertEquals("ring", arg("set ring volume to 30%", "stream"))
        assertEquals("30", arg("set ring volume to 30%", "percent"))
        assertNull(tool("set volume to 140"))
        assertEquals("media_control", tool("volume up"))
        assertEquals("read_clipboard", tool("read my clipboard"))
        assertEquals("read_clipboard", tool("what is on my clipboard"))
        assertEquals("get_device_info", tool("how much ram do i have"))
        assertEquals("get_device_info", tool("battery health"))
    }

    @Test
    fun worldClockAndDaysUntilPhrases() {
        assertEquals("get_time", tool("what time is it in Tokyo"))
        assertEquals("Asia/Tokyo", arg("what time is it in Tokyo", "zone"))
        assertNull(tool("what time is it in Atlantis"))

        val clock = Clock.fixed(Instant.parse("2026-12-08T04:00:00Z"), ZoneId.of("UTC"))
        fun stepAt(text: String) = (NativeCommands.match(text, clock) as? NativeCommands.Match.Run)?.steps?.singleOrNull()
        val until = stepAt("how many days until 25 December")
        assertEquals("days_until", until?.tool)
        assertEquals("2026-12-25", until?.parameters?.get("date")?.jsonPrimitive?.content)
        val past = stepAt("how many days until 1 January")
        assertEquals("2027-01-01", past?.parameters?.get("date")?.jsonPrimitive?.content)
        assertEquals("days_until", stepAt("days until tomorrow")?.tool)
    }

    @Test
    fun setVolumeToolReportsAndroidLevels() = runTest {
        val fake = object : VolumePort {
            var gotStream: VolumeStream? = null
            var gotPercent: Int? = null
            override fun setPercent(stream: VolumeStream, percent: Int): VolumeSetResult {
                gotStream = stream
                gotPercent = percent
                return VolumeSetResult.Done(before = 5, after = 12, max = 25)
            }
        }
        val ok = assertIs<ToolResult.Success>(SetVolumeTool(fake).execute(args("stream" to "ring", "percent" to 50)))
        assertEquals(VolumeStream.RING, fake.gotStream)
        assertEquals(50, fake.gotPercent)
        assertTrue(ok.message.contains("48%"), ok.message)
        assertEquals("48", ok.data["volume_percent"])
    }

    @Test
    fun daysUntilToolCountsFromTheClock() = runTest {
        val clock = Clock.fixed(Instant.parse("2026-12-08T04:00:00Z"), ZoneId.of("UTC"))
        val text = assertIs<ToolResult.Success>(DaysUntilTool(clock).execute(args("date" to "2026-12-25", "label" to "Christmas"))).message
        assertTrue(text.contains("17 days until Christmas"), text)
    }

    @Test
    fun timeToolWithZoneReportsThatZone() = runTest {
        val clock = Clock.fixed(Instant.parse("2026-12-08T04:00:00Z"), ZoneId.of("UTC"))
        val text = assertIs<ToolResult.Success>(TimeTool(clock).execute(args("zone" to "Asia/Tokyo"))).message
        assertTrue(text.contains("in Asia/Tokyo"), text)
        assertTrue(text.contains("1:00 PM"), text)
        assertIs<ToolResult.Failure>(TimeTool(clock).execute(args("zone" to "Atlantis/Nowhere")))
    }

    @Test
    fun calendarPhrasesRunTheCalendarTools() {
        assertEquals("list_calendar_events", tool("what is on my calendar today"))
        assertEquals(java.time.LocalDate.now().toString(), arg("what is on my calendar today", "date"))
        assertEquals("list_calendar_events", tool("what is on my calendar tomorrow"))
        assertEquals(java.time.LocalDate.now().plusDays(1).toString(), arg("what is on my calendar tomorrow", "date"))
        assertEquals("add_calendar_event", tool("add an event dentist appointment tomorrow at 9 am"))
        assertEquals("dentist appointment", arg("add an event dentist appointment tomorrow at 9 am", "title"))
        assertEquals("9", arg("add an event dentist appointment tomorrow at 9 am", "hour"))
        assertEquals("add_calendar_event", tool("add an event gym at 7 pm"))
        assertEquals("19", arg("add an event gym at 7 pm", "hour"))
        assertNull(tool("add an event"))
    }

    @Test
    fun calendarToolsListAddAndDelete() = runTest {
        val clock = Clock.fixed(Instant.parse("2026-12-08T04:00:00Z"), ZoneId.of("UTC"))
        val cal = FakeCalendar()
        val empty = assertIs<ToolResult.Success>(ListCalendarEventsTool(cal, clock).execute(args()))
        assertTrue(empty.message.contains("No events on"), empty.message)
        val added = assertIs<ToolResult.Success>(AddCalendarEventTool(cal, clock).execute(args("title" to "Dentist", "date" to "2026-12-09", "hour" to 9, "minute" to 30)))
        assertEquals("42", added.data["id"])
        val listed = assertIs<ToolResult.Success>(ListCalendarEventsTool(cal, clock).execute(args("date" to "2026-12-09")))
        assertTrue(listed.message.contains("09:30"), listed.message)
        assertTrue(listed.message.contains("Dentist"), listed.message)
        val wrong = assertIs<ToolResult.Failure>(DeleteCalendarEventTool(cal).execute(args("id" to 42, "title" to "Haircut")))
        assertTrue(wrong.error.message.contains("List the events first"), wrong.error.message)
        val deleted = assertIs<ToolResult.Success>(DeleteCalendarEventTool(cal).execute(args("id" to 42, "title" to "Dentist")))
        assertTrue(deleted.message.contains("Dentist"), deleted.message)
        assertIs<ToolResult.Failure>(AddCalendarEventTool(cal, clock).execute(args("title" to "Old", "date" to "2026-12-08", "hour" to 3)))
    }

    @Test
    fun replyAndMarkReadPhrasesRunTheirTools() {
        assertEquals("reply_notification", tool("reply to whatsapp saying hello there"))
        assertEquals("whatsapp", arg("reply to whatsapp saying hello there", "sender"))
        assertEquals("hello there", arg("reply to whatsapp saying hello there", "text"))
        assertEquals("mark_notifications_read", tool("mark whatsapp notifications as read"))
        assertEquals("whatsapp", arg("mark whatsapp notifications as read", "app"))
        assertNull(tool("reply to mom"))
    }

    @Test
    fun replyToolSendsAndGuardBlocksBanking() = runTest {
        val raw = FakeNotifications(
            listOf(
                NotificationInfo(app = "WhatsApp", title = "Mom", text = "hi", packageName = "com.whatsapp"),
                NotificationInfo(app = "PhonePe", title = "Bank alert", text = "sent", packageName = "com.phonepe.app"),
            ),
        )
        val guarded = GuardedNotifications(raw, ScreenGuard("com.jarvis.ai"))
        val ok = assertIs<ToolResult.Success>(ReplyNotificationTool(guarded).execute(args("sender" to "whatsapp", "text" to "on my way")))
        assertTrue(ok.message.contains("send the reply to whatsapp"), ok.message)
        assertEquals("com.whatsapp", raw.repliedTo)
        val blocked = assertIs<ToolResult.Failure>(ReplyNotificationTool(guarded).execute(args("sender" to "phonepe", "text" to "hi")))
        assertTrue(blocked.error.message.contains("cannot see a notification"), blocked.error.message)
        val marked = assertIs<ToolResult.Success>(MarkNotificationsReadTool(guarded).execute(args("app" to "whatsapp")))
        assertTrue(marked.message.contains("1 notification"), marked.message)
        assertEquals(setOf("com.whatsapp"), raw.marked)
    }

    @Test
    fun readClipboardToolReportsAndRefuses() = runTest {
        val settings = FakeSettings().apply { clipboard = "hello jarvis" }
        val ok = assertIs<ToolResult.Success>(ReadClipboardTool(settings).execute(args()))
        assertTrue(ok.message.contains("hello jarvis"), ok.message)
        val empty = assertIs<ToolResult.Failure>(ReadClipboardTool(FakeSettings()).execute(args()))
        assertTrue(empty.error.message.contains("empty"), empty.error.message)
    }

    // ---- unit converter --------------------------------------------------------------------------------------------------

    private fun converted(value: Double, from: String, to: String): String =
        assertIs<UnitConverter.Outcome.Done>(UnitConverter.convert(value, from, to), "$value $from to $to").text

    @Test
    fun unitsConvertCorrectly() {
        assertTrue(converted(5.0, "km", "miles").contains("3.10686"), converted(5.0, "km", "miles"))
        assertTrue(converted(100.0, "celsius", "fahrenheit").contains("212"))
        assertTrue(converted(32.0, "fahrenheit", "celsius").contains(" 0 "), converted(32.0, "fahrenheit", "celsius"))
        assertTrue(converted(1.0, "gigabyte", "megabytes").contains("1000"))
        assertTrue(converted(1.0, "kg", "pounds").contains("2.20462"))
    }

    @Test
    fun unitsOfDifferentKindsAreRefused() {
        assertIs<UnitConverter.Outcome.Refused>(UnitConverter.convert(5.0, "kilometres", "kilograms"))
        assertIs<UnitConverter.Outcome.Refused>(UnitConverter.convert(5.0, "banana", "miles"))
        assertNull(UnitConverter.resolve("people"))
    }

    // ---- phrases ---------------------------------------------------------------------------------------------------------

    private fun step(text: String) = (NativeCommands.match(text) as? NativeCommands.Match.Run)?.steps?.singleOrNull()
    private fun tool(text: String): String? = step(text)?.tool
    private fun arg(text: String, name: String): String? = step(text)?.parameters?.get(name)?.jsonPrimitive?.content

    @Test
    fun calculatorPhrasesRunTheCalculator() {
        for (t in listOf("what is 15 percent of 2400", "calculate 12 times 12", "what's 5 plus 7", "how much is 100 divided by 8", "15 percent of 2400", "2 plus 2", "what is the square root of 144")) {
            assertEquals("calculate", tool(t), t)
        }
        assertEquals("15 percent of 2400", arg("what is 15 percent of 2400", "expression"))
    }

    @Test
    fun plainNumbersAndQuestionsAreNotCalculations() {
        for (t in listOf("what is 2024", "what is the capital of france", "call 555-1234", "9876-5432", "what is 5", "what is love")) {
            assertTrue(tool(t) != "calculate", t)
        }
    }

    @Test
    fun conversionPhrasesRunTheConverter() {
        assertEquals("convert_units", tool("convert 5 km to miles"))
        assertEquals("convert_units", tool("how many miles is 5 kilometres"))
        assertEquals("convert_units", tool("what is 100 fahrenheit in celsius"))
        assertEquals("convert_units", tool("how many metres in a kilometre"))
        assertEquals("1", arg("how many metres in a kilometre", "value"))
        assertEquals("kilometre", arg("how many metres in a kilometre", "from"))
        assertEquals("metres", arg("how many metres in a kilometre", "to"))
        assertNull(tool("how many people in a car"))
        assertNull(tool("convert 5 apples to oranges"))
    }

    @Test
    fun coinDiceAndRandomNumberPhrases() {
        assertEquals("random_pick", tool("flip a coin"))
        assertEquals("random_pick", tool("heads or tails"))
        assertEquals("dice", arg("roll a dice", "kind"))
        assertEquals("20", arg("roll a 20 sided die", "sides"))
        assertEquals("number", arg("pick a random number between 5 and 50", "kind"))
        assertEquals("5", arg("pick a random number between 5 and 50", "low"))
        assertNull(tool("pick a random number between 50 and 5"))
    }

    @Test
    fun brightnessPhrases() {
        assertEquals("60", arg("set brightness to 60 percent", "percent"))
        assertEquals("60", arg("brightness 60", "percent"))
        assertEquals("100", arg("max brightness", "percent"))
        assertEquals("up", arg("increase brightness", "action"))
        assertEquals("up", arg("make the screen brighter", "action"))
        assertEquals("down", arg("dim the screen", "action"))
        assertEquals("down", arg("lower the brightness", "action"))
        assertNull(tool("set brightness to 300"))
        assertNull(tool("set brightness to 0"))
    }

    @Test
    fun ringerModePhrases() {
        assertEquals("silent", arg("put the phone on silent", "mode"))
        assertEquals("vibrate", arg("vibrate mode", "mode"))
        assertEquals("normal", arg("turn off silent mode", "mode"))
        assertEquals("silent", arg("mute the phone", "mode"))
        assertEquals("normal", arg("unmute my phone", "mode"))
    }

    @Test
    fun switchesAndSettingsOpenTheRightPage() {
        assertEquals("wifi", arg("turn on wifi", "page"))
        assertEquals("bluetooth", arg("turn off bluetooth", "page"))
        assertEquals("airplane_mode", arg("turn airplane mode on", "page"))
        assertEquals("wifi", arg("wi-fi settings", "page"))
        assertEquals("battery", arg("open battery settings", "page"))
        assertEquals("hotspot", arg("enable hotspot", "page"))
        assertEquals("location", arg("go to location settings", "page"))
    }

    @Test
    fun settingsPhrasesDoNotCatchOtherRequests() {
        assertNull(tool("turn off the screen"))
        assertTrue(tool("open whatsapp settings") != "open_settings")
        assertNull(tool("turn on the lights"))
        assertEquals("flashlight", tool("turn on the flashlight"))
        assertEquals("open_app", tool("open settings"))
    }

    @Test
    fun alarmDismissCountAppsMapsAccessAndClipboardPhrases() {
        assertEquals("dismiss_alarm", tool("stop the alarm"))
        assertEquals("dismiss_alarm", tool("cancel my alarm"))
        assertNull(tool("cancel all alarms"))
        assertEquals("count_apps", tool("how many apps do i have"))
        assertEquals("count_apps", tool("how many apps are installed on my phone"))
        assertEquals("open_maps", tool("navigate to the airport"))
        assertEquals("directions", arg("navigate to the airport", "mode"))
        assertEquals("airport", arg("navigate to the airport", "query"))
        assertEquals("search", arg("find petrol pump near me", "mode"))
        assertEquals("petrol pump near me", arg("find petrol pump near me", "query"))
        assertEquals("check_access", tool("which permissions are off"))
        assertEquals("check_access", tool("what can't you do"))
        assertEquals("copy_to_clipboard", tool("copy hello world to clipboard"))
        assertEquals("hello world", arg("copy hello world to clipboard", "text"))
        assertNull(tool("copy it to clipboard"))
    }

    @Test
    fun severalNewCommandsCanBeChainedInOneSentence() {
        val match = NativeCommands.match("set brightness to 30 percent and put the phone on vibrate")
        val steps = assertIs<NativeCommands.Match.Run>(match).steps
        assertEquals(listOf("set_brightness", "set_sound_mode"), steps.map { it.tool })
    }

    // ---- tools -----------------------------------------------------------------------------------------------------------

    private class FakeCalendar : CalendarPort {
        var events = mutableListOf<CalendarEventHit>()
        var nextId = 42L
        override fun listEvents(fromMs: Long, toMs: Long): CalendarListResult =
            CalendarListResult.Ok(events.filter { it.startMs in fromMs until toMs }.sortedBy { it.startMs })
        override fun addEvent(title: String, startMs: Long, endMs: Long, description: String?, location: String?, zoneId: String): CalendarAddResult {
            val id = nextId++
            events += CalendarEventHit(id, title, startMs, endMs, location, allDay = false)
            return CalendarAddResult.Added(id)
        }
        override fun eventTitle(id: Long): String? = events.firstOrNull { it.id == id }?.title
        override fun deleteEvent(id: Long): Boolean = events.removeAll { it.id == id }
    }

    private class FakeNotifications(var items: List<NotificationInfo>) : NotificationPort {
        override val enabled: Boolean get() = true
        var repliedTo: String? = null
        var marked: Set<String>? = null
        override suspend fun active(): List<NotificationInfo> = items
        override suspend fun clearAll(): ClearResult? = ClearResult(items.size, items.size)
        override suspend fun replyToPackage(packageName: String, senderFragment: String, text: String): NotificationReplyResult {
            repliedTo = packageName
            return NotificationReplyResult.Sent
        }
        override suspend fun markReadInPackages(packages: Set<String>): NotificationMarkResult {
            marked = packages
            return NotificationMarkResult.Done(packages.size)
        }
    }

    private class FakeSettings : PhoneSettingsPort {
        var brightness: Int? = 50
        var canWrite = true
        var canMute = true
        var reportedMode: SoundMode? = null
        var clipboard: String? = null
        var clipboardWorks = true
        val opened = mutableListOf<SettingsPage>()
        var dismiss: LaunchResult = LaunchResult.Launched
        var openResult: LaunchResult = LaunchResult.Launched
        var set: Int? = null

        override fun brightnessPercent() = brightness
        override fun setBrightnessPercent(percent: Int): BrightnessResult {
            if (!canWrite) return BrightnessResult.NeedsPermission
            val before = brightness
            brightness = percent
            set = percent
            return BrightnessResult.Changed(before, percent)
        }
        override fun setSoundMode(mode: SoundMode): SoundResult {
            if (mode == SoundMode.SILENT && !canMute) return SoundResult.NeedsPermission
            return SoundResult.Changed(reportedMode ?: mode)
        }
        override fun open(page: SettingsPage): LaunchResult {
            opened += page
            return openResult
        }
        override fun dismissAlarm(): LaunchResult = dismiss
        override fun copyToClipboard(text: String): Boolean {
            if (clipboardWorks) clipboard = text
            return clipboardWorks
        }
        override fun readClipboard(): String? = clipboard
    }

    private fun args(vararg pairs: Pair<String, Any>) = ToolArgs(mapOf(*pairs))

    @Test
    fun calculateToolAnswersAndRefuses() = runTest {
        val ok = assertIs<ToolResult.Success>(CalculateTool().execute(args("expression" to "15 percent of 2400")))
        assertTrue(ok.answer)
        assertTrue(ok.message.endsWith("is 360."), ok.message)
        val bad = assertIs<ToolResult.Failure>(CalculateTool().execute(args("expression" to "1 / 0")))
        assertTrue(bad.error.message.contains("zero"))
    }

    @Test
    fun convertToolAnswersAndRefuses() = runTest {
        val ok = assertIs<ToolResult.Success>(ConvertUnitsTool().execute(args("value" to "5", "from" to "km", "to" to "miles")))
        assertTrue(ok.message.contains("miles"))
        assertIs<ToolResult.Failure>(ConvertUnitsTool().execute(args("value" to "abc", "from" to "km", "to" to "miles")))
        assertIs<ToolResult.Failure>(ConvertUnitsTool().execute(args("value" to "NaN", "from" to "km", "to" to "miles")))
        assertIs<ToolResult.Failure>(ConvertUnitsTool().execute(args("value" to "5", "from" to "km", "to" to "kg")))
    }

    @Test
    fun randomToolStaysInsideItsRange() = runTest {
        val tool = RandomPickTool(Random(7))
        repeat(200) {
            val n = assertIs<ToolResult.Success>(tool.execute(args("kind" to "number", "low" to 3, "high" to 9))).data.getValue("result").toInt()
            assertTrue(n in 3..9)
            val d = assertIs<ToolResult.Success>(tool.execute(args("kind" to "dice"))).data.getValue("result").toInt()
            assertTrue(d in 1..6)
        }
        assertIs<ToolResult.Failure>(tool.execute(args("kind" to "number", "low" to 9, "high" to 3)))
        val coin = assertIs<ToolResult.Success>(tool.execute(args("kind" to "coin"))).data.getValue("result")
        assertTrue(coin == "heads" || coin == "tails")
    }

    @Test
    fun brightnessIsConfirmedFromAndroidOrSendsThePersonToTheSwitch() = runTest {
        val settings = FakeSettings()
        val tool = SetBrightnessTool(settings)
        val done = assertIs<ToolResult.Success>(tool.execute(args("action" to "set", "percent" to 80)))
        assertEquals(Verification.CONFIRMED, done.verification)
        assertTrue(done.message.contains("80"))

        assertIs<ToolResult.Success>(tool.execute(args("action" to "up")))
        assertEquals(100, settings.set)
        assertIs<ToolResult.Success>(tool.execute(args("action" to "down")))
        assertEquals(80, settings.set)

        assertIs<ToolResult.Failure>(tool.execute(args("action" to "set")))

        settings.canWrite = false
        val denied = assertIs<ToolResult.Failure>(tool.execute(args("action" to "set", "percent" to 10)))
        assertIs<ToolError.Unavailable>(denied.error)
        assertEquals(listOf(SettingsPage.WRITE_SETTINGS), settings.opened)
    }

    @Test
    fun soundModeIsOnlyClaimedWhenAndroidReportsIt() = runTest {
        val settings = FakeSettings()
        val tool = SetSoundModeTool(settings)
        assertEquals(Verification.CONFIRMED, assertIs<ToolResult.Success>(tool.execute(args("mode" to "vibrate"))).verification)

        settings.reportedMode = SoundMode.NORMAL
        assertIs<ToolResult.Failure>(tool.execute(args("mode" to "silent")))

        settings.reportedMode = null
        settings.canMute = false
        val denied = assertIs<ToolResult.Failure>(tool.execute(args("mode" to "silent")))
        assertTrue(denied.error.message.contains("Do not disturb"))
        assertEquals(listOf(SettingsPage.DO_NOT_DISTURB_ACCESS), settings.opened)
    }

    @Test
    fun settingsPagesAreHandedOffNeverClaimedAsChanged() = runTest {
        val settings = FakeSettings()
        val tool = OpenSettingsTool(settings)
        val done = assertIs<ToolResult.Success>(tool.execute(args("page" to "wifi")))
        assertEquals(Verification.HANDED_OFF, done.verification)
        assertTrue(done.message.contains("one tap for you"))
        assertEquals(listOf(SettingsPage.WIFI), settings.opened)

        settings.openResult = LaunchResult.NoHandler("settings")
        assertIs<ToolResult.Failure>(tool.execute(args("page" to "nfc")))
    }

    @Test
    fun dismissAlarmAndClipboardAreHonest() = runTest {
        val settings = FakeSettings()
        val dismissed = assertIs<ToolResult.Success>(DismissAlarmTool(settings).execute(args()))
        assertEquals(Verification.HANDED_OFF, dismissed.verification)
        settings.dismiss = LaunchResult.NoHandler("alarm")
        assertIs<ToolResult.Failure>(DismissAlarmTool(settings).execute(args()))

        val copy = CopyToClipboardTool(settings)
        assertEquals(Verification.HANDED_OFF, assertIs<ToolResult.Success>(copy.execute(args("text" to "hello"))).verification)
        assertEquals("hello", settings.clipboard)
        assertIs<ToolResult.Failure>(copy.execute(args("text" to "   ")))
        settings.clipboardWorks = false
        assertIs<ToolResult.Failure>(copy.execute(args("text" to "hello")))
    }

    @Test
    fun appCountComesFromTheLauncherList() = runTest {
        val launcher = object : AppLauncher {
            override suspend fun launchable() = List(42) { InstalledApp("App $it", "pkg.$it") }
            override fun launch(packageName: String): LaunchResult = LaunchResult.Launched
        }
        val result = assertIs<ToolResult.Success>(CountAppsTool(launcher).execute(args()))
        assertTrue(result.message.contains("42"))
        assertEquals(Verification.CONFIRMED, result.verification)
        val broken = object : AppLauncher {
            override suspend fun launchable(): List<InstalledApp> = throw IllegalStateException("no")
            override fun launch(packageName: String): LaunchResult = LaunchResult.Launched
        }
        assertIs<ToolResult.Failure>(CountAppsTool(broken).execute(args()))
    }

    @Test
    fun mapsOpensOnlyAGoogleMapsWebAddressAndEncodesTheWords() = runTest {
        val opened = mutableListOf<String>()
        val urls = object : UrlOpener {
            override fun open(url: String): LaunchResult {
                opened += url
                return LaunchResult.Launched
            }
        }
        val tool = OpenMapsTool(urls)
        assertIs<ToolResult.Success>(tool.execute(args("query" to "Delhi Airport & Metro", "mode" to "directions")))
        assertIs<ToolResult.Success>(tool.execute(args("query" to "petrol pump near me", "mode" to "search")))
        assertEquals("https://www.google.com/maps/dir/?api=1&destination=Delhi+Airport+%26+Metro", opened[0])
        assertEquals("https://www.google.com/maps/search/?api=1&query=petrol+pump+near+me", opened[1])
        assertTrue(opened.all { WebLinks.normalizeWebUrl(it) != null })
        assertIs<ToolResult.Failure>(tool.execute(args("query" to "  ", "mode" to "search")))
    }

    @Test
    fun accessCheckReportsOnlyWhatAndroidSays() = runTest {
        val reporter = object : AccessReporter {
            var lines = listOf(AccessLine("Notification access", false, "I cannot read your notifications"), AccessLine("Microphone", true, "I cannot hear you"))
            override fun report() = lines
        }
        val result = assertIs<ToolResult.Success>(CheckAccessTool(reporter).execute(args()))
        assertTrue(result.message.startsWith("1 of 2 accesses are off."), result.message)
        assertTrue(result.message.contains("Notification access"))
        assertTrue(result.answer)

        reporter.lines = listOf(AccessLine("Microphone", true, "x"))
        assertTrue(assertIs<ToolResult.Success>(CheckAccessTool(reporter).execute(args())).message.startsWith("Every access"))
        reporter.lines = emptyList()
        assertIs<ToolResult.Failure>(CheckAccessTool(reporter).execute(args()))
    }
}

class ContactNameFallbackTest {

    private class Book(private val people: List<com.jarvis.ai.ai.tools.ContactEntry>) : com.jarvis.ai.ai.tools.builtin.ContactsPort {
        val searches = mutableListOf<String>()
        override suspend fun search(query: String): com.jarvis.ai.ai.tools.builtin.ContactSearch {
            searches += query
            return com.jarvis.ai.ai.tools.builtin.ContactSearch.Found(people.filter { it.name.contains(query, ignoreCase = true) })
        }
    }

    private fun person(id: String, name: String) =
        com.jarvis.ai.ai.tools.ContactEntry(id, name, listOf(com.jarvis.ai.ai.tools.ContactNumber("+919876543210", "mobile")))


    @Test
    fun aNameThatIsNotSavedOffersWhatIsSavedButNeverPicksIt() = runTest {
        val book = Book(listOf(person("1", "Rohit Verma")))
        val outcome = com.jarvis.ai.ai.tools.builtin.ContactLookupForTest.resolve(book, "Rohit Kumar")
        assertTrue(outcome.startsWith("ASK:"), outcome)
        assertTrue(outcome.contains("Rohit Verma"))
    }

    @Test
    fun aSingleWordNameIsNotWidenedAndNothingMatchingStaysNoMatch() = runTest {
        val book = Book(listOf(person("1", "Rohit Verma")))
        assertTrue(com.jarvis.ai.ai.tools.builtin.ContactLookupForTest.resolve(book, "Zorblax").startsWith("STOP:"))
        assertTrue(com.jarvis.ai.ai.tools.builtin.ContactLookupForTest.resolve(book, "Zorblax Qux").startsWith("STOP:"))
        assertEquals(listOf("Zorblax"), book.searches.take(1))
    }

    @Test
    fun anExactNameStillResolvesDirectly() = runTest {
        val book = Book(listOf(person("1", "Rohit Verma")))
        assertTrue(com.jarvis.ai.ai.tools.builtin.ContactLookupForTest.resolve(book, "Rohit Verma").startsWith("FOUND:"))
    }
}

class PaymentModeTest {
    private fun tool(text: String): String? =
        ((com.jarvis.ai.ai.intent.NativeCommands.match(text) as? com.jarvis.ai.ai.intent.NativeCommands.Match.Run)?.steps?.singleOrNull())?.tool

    @kotlin.test.Test fun paymentModePhrasesMapToThePaymentModeTool() {
        for (phrase in listOf("payment mode", "pay mode", "turn on payment mode", "i am going to pay", "i want to make a payment", "turn off jarvis for payment")) {
            kotlin.test.assertEquals("payment_mode", tool(phrase), phrase)
        }
    }

    @kotlin.test.Test fun ordinarySentencesAboutPayingDoNotTriggerIt() {
        for (phrase in listOf("how do I pay my electricity bill", "pay rent reminder tomorrow", "open phonepe")) {
            kotlin.test.assertNotEquals("payment_mode", tool(phrase), phrase)
        }
    }

    @kotlin.test.Test fun theToolSaysWhatHappenedAndNeverClaimsMore() = kotlinx.coroutines.test.runTest {
        suspend fun run(r: com.jarvis.ai.ai.tools.builtin.PaymentModeResult): String {
            val port = object : com.jarvis.ai.ai.tools.builtin.PhoneSettingsPort {
                override fun brightnessPercent() = null
                override fun setBrightnessPercent(percent: Int) = com.jarvis.ai.ai.tools.builtin.BrightnessResult.Failed("n/a")
                override fun setSoundMode(mode: com.jarvis.ai.ai.tools.builtin.SoundMode) = throw IllegalStateException("no")
                override fun open(page: com.jarvis.ai.ai.tools.builtin.SettingsPage) = throw IllegalStateException("no")
                override fun dismissAlarm() = throw IllegalStateException("no")
                override fun copyToClipboard(text: String) = false
                override fun enterPaymentMode() = r
            }
            val result = com.jarvis.ai.ai.tools.builtin.PaymentModeTool(port).execute(com.jarvis.ai.ai.tools.ToolArgs(emptyMap()))
            return (result as com.jarvis.ai.ai.tools.ToolResult.Success).message
        }
        kotlin.test.assertTrue(run(com.jarvis.ai.ai.tools.builtin.PaymentModeResult(true, true, true)).contains("asked Android"))
        kotlin.test.assertTrue(run(com.jarvis.ai.ai.tools.builtin.PaymentModeResult(true, false, false)).contains("could not switch off"))
        kotlin.test.assertTrue(run(com.jarvis.ai.ai.tools.builtin.PaymentModeResult(false, false, true)).contains("already off"))
        kotlin.test.assertFalse(run(com.jarvis.ai.ai.tools.builtin.PaymentModeResult(true, true, true)).contains("is off"), "must not claim it is off")
    }
}
