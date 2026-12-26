package com.dayflow.app.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class DateResolverTest {
    // Friday 2026-11-20
    private val today = LocalDate.of(2026, 11, 20)

    private fun d(text: String) = DateResolver.findDate(text, today)?.date

    @Test fun relativeWords() {
        assertEquals(today.plusDays(1), d("pick me up tomorrow at 17:30"))
        assertEquals(today.plusDays(1), d("Kannst du mich morgen abholen?"))
        assertEquals(today.plusDays(2), d("übermorgen um 9"))
        assertEquals(today.plusDays(1), d("¿Me recoges mañana a las 5?"))
        assertEquals(today, d("Heute Abend Kino"))
    }

    @Test fun morningIsNotTomorrow() {
        assertNull(d("Guten Morgen zusammen"))
        assertNull(d("por la mañana"))
    }

    @Test fun weekdays() {
        assertEquals(LocalDate.of(2026, 11, 23), d("Remind me next Monday to submit my presentation"))
        assertEquals(LocalDate.of(2026, 11, 23), d("nächsten Montag"))
        assertEquals(LocalDate.of(2026, 11, 24), d("Tuesday • 14:30"))
        assertEquals(LocalDate.of(2026, 11, 20), d("am Freitag"))
        assertEquals(LocalDate.of(2026, 11, 25), d("el miércoles"))
    }

    @Test fun absoluteDates() {
        assertEquals(LocalDate.of(2027, 6, 12), d("June 12–15"))
        assertEquals(LocalDate.of(2027, 6, 12), d("12. Juni"))
        assertEquals(LocalDate.of(2027, 6, 12), d("12 de junio"))
        assertEquals(LocalDate.of(2026, 12, 3), d("am 03.12. um 10 Uhr"))
        assertEquals(LocalDate.of(2027, 1, 5), d("Termin 05.01.2027"))
        assertEquals(LocalDate.of(2026, 12, 24), d("2026-12-24"))
        assertEquals(today.plusDays(3), d("in 3 Tagen"))
    }

    @Test fun times() {
        assertEquals(LocalTime.of(17, 30), DateResolver.findTime("tomorrow at 17:30")?.time)
        assertEquals(LocalTime.of(17, 0), DateResolver.findTime("at 5 pm")?.time)
        assertEquals(LocalTime.of(9, 0), DateResolver.findTime("um 9 Uhr")?.time)
        assertEquals(LocalTime.of(17, 0), DateResolver.findTime("a las 17")?.time)
        assertEquals(LocalTime.of(8, 15), DateResolver.findTime("Abflug 08.15")?.time)
        // A date must not be read as a time.
        val text = "am 03.12. um 10 Uhr"
        val date = DateResolver.findDate(text, today)
        assertEquals(LocalTime.of(10, 0), DateResolver.findTime(text, date?.range)?.time)
    }

    @Test fun weeklySeriesInThreeLanguages() {
        fun days(text: String) = DateResolver.findWeekdays(text)?.days
        assertEquals(setOf(2, 4), days("Training jeden Dienstag und Donnerstag 18 Uhr"))
        assertEquals(setOf(2), days("dienstags 18:00 Training"))
        assertEquals(setOf(1, 3, 5), days("jeden Montag, Mittwoch und Freitag"))
        assertEquals(setOf(1), days("every Monday at 9:00"))
        assertEquals(setOf(1), days("Standup on Mondays at 9:00"))
        assertEquals(setOf(2), days("todos los martes a las 18"))
        assertEquals(setOf(2, 4), days("los martes y jueves 18:00"))
        assertEquals((1..7).toSet(), days("täglich 8 Uhr"))
        assertEquals((1..7).toSet(), days("jeden Tag um 8"))
        assertEquals((1..7).toSet(), days("every day at 8 am"))
        assertEquals((1..5).toSet(), days("werktags 7:30"))
        assertEquals((1..5).toSet(), days("every weekday at 7:30"))
    }

    @Test fun notAWeeklySeries() {
        listOf(
            "jeden zweiten Dienstag 18 Uhr",
            "every other Tuesday at 18:00",
            "jeden ersten Montag im Monat",
            "next Monday at 9:00",
            "on Monday at 9:00",
            "jeden Dienstag ab 12.01. um 18 Uhr",
            "every Monday until June",
            "dienstags bis 30.06.2027",
            "täglich ab morgen 8 Uhr",
            "every Monday to Friday at 9",
            "montags bis freitags 9 Uhr",
            "dienstags alle zwei Wochen",
            "täglich außer sonntags",
            "Dienstag 18 Uhr"
        ).forEach { assertNull(it, DateResolver.findWeekdays(it)) }
    }

    @Test fun seriesPhraseIsReadBack() {
        for (mask in 1 until 128) {
            val days = (1..7).filter { mask and (1 shl (it - 1)) != 0 }.toSet()
            listOf("de", "en", "es").forEach {
                val phrase = DateResolver.seriesPhrase(days, it)
                assertEquals(phrase, days, DateResolver.findWeekdays("$phrase 18:00")?.days)
            }
        }
    }

    @Test fun nextOccurrenceIsInTheFuture() {
        val zone = java.time.ZoneId.of("Europe/Berlin")
        fun at(d: Int, h: Int) = java.time.LocalDateTime.of(2027, 3, d, h, 0).atZone(zone).toInstant().toEpochMilli()
        val six = java.time.LocalTime.of(18, 0)
        // 2027-03-09 is a Tuesday.
        assertEquals(at(9, 18), DateResolver.nextOccurrence(setOf(2), six, at(9, 17), zone))
        assertEquals(at(16, 18), DateResolver.nextOccurrence(setOf(2), six, at(9, 18), zone))
    }

    @Test fun storedLabelsAreShownRelativeToToday() {
        val saved = LocalDate.of(2026, 12, 25)
        val due = DateResolver.toMillis(saved.plusDays(1), LocalTime.of(17, 30))
        fun on(day: LocalDate, stored: String?) =
            DateResolver.currentLabel(due, stored, "en", DateResolver.toMillis(day, LocalTime.of(12, 0)))
        assertEquals("Tomorrow · 17:30", on(saved, "Tomorrow · 17:30"))
        assertEquals("Today · 17:30", on(saved.plusDays(1), "Tomorrow · 17:30"))
        assertEquals("Today", on(saved.plusDays(1), "Tomorrow"))
        assertEquals("a dotted date is not a time", "Today", on(saved.plusDays(1), "26.12."))
        assertEquals("Dec 26, 2026 · 17:30", on(saved.plusDays(3), "Tomorrow · 17:30"))
        assertEquals("someday", DateResolver.currentLabel(null, "someday", "en"))
        assertEquals(null, DateResolver.currentLabel(null, "", "en"))
    }

    @Test fun notificationLabelDropsTheDay() {
        assertEquals("15:00 (−30 min)", DateResolver.withoutDay("Tomorrow · 15:00 (−30 min)"))
        assertEquals("09:00", DateResolver.withoutDay("6.11. · 09:00"))
        assertEquals("", DateResolver.withoutDay("Monday"))
    }
}
