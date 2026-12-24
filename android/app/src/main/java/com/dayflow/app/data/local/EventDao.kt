package com.dayflow.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    @Query("SELECT * FROM events ORDER BY startMillis IS NULL, startMillis ASC, time ASC")
    fun getAllEvents(): Flow<List<EventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: EventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<EventEntity>)

    @Query("DELETE FROM events WHERE id = :eventId")
    suspend fun deleteEvent(eventId: String)

    @Query("SELECT * FROM events WHERE id = :eventId")
    suspend fun getEvent(eventId: String): EventEntity?

    @Query("DELETE FROM events")
    suspend fun clearAll()

    /** Everything, for export and import. Not a Flow: it is read inside a transaction. */
    @Query("SELECT * FROM events")
    suspend fun getAll(): List<EventEntity>
}
