package com.dayflow.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE dismissed = 0 ORDER BY scheduledTimeMillis ASC")
    fun getActiveReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY scheduledTimeMillis ASC")
    fun getAllIncludingDismissed(): Flow<List<ReminderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: ReminderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(reminders: List<ReminderEntity>)

    @Query("UPDATE reminders SET dismissed = 1, completedAt = :now WHERE id = :reminderId")
    suspend fun dismissReminder(reminderId: String, now: Long)

    @Query("DELETE FROM reminders WHERE id = :reminderId")
    suspend fun deleteReminder(reminderId: String)

    @Query("SELECT * FROM reminders WHERE dismissed = 0 AND scheduledTimeMillis > :now")
    suspend fun getPending(now: Long): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun getReminder(id: String): ReminderEntity?

    @Query("DELETE FROM reminders")
    suspend fun clearAll()

    /** Everything, for export and import. Not a Flow: it is read inside a transaction. */
    @Query("SELECT * FROM reminders")
    suspend fun getAll(): List<ReminderEntity>
}
