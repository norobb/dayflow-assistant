package com.dayflow.app.integrations.widget

import com.dayflow.app.domain.model.DayflowEvent
import com.dayflow.app.domain.model.DayflowReminder
import com.dayflow.app.domain.model.DayflowTask
import java.util.Calendar
import java.util.TimeZone

/** One widget line. [millis] is null for undated items; [hasTime] is false when only the date counts. */
data class WidgetItem(val title: String, val millis: Long?, val hasTime: Boolean)

/** Picks the next items for the homescreen widget. [events] includes calendar entries and routines. */
object WidgetItems {
    const val LIMIT = 3
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR

    fun upcoming(
        events: List<DayflowEvent>,
        tasks: List<DayflowTask>,
        reminders: List<DayflowReminder>,
        now: Long = System.currentTimeMillis()
    ): List<WidgetItem> {
        val today = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val horizon = now + 7 * DAY

        val shownEvents = events.mapNotNull { e ->
            val allDay = e.time.isBlank()
            // The calendar provider stores all-day entries at UTC midnight.
            val start = e.startMillis?.let { if (allDay && e.external) utcDateToLocal(it) else it }
            val visible = start == null || (start <= horizon && start >= if (allDay) today else now - HOUR)
            if (visible) WidgetItem(e.title, start, !allDay) else null
        }
        val shownReminders = reminders.filter { r ->
            !r.dismissed && r.scheduledTimeMillis > now && r.scheduledTimeMillis <= horizon &&
                // New events get an automatic reminder of the same title; show the event only.
                shownEvents.none { e ->
                    e.millis != null && same(e.title, r.title) && e.millis - r.scheduledTimeMillis in 0..DAY
                }
        }
        val shownTasks = tasks.filter { t ->
            !t.completed && (t.dueMillis ?: now) <= horizon && shownReminders.none { same(it.title, t.title) }
        }.sortedByDescending { it.createdAt }

        val items = shownEvents +
            shownReminders.map { WidgetItem(it.title, it.scheduledTimeMillis, true) } +
            shownTasks.map { WidgetItem(it.title, it.dueMillis, false) }
        // Stable sort: undated events stay ahead of undated tasks.
        return items.sortedBy { it.millis ?: Long.MAX_VALUE }.take(LIMIT)
    }

    private fun same(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)

    private fun utcDateToLocal(millis: Long): Long {
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
        return Calendar.getInstance().apply {
            clear()
            set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
    }
}
