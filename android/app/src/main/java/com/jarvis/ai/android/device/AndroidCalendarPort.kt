package com.jarvis.ai.android.device

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import com.jarvis.ai.ai.tools.builtin.CalendarAddResult
import com.jarvis.ai.ai.tools.builtin.CalendarEventHit
import com.jarvis.ai.ai.tools.builtin.CalendarListResult
import com.jarvis.ai.ai.tools.builtin.CalendarPort

/**
 * The phone's calendar through CalendarContract. Reads use Instances, so recurring events appear
 * at each occurrence. Writes go to the primary visible calendar. Every failure is reported in the
 * result instead of thrown, except that a missing calendar permission says so in plain words.
 */
class AndroidCalendarPort(context: Context) : CalendarPort {

    private val appContext = context.applicationContext

    override fun listEvents(fromMs: Long, toMs: Long): CalendarListResult {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(fromMs.toString())
            .appendPath(toMs.toString())
            .build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.ALL_DAY,
        )
        return try {
            val events = mutableListOf<CalendarEventHit>()
            appContext.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    events += CalendarEventHit(
                        id = cursor.getLong(0),
                        title = cursor.getString(1).orEmpty(),
                        startMs = cursor.getLong(2),
                        endMs = cursor.getLong(3),
                        location = cursor.getString(4)?.takeIf { it.isNotBlank() },
                        allDay = cursor.getInt(5) != 0,
                    )
                }
            }
            CalendarListResult.Ok(events)
        } catch (e: SecurityException) {
            CalendarListResult.Failed("Calendar access is off. Turn on Calendar in Prefs > Access.")
        } catch (e: RuntimeException) {
            CalendarListResult.Failed("Android could not read the calendar (${e.javaClass.simpleName}).")
        }
    }

    override fun addEvent(
        title: String,
        startMs: Long,
        endMs: Long,
        description: String?,
        location: String?,
        zoneId: String,
    ): CalendarAddResult {
        val calendarId = writableCalendarId()
            ?: return CalendarAddResult.Failed("No visible calendar was found on this phone.")
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DTSTART, startMs)
            put(CalendarContract.Events.DTEND, endMs)
            put(CalendarContract.Events.EVENT_TIMEZONE, zoneId)
            put(CalendarContract.Events.ALL_DAY, 0)
            description?.let { put(CalendarContract.Events.DESCRIPTION, it) }
            location?.let { put(CalendarContract.Events.EVENT_LOCATION, it) }
        }
        return try {
            val uri = appContext.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            val id = uri?.lastPathSegment?.toLongOrNull()
            if (id != null) CalendarAddResult.Added(id) else CalendarAddResult.Failed("Android did not add the event.")
        } catch (e: SecurityException) {
            CalendarAddResult.Failed("Calendar access is off. Turn on Calendar in Prefs > Access.")
        } catch (e: RuntimeException) {
            CalendarAddResult.Failed("Android could not add the event (${e.javaClass.simpleName}).")
        }
    }

    override fun eventTitle(id: Long): String? = try {
        appContext.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            arrayOf(CalendarContract.Events.TITLE),
            "${CalendarContract.Events._ID} = ?",
            arrayOf(id.toString()),
            null,
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    } catch (e: RuntimeException) {
        null
    }

    override fun deleteEvent(id: Long): Boolean = try {
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)
        appContext.contentResolver.delete(uri, null, null) > 0
    } catch (e: RuntimeException) {
        false
    }

    private fun writableCalendarId(): Long? = try {
        appContext.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.VISIBLE} = 1",
            null,
            "${CalendarContract.Calendars.IS_PRIMARY} DESC",
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
    } catch (e: RuntimeException) {
        null
    }
}
