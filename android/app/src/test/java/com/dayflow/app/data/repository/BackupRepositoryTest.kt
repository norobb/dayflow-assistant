package com.dayflow.app.data.repository

import com.dayflow.app.data.local.ReminderEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRepositoryTest {

    private fun reminders(count: Int, at: Long = 2000, dismissed: Boolean = false) =
        (1..count).map { ReminderEntity("$at-$dismissed-$it", "r", "", at, "custom", dismissed, 0) }

    private fun tooMany(stored: List<ReminderEntity>, new: List<ReminderEntity>) =
        BackupRepository.tooManyAlarms(stored, new, now = 1000)

    @Test
    fun alreadyScheduledAlarmsCountTowardsTheLimit() {
        assertTrue(tooMany(reminders(300), reminders(101)))
        assertFalse(tooMany(reminders(300), reminders(100)))
        // Past and dismissed reminders have no alarm.
        assertFalse(tooMany(reminders(400, at = 500) + reminders(400, dismissed = true), reminders(400)))
        // Nothing new to schedule is always allowed.
        assertFalse(tooMany(reminders(450), reminders(5, at = 500)))
    }
}
