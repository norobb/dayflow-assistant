package com.dayflow.app.integrations.widget

import com.dayflow.app.domain.model.DayflowEvent
import com.dayflow.app.domain.model.DayflowReminder
import com.dayflow.app.domain.model.DayflowTask
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class WidgetItemsTest {

    private val hour = 3_600_000L
    private val day = 24 * hour
    private val now = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 23, 12, 0) }.timeInMillis

    private fun event(title: String, start: Long?, time: String = "10:00") =
        DayflowEvent(title = title, time = time, startMillis = start)
    private fun task(title: String, due: Long? = null, done: Boolean = false, created: Long = 0) =
        DayflowTask(title = title, dueMillis = due, completed = done, createdAt = created)
    private fun reminder(title: String, at: Long) =
        DayflowReminder(title = title, timeLabel = "", scheduledTimeMillis = at)

    private fun titles(
        events: List<DayflowEvent> = emptyList(),
        tasks: List<DayflowTask> = emptyList(),
        reminders: List<DayflowReminder> = emptyList()
    ) = WidgetItems.upcoming(events, tasks, reminders, now).map { it.title }

    @Test
    fun emptyInput() = assertEquals(emptyList<String>(), titles())

    @Test
    fun sortsMixedKindsAndKeepsThree() = assertEquals(
        listOf("task", "reminder", "event"),
        titles(listOf(event("event", now + 3 * hour)), listOf(task("task", now + hour), task("undated")), listOf(reminder("reminder", now + 2 * hour)))
    )

    @Test
    fun timedEventsStayOneHourAndEndAfterSevenDays() = assertEquals(
        listOf("running"),
        titles(listOf(event("running", now - hour + 1), event("over", now - hour - 1), event("far", now + 7 * day + 1)))
    )

    @Test
    fun allDayEventStaysForTheWholeDay() = assertEquals(
        listOf("today"),
        titles(listOf(event("today", now - 3 * hour, ""), event("yesterday", now - day, "")))
    )

    @Test
    fun calendarAllDayKeepsItsDateWestOfUtc() {
        val previous = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        try {
            val utcMidnight = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
                .apply { clear(); set(2026, Calendar.DECEMBER, 23) }.timeInMillis
            val local = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 23, 12, 0) }.timeInMillis
            val items = WidgetItems.upcoming(
                listOf(event("holiday", utcMidnight, "").copy(external = true)), emptyList(), emptyList(), local
            )
            assertEquals(listOf("holiday"), items.map { it.title })
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    @Test
    fun overdueFirstUndatedLastCompletedAndFarHidden() = assertEquals(
        listOf("overdue", "undated event", "new"),
        titles(
            listOf(event("undated event", null)),
            listOf(
                task("old", created = 1), task("new", created = 2), task("overdue", now - 30 * day),
                task("done", now, done = true), task("far", now + 8 * day)
            )
        )
    )

    @Test
    fun pastRemindersAreHidden() = assertEquals(emptyList<String>(), titles(reminders = listOf(reminder("past", now - 1))))

    @Test
    fun autoReminderOfAnEventIsDropped() = assertEquals(
        listOf("Dentist"),
        titles(listOf(event("Dentist", now + 2 * hour)), reminders = listOf(reminder("dentist ", now + hour)))
    )

    @Test
    fun taskWithSameTitleAsReminderIsDropped() = assertEquals(
        listOf("Call mum"),
        titles(tasks = listOf(task("Call mum")), reminders = listOf(reminder("Call mum", now + hour)))
    )
}
