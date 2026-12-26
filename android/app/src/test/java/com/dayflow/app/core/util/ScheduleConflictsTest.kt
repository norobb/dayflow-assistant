package com.dayflow.app.core.util

import com.dayflow.app.domain.model.DayflowEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ScheduleConflictsTest {
    private fun at(h: Int, m: Int = 0, day: Int = 10) =
        LocalDateTime.of(2027, 3, day, h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun event(start: Long?, end: Long? = null, time: String = "x", title: String = "e") =
        DayflowEvent(title = title, time = time, startMillis = start, endMillis = end)

    private val past = at(0, day = 1)

    private fun free(new: DayflowEvent, vararg busy: DayflowEvent, now: Long = past) =
        ScheduleConflicts.nextFree(new, busy.toList(), now)

    @Test fun overlapIsFoundAndTouchingIsNot() {
        val new = event(at(15))
        assertEquals(listOf("a"), ScheduleConflicts.find(new, listOf(event(at(15, 30), title = "a"))).map { it.title })
        assertEquals(emptyList<DayflowEvent>(), ScheduleConflicts.find(new, listOf(event(at(14)), event(at(16)))))
        // A calendar end beats the one hour default.
        assertEquals(1, ScheduleConflicts.find(new, listOf(event(at(9), at(18)))).size)
    }

    @Test fun untimedEntriesNeverCount() {
        val busy = listOf(event(at(15), time = ""), event(null))
        assertEquals(emptyList<DayflowEvent>(), ScheduleConflicts.find(event(at(15)), busy))
        assertEquals(emptyList<DayflowEvent>(), ScheduleConflicts.find(event(at(15), time = ""), listOf(event(at(15)))))
        assertEquals(emptyList<DayflowEvent>(), ScheduleConflicts.find(event(null), listOf(event(at(15)))))
    }

    @Test fun nextFreeSkipsBackToBackEntriesAndRoundsUp() {
        assertEquals(at(17, 45), free(event(at(15)), event(at(15, 30)), event(at(16, 30), at(17, 40))))
    }

    @Test fun nextFreeEndsBy21() {
        assertEquals(at(20), free(event(at(19, 30)), event(at(19))))
        assertNull(free(event(at(20)), event(at(19, 30), at(20, 15))))
    }

    @Test fun nextFreeIsNeverInThePast() {
        assertEquals(at(12, 15), free(event(at(9)), event(at(9)), now = at(12, 1)))
        assertNull(free(event(at(9)), event(at(9)), now = at(8, day = 11)))
    }
}
