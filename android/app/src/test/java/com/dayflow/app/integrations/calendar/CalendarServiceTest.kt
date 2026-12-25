package com.dayflow.app.integrations.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.dayflow.app.core.util.WeeklyReview
import com.dayflow.app.domain.model.DayflowEvent
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

class CalendarServiceTest {

    @Test
    fun allDayEventsKeepTheirDateInEveryZone() {
        fun millis(text: String, zone: ZoneId) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
        val begin = millis("2026-12-28T00:00", ZoneOffset.UTC)
        val previous = TimeZone.getDefault()
        try {
            for (zone in listOf("America/New_York", "Asia/Tokyo")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                val start = CalendarService.localStart(begin, true)
                assertEquals(zone, millis("2026-12-28T00:00", ZoneId.of(zone)), start)
                // Monday of next week must show up in the review.
                val event = DayflowEvent(title = "holiday", time = "", startMillis = start, external = true)
                val review = WeeklyReview.build(
                    emptyList(), emptyList(), listOf(event), millis("2026-12-23T12:00", ZoneId.of(zone)), ZoneId.of(zone)
                )
                assertEquals(zone, listOf("holiday"), review.nextEvents.map { it.title })
                assertEquals(begin, CalendarService.localStart(begin, false))
            }
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    @Test
    fun testSanitizeFieldStripsControlCharacters() {
        val raw = "Meeting\u0000 with\u0007 Team"
        val clean = CalendarService.sanitizeField(raw)
        assertEquals("Meeting with Team", clean)
    }

    @Test
    fun testSanitizeFieldTruncatesLongInput() {
        val longString = "A".repeat(1000)
        val clean = CalendarService.sanitizeField(longString, maxLength = 500)
        assertEquals(500, clean?.length)
        assertEquals("A".repeat(500), clean)
    }

    @Test
    fun testSanitizeFieldHandlesNullAndBlank() {
        assertNull(CalendarService.sanitizeField(null))
        assertNull(CalendarService.sanitizeField(""))
        assertNull(CalendarService.sanitizeField("   "))
        assertNull(CalendarService.sanitizeField("\u0000\u0007"))
    }

    @Test
    fun testSanitizeFieldPreservesValidInput() {
        val valid = "Doctor Appointment at 14:30"
        assertEquals(valid, CalendarService.sanitizeField(valid))
    }
}
