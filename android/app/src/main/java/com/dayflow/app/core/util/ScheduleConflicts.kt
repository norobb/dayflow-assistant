package com.dayflow.app.core.util

import com.dayflow.app.domain.model.DayflowEvent
import com.dayflow.app.integrations.calendar.CalendarService
import java.time.Instant
import java.time.ZoneId

/** Overlaps between a new event and what is already planned. Untimed and all-day entries never count. */
object ScheduleConflicts {
    private const val STEP = 15 * 60_000L
    private const val LAST_END_HOUR = 21

    /** Busy entries overlapping [event]; touching ones (end == start) do not. */
    fun find(event: DayflowEvent, busy: List<DayflowEvent>): List<DayflowEvent> {
        val (start, end) = span(event) ?: return emptyList()
        return busy.filter { b -> span(b)?.let { start < it.second && it.first < end } == true }
    }

    /** First free start from the event's own time on: quarter hours, same day, over by 21:00, not in the past. */
    fun nextFree(
        event: DayflowEvent,
        busy: List<DayflowEvent>,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val (start, end) = span(event) ?: return null
        val limit = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
            .atTime(LAST_END_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        var candidate = roundUp(maxOf(start, now))
        while (candidate + (end - start) <= limit) {
            val blocking = find(event.copy(startMillis = candidate, endMillis = candidate + (end - start)), busy)
            if (blocking.isEmpty()) return candidate
            candidate = roundUp(blocking.maxOf { span(it)!!.second })
        }
        return null
    }

    private fun span(e: DayflowEvent): Pair<Long, Long>? {
        val start = e.startMillis?.takeIf { e.time.isNotBlank() } ?: return null
        return start to (e.endMillis ?: (start + CalendarService.DEFAULT_DURATION_MS))
    }

    // Every current zone offset is a multiple of 15 minutes, so epoch quarters are local quarters.
    private fun roundUp(millis: Long) = (millis + STEP - 1) / STEP * STEP
}
