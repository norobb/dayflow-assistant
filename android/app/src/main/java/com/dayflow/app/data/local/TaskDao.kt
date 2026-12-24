package com.dayflow.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE archived = 0 ORDER BY completed ASC, createdAt DESC")
    fun getAllTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY createdAt DESC")
    fun getAllIncludingArchived(): Flow<List<TaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<TaskEntity>)

    // The right-hand sides read the old row, so CASE sees the state before the flip.
    @Query("UPDATE tasks SET completed = NOT completed, completedAt = CASE WHEN completed = 0 THEN :now ELSE NULL END WHERE id = :taskId")
    suspend fun toggleTask(taskId: String, now: Long)

    @Query("UPDATE tasks SET dueMillis = :dueMillis, dueDate = :dueDate, postponedAt = :now, postponeCount = postponeCount + 1 WHERE id = :taskId AND completed = 0")
    suspend fun postponeTask(taskId: String, dueMillis: Long, dueDate: String, now: Long)

    @Query("DELETE FROM tasks WHERE id = :taskId")
    suspend fun deleteTask(taskId: String)

    @Query("UPDATE tasks SET archived = 1 WHERE completed = 1 AND archived = 0 AND COALESCE(completedAt, createdAt) < :before")
    suspend fun archiveCompletedBefore(before: Long): Int

    @Query("DELETE FROM tasks WHERE archived = 1 AND COALESCE(completedAt, createdAt) < :before")
    suspend fun deleteArchivedBefore(before: Long)

    @Query("DELETE FROM tasks")
    suspend fun clearAll()

    /** Everything, for export and import. Not a Flow: it is read inside a transaction. */
    @Query("SELECT * FROM tasks")
    suspend fun getAll(): List<TaskEntity>
}
