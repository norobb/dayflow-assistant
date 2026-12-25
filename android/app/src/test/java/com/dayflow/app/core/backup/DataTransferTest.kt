package com.dayflow.app.core.backup

import com.dayflow.app.data.local.ContextEntryEntity
import com.dayflow.app.data.local.EventEntity
import com.dayflow.app.data.local.ReminderEntity
import com.dayflow.app.data.local.TaskEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DataTransferTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun at(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, berlin).toInstant().toEpochMilli()

    private val sample = BackupData(
        events = listOf(
            EventEntity("e1", "17:30", "Zahnarzt; Dr. Müller, \\ 🦷 " + "ü".repeat(80), "Hauptstr. 5", "morgen", "voice", 1L, at(2027, 1, 5, 17, 30), 42L),
            EventEntity("e2", "", "Ohne Start", null, "irgendwann", "message", 2L)
        ),
        tasks = listOf(
            TaskEntity("t1", "Unterlagen", true, "Freitag", "pdf", 3L, at(2027, 1, 8), completedAt = 10L, postponedAt = 9L, postponeCount = 2),
            TaskEntity("t2", "Archiviert", true, null, "pdf", 3L, completedAt = 11L, archived = true)
        ),
        reminders = listOf(ReminderEntity("r1", "Anrufen", "morgen 9:00", at(2027, 1, 6, 9), "custom", false, 4L, completedAt = 12L)),
        context = listOf(ContextEntryEntity("c1", "routine", "Sport", "", "1,3", "18:00", 2, 5L))
    )

    private fun reason(text: String) = try {
        DataTransfer.parse(text, berlin); null
    } catch (e: BackupException) {
        e.reason
    }

    @Test
    fun jsonRoundTripDropsOnlyTheCalendarId() {
        val parsed = DataTransfer.parse(DataTransfer.toJson(sample), berlin)
        assertEquals(sample.copy(events = sample.events.map { it.copy(calendarEventId = null) }), parsed.data)
        assertEquals(0, parsed.skipped)
    }

    @Test
    fun foreignCalendarIdIsIgnoredAndBadEntriesAreCounted() {
        val parsed = DataTransfer.parse(
            """{"format":"dayflow-backup","version":1,"events":[{"id":"a","title":"x","calendarEventId":7},{"id":"b"},5],
               "context":[{"id":"c","kind":"routine","term":"t","weekdays":"0,2,9"}]}""", berlin
        )
        assertNull(parsed.data.events.single().calendarEventId)
        assertEquals("2", parsed.data.context.single().weekdays)
        assertEquals(2, parsed.skipped)
    }

    @Test
    fun brokenNewerOrForeignFilesAreRejected() {
        assertEquals(BackupException.Reason.UNREADABLE, reason("{\"format\":"))
        assertEquals(BackupException.Reason.UNREADABLE, reason("{\"a\":1}"))
        assertEquals(BackupException.Reason.UNREADABLE, reason("hello"))
        assertEquals(BackupException.Reason.UNREADABLE, reason("BEGIN:VCALENDAR\nBEGIN:VEVENT\nSUMMARY:cut"))
        assertEquals(BackupException.Reason.NEWER_VERSION, reason("{\"format\":\"dayflow-backup\",\"version\":2}"))
    }

    @Test
    fun secondImportAddsNothing() {
        assertEquals(sample, DataTransfer.newEntries(BackupData(), sample))
        assertEquals(0, DataTransfer.newEntries(sample, sample).size)
        val sameTerm = BackupData(context = listOf(sample.context[0].copy(id = "other", term = "SPORT")))
        assertEquals(0, DataTransfer.newEntries(sample, sameTerm).size)
    }

    @Test
    fun icsRoundTripKeepsIdsTitlesAndTimes() {
        val (ics, withoutStart) = DataTransfer.toIcs(sample)
        assertEquals(1, withoutStart)
        assertTrue(ics.split("\r\n").all { it.toByteArray().size <= 75 })
        val data = DataTransfer.parse(ics, berlin).data
        val event = data.events.single()
        assertEquals("e1", event.id)
        assertEquals(sample.events[0].title, event.title)
        assertEquals("17:30", event.time)
        assertEquals("2027-01-05", event.dateLabel)
        assertEquals(sample.events[0].startMillis, event.startMillis)
        assertTrue(data.tasks.single().completed)
        assertEquals(sample.reminders[0].scheduledTimeMillis, data.reminders.single().scheduledTimeMillis)
        assertEquals("r1", data.reminders.single().id)
    }

    @Test
    fun foreignIcsWithZoneAllDayRecurrenceAndAlarm() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VTIMEZONE
            BEGIN:STANDARD
            DTSTART:19701025T030000
            END:STANDARD
            END:VTIMEZONE
            BEGIN:VEVENT
            SUMMARY;LANGUAGE="en:US":New York
              call\, weekly
            DTSTART;TZID=America/New_York:20270105T090000
            RRULE:FREQ=WEEKLY
            BEGIN:VALARM
            SUMMARY:alarm text
            END:VALARM
            END:VEVENT
            BEGIN:VEVENT
            UID:day
            SUMMARY:Holiday
            DTSTART;VALUE=DATE:20270106
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:Gone
            STATUS:CANCELLED
            DTSTART:20270107T090000Z
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val parsed = DataTransfer.parse(ics, berlin)
        val (call, holiday) = parsed.data.events
        assertEquals("New York call, weekly", call.title)
        assertEquals(at(2027, 1, 5, 15), call.startMillis)
        assertEquals("", holiday.time)
        assertEquals(at(2027, 1, 6), holiday.startMillis)
        assertEquals(1, parsed.recurring)
        assertEquals(1, parsed.skipped)
        // No UID: the generated id is stable, so a second import finds it.
        assertEquals(call.id, DataTransfer.parse(ics, berlin).data.events[0].id)
    }

    @Test
    fun ownLargeBackupCanBeReadAgain() {
        val data = BackupData(tasks = (1..5001).map { TaskEntity("t$it", "Task $it", true, null, "custom", 1L) })
        val json = DataTransfer.toJson(data)
        assertTrue(json.toByteArray().size <= DataTransfer.MAX_BYTES)
        assertEquals(5001, DataTransfer.parse(json, berlin).data.tasks.size)
    }

    @Test
    fun longUidsWithTheSameStartStayDistinct() {
        val entry = { uid: String -> "BEGIN:VTODO\nUID:$uid\nSUMMARY:x\nEND:VTODO\n" }
        val ics = "BEGIN:VCALENDAR\n" + entry("a".repeat(200) + "1") + entry("a".repeat(200) + "2") + "END:VCALENDAR"
        val first = DataTransfer.parse(ics, berlin).data
        assertEquals(2, DataTransfer.newEntries(BackupData(), first).tasks.size)
        assertEquals(0, DataTransfer.newEntries(first, DataTransfer.parse(ics, berlin).data).size)
    }
}
