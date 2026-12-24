package com.dayflow.app.core.util

import com.dayflow.app.domain.model.DayflowEvent
import com.dayflow.app.domain.model.DayflowReminder
import com.dayflow.app.domain.model.DayflowTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class WeeklyReviewTest {

    private val zone = ZoneId.of("Europe/Berlin")

    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private fun date(text: String) = LocalDate.parse(text)

    /** Wednesday of the week 21.12.–27.12.2026. */
    private val now = at("2026-12-23T12:00")

    private fun task(
        id: String, created: String = "2026-12-14T10:00", due: String? = null, doneAt: String? = null,
        movedAt: String? = null, moves: Int = 0, completed: Boolean = doneAt != null, archived: Boolean = false
    ) = DayflowTask(
        id = id, title = id, createdAt = at(created), dueMillis = due?.let(::at), completed = completed,
        completedAt = doneAt?.let(::at), postponedAt = movedAt?.let(::at), postponeCount = moves, archived = archived
    )

    private fun event(id: String, start: String, external: Boolean = false) =
        DayflowEvent(id = id, time = "", title = id, startMillis = at(start), external = external)

    private fun reminder(id: String, time: String, doneAt: String? = null) = DayflowReminder(
        id = id, title = id, timeLabel = "", scheduledTimeMillis = at(time),
        dismissed = doneAt != null, completedAt = doneAt?.let(::at)
    )

    private fun build(
        tasks: List<DayflowTask> = emptyList(), reminders: List<DayflowReminder> = emptyList(),
        events: List<DayflowEvent> = emptyList(), now: Long = this.now
    ) = WeeklyReview.build(tasks, reminders, events, now, zone)

    private fun assertWeek(now: String, from: String, to: String) {
        val review = build(now = at(now))
        assertEquals(date(from), review.weekStart)
        assertEquals(date(to), review.weekEnd)
    }

    @Test
    fun weekBoundaries() {
        assertWeek("2026-12-21T08:00", "2026-12-14", "2026-12-20") // Monday: the week just ended
        assertWeek("2026-12-22T00:00", "2026-12-21", "2026-12-27")
        assertWeek("2026-12-27T23:59", "2026-12-21", "2026-12-27") // Sunday
        assertWeek("2027-01-01T12:00", "2026-12-28", "2027-01-03") // across New Year
        assertWeek("2026-10-25T12:00", "2026-10-19", "2026-10-25") // DST ends
        assertWeek("2027-03-28T12:00", "2027-03-22", "2027-03-28") // DST starts
    }

    @Test
    fun doneCoversExactlyTheReviewedWeek() {
        val review = build(
            tasks = listOf(
                task("mon", doneAt = "2026-12-21T00:00"),
                task("archived", doneAt = "2026-12-22T10:00", archived = true),
                task("before", doneAt = "2026-12-20T23:59"),
                task("legacy", completed = true)
            ),
            reminders = listOf(reminder("r", "2026-12-22T09:00", doneAt = "2026-12-22T09:01")),
            events = listOf(
                event("past", "2026-12-22T09:00"), event("ahead", "2026-12-24T09:00"),
                event("calendar", "2026-12-22T09:00", external = true)
            )
        )
        assertEquals(listOf("mon", "archived"), review.doneTasks.map { it.id })
        assertEquals(1, review.doneReminders.size)
        assertEquals(1, review.pastEvents)
    }

    @Test
    fun postponedAndOpenAreDisjoint() {
        val review = build(
            tasks = listOf(
                task("undated"),
                task("overdue", created = "2026-12-22T10:00", due = "2026-12-22T09:00"),
                task("moved", due = "2026-12-29T09:00", movedAt = "2026-12-22T10:00", moves = 2),
                task("movedLongAgo", movedAt = "2026-12-10T10:00", moves = 1),
                task("nextWeek", due = "2026-12-29T09:00")
            ),
            reminders = listOf(reminder("late", "2026-12-22T09:00"), reminder("soon", "2026-12-29T09:00"))
        )
        assertEquals(listOf("moved"), review.postponed.map { it.id })
        assertEquals(listOf("overdue", "undated", "movedLongAgo"), review.open.map { it.id })
        assertEquals(listOf("late"), review.overdueReminders.map { it.id })
        assertEquals(listOf("soon"), review.nextReminders.map { it.id })
        assertEquals(listOf("moved", "nextWeek"), review.nextTasks.map { it.id })
        assertEquals(listOf<ReviewHint>(ReviewHint.SplitTask("moved", 2)), review.hints)
    }

    @Test
    fun taskMovedOnMondayStaysVisible() {
        val review = build(
            tasks = listOf(task("moved", due = "2026-12-24T09:00", movedAt = "2026-12-21T10:00", moves = 1)),
            now = at("2026-12-21T11:00")
        )
        assertEquals(listOf("moved"), review.postponed.map { it.id })
    }

    @Test
    fun targetsSpreadOverTheEmptiestWorkdays() {
        // Plan week 28.12.: Monday has an event, Tuesday a due task.
        val review = build(
            tasks = listOf(task("due", due = "2026-12-29T09:00"), task("a"), task("b"), task("c", created = "2026-12-15T10:00")),
            events = listOf(event("e", "2026-12-28T10:00", external = true))
        )
        assertEquals(
            mapOf("a" to date("2026-12-30"), "b" to date("2026-12-31"), "c" to date("2027-01-01")),
            review.targets
        )
    }

    @Test
    fun targetsAreAfterTodayOnWorkdays() {
        fun target(now: String) = build(tasks = listOf(task("a")), now = at(now)).targets["a"]
        assertEquals(date("2026-12-28"), target("2026-12-25T12:00")) // Friday
        assertEquals(date("2026-12-28"), target("2026-12-26T12:00")) // Saturday
        assertEquals(date("2026-12-28"), target("2026-12-27T12:00")) // Sunday
        assertEquals(date("2026-12-22"), target("2026-12-21T12:00")) // Monday: not today
    }

    @Test
    fun fullDayIsFlagged() {
        val review = build(events = (9..11).map { event("e$it", "2026-12-29T%02d:00".format(it)) })
        assertEquals(listOf<ReviewHint>(ReviewHint.BusyDay(date("2026-12-29"), 3)), review.hints)
    }

    @Test
    fun emptyData() {
        val review = build()
        assertTrue(review.isEmpty)
        assertTrue(review.hints.isEmpty() && review.targets.isEmpty())
    }
}
