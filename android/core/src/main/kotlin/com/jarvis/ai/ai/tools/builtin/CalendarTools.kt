package com.jarvis.ai.ai.tools.builtin

import com.jarvis.ai.ai.tools.AlarmTime
import com.jarvis.ai.ai.tools.ParamSpec
import com.jarvis.ai.ai.tools.ParamType
import com.jarvis.ai.ai.tools.Tool
import com.jarvis.ai.ai.tools.ToolArgs
import com.jarvis.ai.ai.tools.ToolError
import com.jarvis.ai.ai.tools.ToolResult
import com.jarvis.ai.ai.tools.ToolSpec
import com.jarvis.ai.ai.tools.Verification
import com.jarvis.ai.core.security.Risk
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One calendar event as the tools report it. Times are epoch milliseconds. */
data class CalendarEventHit(
    val id: Long,
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val location: String?,
    val allDay: Boolean,
)

sealed interface CalendarListResult {
    data class Ok(val events: List<CalendarEventHit>) : CalendarListResult
    data class Failed(val reason: String) : CalendarListResult
}

sealed interface CalendarAddResult {
    data class Added(val id: Long) : CalendarAddResult
    data class Failed(val reason: String) : CalendarAddResult
}

/** The phone's calendar (CalendarContract). Implemented in `:app`; absent there, the calendar tools are not offered. */
interface CalendarPort {
    fun listEvents(fromMs: Long, toMs: Long): CalendarListResult

    fun addEvent(title: String, startMs: Long, endMs: Long, description: String?, location: String?, zoneId: String): CalendarAddResult

    /** The current title of event [id], or null when there is no such event. */
    fun eventTitle(id: Long): String?

    fun deleteEvent(id: Long): Boolean
}

private val CAL_DATE_FORMAT = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)
private val CAL_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

class ListCalendarEventsTool(private val calendar: CalendarPort, private val clock: Clock) : Tool {
    override val spec = ToolSpec(
        name = "list_calendar_events",
        description = "List the person's calendar events for a day (default today) or the next few days. Use it for \"what is on my calendar today/tomorrow\".",
        params = listOf(
            ParamSpec("date", ParamType.STRING, "Optional first day, YYYY-MM-DD; default today", required = false, maxLength = 10),
            ParamSpec("days", ParamType.INT, "How many days to list, 1 to 7", required = false, min = 1, max = 7),
        ),
        risk = Risk.LOW,
        timeoutMs = 8_000L,
        resultFormat = "CONFIRMED: the events Android reports, in time order.",
    )

    override fun describe(args: ToolArgs): String = "Read the calendar"

    override suspend fun execute(args: ToolArgs): ToolResult {
        val zone = clock.zone
        val base = args.stringOrNull("date")?.let { raw ->
            AlarmTime.parseDate(raw) ?: return ToolResult.Failure(ToolError.InvalidArguments("date must look like 2026-12-25"))
        } ?: LocalDate.now(clock)
        val days = (args.intOrNull("days") ?: 1).coerceIn(1, 7)
        val from = base.atStartOfDay(zone)
        val to = from.plusDays(days.toLong())
        return when (val result = calendar.listEvents(from.toInstant().toEpochMilli(), to.toInstant().toEpochMilli())) {
            is CalendarListResult.Failed -> ToolResult.Failure(ToolError.Failed(result.reason))
            is CalendarListResult.Ok -> {
                if (result.events.isEmpty()) {
                    val text = if (days == 1) {
                        "No events on ${base.format(CAL_DATE_FORMAT)}."
                    } else {
                        "No events between ${base.format(CAL_DATE_FORMAT)} and ${to.toLocalDate().minusDays(1).format(CAL_DATE_FORMAT)}."
                    }
                    ToolResult.Success(text, Verification.CONFIRMED, mapOf("count" to "0"), answer = true)
                } else {
                    val lines = result.events.map { hit ->
                        val start = Instant.ofEpochMilli(hit.startMs).atZone(zone)
                        val end = Instant.ofEpochMilli(hit.endMs).atZone(zone)
                        val where = hit.location?.takeIf { it.isNotBlank() }?.let { " at $it" }.orEmpty()
                        if (hit.allDay) {
                            "All day: ${hit.title}$where"
                        } else {
                            "${start.format(CAL_TIME_FORMAT)}-${end.format(CAL_TIME_FORMAT)} ${hit.title}$where"
                        }
                    }
                    val header = if (days == 1) {
                        "Events on ${base.format(CAL_DATE_FORMAT)}:"
                    } else {
                        "Events ${base.format(CAL_DATE_FORMAT)} to ${to.toLocalDate().minusDays(1).format(CAL_DATE_FORMAT)}:"
                    }
                    ToolResult.Success(
                        header + "\n" + lines.joinToString("\n"),
                        Verification.CONFIRMED,
                        mapOf(
                            "count" to result.events.size.toString(),
                            "event_ids" to result.events.joinToString(",") { it.id.toString() },
                        ),
                        answer = true,
                    )
                }
            }
        }
    }
}

class AddCalendarEventTool(private val calendar: CalendarPort, private val clock: Clock) : Tool {
    override val spec = ToolSpec(
        name = "add_calendar_event",
        description = "Add an event to the person's calendar at a date and clock time.",
        params = listOf(
            ParamSpec("title", ParamType.STRING, "The event title", maxLength = 120),
            ParamSpec("date", ParamType.STRING, "The date, YYYY-MM-DD", maxLength = 10),
            ParamSpec("hour", ParamType.INT, "Start hour in 24-hour time", min = 0, max = 23),
            ParamSpec("minute", ParamType.INT, "Start minute", required = false, min = 0, max = 59),
            ParamSpec("duration_minutes", ParamType.INT, "How long it lasts, 1 to 1440 minutes; default 60", required = false, min = 1, max = 1440),
            ParamSpec("location", ParamType.STRING, "Optional place", required = false, maxLength = 120),
            ParamSpec("description", ParamType.STRING, "Optional notes", required = false, maxLength = 500),
        ),
        risk = Risk.MEDIUM,
        timeoutMs = 8_000L,
        resultFormat = "CONFIRMED after Android accepts the event.",
    )

    override fun describe(args: ToolArgs): String =
        "Add the event \"${args.string("title").take(60)}\" on ${args.string("date")} at %02d:%02d".format(
            Locale.ROOT,
            args.int("hour"),
            args.intOrNull("minute") ?: 0,
        )

    override suspend fun execute(args: ToolArgs): ToolResult {
        val date = AlarmTime.parseDate(args.string("date"))
            ?: return ToolResult.Failure(ToolError.InvalidArguments("date must look like 2026-12-25"))
        val start = date.atTime(args.int("hour"), args.intOrNull("minute") ?: 0).atZone(clock.zone)
        val now = java.time.ZonedDateTime.now(clock)
        if (!start.isAfter(now)) {
            return ToolResult.Failure(ToolError.InvalidArguments("That time is already past. Give a future date and time."))
        }
        val duration = (args.intOrNull("duration_minutes") ?: 60).coerceIn(1, 1440)
        val end = start.plusMinutes(duration.toLong())
        return when (val result = calendar.addEvent(
            title = args.string("title").trim(),
            startMs = start.toInstant().toEpochMilli(),
            endMs = end.toInstant().toEpochMilli(),
            description = args.stringOrNull("description")?.trim()?.takeIf { it.isNotEmpty() },
            location = args.stringOrNull("location")?.trim()?.takeIf { it.isNotEmpty() },
            zoneId = clock.zone.id,
        )) {
            is CalendarAddResult.Added -> ToolResult.Success(
                "Added \"${args.string("title").trim()}\" on ${start.format(CAL_DATE_FORMAT)} at ${start.format(CAL_TIME_FORMAT)}.",
                Verification.CONFIRMED,
                mapOf("id" to result.id.toString()),
            )
            is CalendarAddResult.Failed -> ToolResult.Failure(ToolError.Failed(result.reason))
        }
    }
}

class DeleteCalendarEventTool(private val calendar: CalendarPort) : Tool {
    override val spec = ToolSpec(
        name = "delete_calendar_event",
        description = "Delete a calendar event by its id (from list_calendar_events). Give the title as shown there as a safety check.",
        params = listOf(
            ParamSpec("id", ParamType.INT, "The event id from list_calendar_events", min = 1),
            ParamSpec("title", ParamType.STRING, "The event title as listed, to check this is the right event", required = false, maxLength = 120),
        ),
        risk = Risk.HIGH,
        timeoutMs = 8_000L,
        resultFormat = "CONFIRMED after Android deletes the event.",
    )

    override fun describe(args: ToolArgs): String {
        val title = args.stringOrNull("title")?.trim()?.takeIf { it.isNotEmpty() }
        return if (title != null) "Delete the event \"$title\"" else "Delete calendar event ${args.int("id")}"
    }

    override suspend fun execute(args: ToolArgs): ToolResult {
        val id = args.int("id").toLong()
        val actual = calendar.eventTitle(id)
        val expected = args.stringOrNull("title")?.trim()?.takeIf { it.isNotEmpty() }
        if (expected != null && actual != null && !actual.equals(expected, ignoreCase = true)) {
            return ToolResult.Failure(
                ToolError.InvalidArguments("Event $id is now \"$actual\", not \"$expected\". List the events first."),
            )
        }
        if (!calendar.deleteEvent(id)) {
            return ToolResult.Failure(ToolError.Failed("Android did not delete that event (it may already be gone, or calendar writing is off)."))
        }
        val shown = actual ?: expected ?: id.toString()
        return ToolResult.Success("Deleted the event \"$shown\".", Verification.CONFIRMED)
    }
}
