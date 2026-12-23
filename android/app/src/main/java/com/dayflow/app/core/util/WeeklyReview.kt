package com.dayflow.app.core.util

import com.dayflow.app.domain.model.DayflowEvent
import com.dayflow.app.domain.model.DayflowReminder
import com.dayflow.app.domain.model.DayflowTask
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

sealed interface ReviewHint {
    /** Moved again and again: split it up or drop it. */
    data class SplitTask(val title: String, val times: Int) : ReviewHint
    /** A day of the plan week that is already full. */
    data class BusyDay(val date: LocalDate, val entries: Int) : ReviewHint
}

/**
 * The week in review (Monday to Sunday; on Mondays the week just ended) plus
 * rule-based suggestions for the following "plan week". All on the device.
 * "Open" reflects the state now: the app keeps no historical snapshots.
 */
data class WeeklyReview(
    val weekStart: LocalDate,
    val weekEnd: LocalDate,
    val doneTasks: List<DayflowTask>,
    val doneReminders: List<DayflowReminder>,
    val pastEvents: Int,
    val postponed: List<DayflowTask>,
    val open: List<DayflowTask>,
    val overdueReminders: List<DayflowReminder>,
    /** Task id to suggested day, for every task in [open]. */
    val targets: Map<String, LocalDate>,
    val hints: List<ReviewHint>,
    val nextEvents: List<DayflowEvent>,
    val nextTasks: List<DayflowTask>,
    val nextReminders: List<DayflowReminder>
) {
    val doneCount get() = doneTasks.size + doneReminders.size
    val openCount get() = open.size + overdueReminders.size
    val isEmpty
        get() = doneCount == 0 && pastEvents == 0 && postponed.isEmpty() && openCount == 0 &&
            nextEvents.isEmpty() && nextTasks.isEmpty() && nextReminders.isEmpty()

    companion object {
        private const val BUSY_DAY = 3

        /** Monday of the week after the reviewed one. */
        fun planStart(today: LocalDate): LocalDate =
            if (today.dayOfWeek == DayOfWeek.MONDAY) today
            else today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))

        /**
         * [tasks] and [reminders] include archived and finished ones. [events] are
         * Dayflow's own plus, marked external, calendar entries and routines of the plan week.
         */
        fun build(
            tasks: List<DayflowTask>,
            reminders: List<DayflowReminder>,
            events: List<DayflowEvent>,
            now: Long,
            zone: ZoneId = ZoneId.systemDefault()
        ): WeeklyReview {
            fun day(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
            val today = day(now)
            val planStart = planStart(today)
            val planEnd = planStart.plusDays(6)
            val weekStart = planStart.minusWeeks(1)
            val weekEnd = planStart.minusDays(1)
            fun inWeek(millis: Long?) = millis != null && day(millis) in weekStart..weekEnd
            fun inPlanWeek(millis: Long?) = millis != null && day(millis) in planStart..planEnd

            val pending = tasks.filter { !it.completed && !it.archived }
            // No upper bound: a task moved on Monday while reviewing must stay visible.
            val postponed = pending.filter { it.postponedAt != null && day(it.postponedAt) >= weekStart }
                .sortedBy { it.dueMillis }
            val open = pending
                .filter { it !in postponed && day(it.createdAt) < planStart }
                .filter { it.dueMillis == null || day(it.dueMillis) < planStart }
                .sortedWith(compareBy<DayflowTask> { if (it.dueMillis != null && it.dueMillis < now) 0 else 1 }.thenBy { it.createdAt })

            val nextEvents = events.filter { inPlanWeek(it.startMillis) }.sortedBy { it.startMillis }
            val nextTasks = pending.filter { inPlanWeek(it.dueMillis) }.sortedBy { it.dueMillis }
            val active = reminders.filter { !it.dismissed }

            // Target days: working days of the plan week that are still ahead.
            val days = (0L..4L).map { planStart.plusDays(it) }.filter { it > today }
            val eventLoad = nextEvents.groupingBy { day(it.startMillis!!) }.eachCount()
            val taskLoad = nextTasks.groupingBy { day(it.dueMillis!!) }.eachCount().toMutableMap()
            val targets = open.associate { task ->
                val best = days.minWith(compareBy<LocalDate>({ eventLoad[it] ?: 0 }, { taskLoad[it] ?: 0 }, { it }))
                taskLoad[best] = (taskLoad[best] ?: 0) + 1
                task.id to best
            }

            val hints = mutableListOf<ReviewHint>()
            (postponed + open).filter { it.postponeCount >= 2 }.maxByOrNull { it.postponeCount }
                ?.let { hints += ReviewHint.SplitTask(it.title, it.postponeCount) }
            val dayEntries = (nextEvents.map { day(it.startMillis!!) } + nextTasks.map { day(it.dueMillis!!) })
                .filter { it >= today }.groupingBy { it }.eachCount()
            dayEntries.entries.filter { it.value >= BUSY_DAY }
                .minWithOrNull(compareBy({ -it.value }, { it.key }))
                ?.let { hints += ReviewHint.BusyDay(it.key, it.value) }

            return WeeklyReview(
                weekStart = weekStart,
                weekEnd = weekEnd,
                doneTasks = tasks.filter { it.completed && inWeek(it.completedAt) }.sortedBy { it.completedAt },
                doneReminders = reminders.filter { it.dismissed && inWeek(it.completedAt) }.sortedBy { it.completedAt },
                pastEvents = events.count { !it.external && inWeek(it.startMillis) && it.startMillis!! < now },
                postponed = postponed,
                open = open,
                overdueReminders = active.filter { it.scheduledTimeMillis < now },
                targets = targets,
                hints = hints,
                nextEvents = nextEvents,
                nextTasks = nextTasks,
                nextReminders = active.filter { it.scheduledTimeMillis >= now && inPlanWeek(it.scheduledTimeMillis) }
            )
        }
    }
}
