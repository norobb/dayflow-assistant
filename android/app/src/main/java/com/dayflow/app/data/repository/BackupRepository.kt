package com.dayflow.app.data.repository

import androidx.room.withTransaction
import com.dayflow.app.core.backup.BackupData
import com.dayflow.app.core.backup.BackupException
import com.dayflow.app.core.backup.DataTransfer
import com.dayflow.app.core.backup.ParsedBackup
import com.dayflow.app.data.local.AppDatabase
import com.dayflow.app.data.local.ReminderEntity
import com.dayflow.app.integrations.notification.NotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Export and import of the user's own data. Deliberately not routed through [ItemCommitter]:
 * an import must not write to the system calendar or create automatic reminders (duplicates).
 */
class BackupRepository(
    private val db: AppDatabase,
    private val notifications: NotificationHelper,
    private val personal: PersonalRepository
) {
    data class ImportReport(val added: Int, val existing: Int, val skipped: Int, val recurring: Int)

    suspend fun read(): BackupData = db.withTransaction {
        BackupData(
            db.eventDao().getAll(),
            db.taskDao().getAll(),
            db.reminderDao().getAll(),
            db.contextDao().getAll()
        )
    }

    // NonCancellable: leaving the screen must not separate the saved reminders from their alarms.
    suspend fun import(parsed: ParsedBackup): ImportReport = withContext(NonCancellable + Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val fresh = db.withTransaction {
            val stored = read()
            val new = DataTransfer.newEntries(stored, parsed.data)
            // Android allows 500 pending alarms per app.
            if (tooManyAlarms(stored.reminders, new.reminders, now)) {
                throw BackupException(BackupException.Reason.TOO_MANY_REMINDERS)
            }
            db.eventDao().insertAll(new.events)
            db.taskDao().insertAll(new.tasks)
            db.reminderDao().insertAll(new.reminders)
            new.context.forEach { db.contextDao().upsert(it) }
            new
        }
        // Only future ones: scheduleReminder would fire every past reminder at once.
        fresh.reminders.filter { !it.dismissed && it.scheduledTimeMillis > now }
            .forEach { notifications.scheduleReminder(it.toDomain()) }
        if (fresh.size > 0) personal.log(PersonalRepository.LOG_SAVED, "Import: ${fresh.size}")
        ImportReport(fresh.size, parsed.data.size - fresh.size, parsed.skipped, parsed.recurring)
    }

    internal companion object {
        private const val MAX_ALARMS = 400

        fun tooManyAlarms(stored: List<ReminderEntity>, new: List<ReminderEntity>, now: Long): Boolean {
            fun pending(list: List<ReminderEntity>) = list.count { !it.dismissed && it.scheduledTimeMillis > now }
            val added = pending(new)
            return added > 0 && pending(stored) + added > MAX_ALARMS
        }
    }
}
