package com.cyclelock.wallpapers.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM rotation_history ORDER BY appliedAtMillis DESC LIMIT 200")
    fun observeRecent(): Flow<List<HistoryEntity>>

    @Insert
    suspend fun insert(entry: HistoryEntity): Long

    @Query("DELETE FROM rotation_history")
    suspend fun clearAll()

    @Query(
        "DELETE FROM rotation_history WHERE id NOT IN (" +
            "SELECT id FROM rotation_history ORDER BY appliedAtMillis DESC LIMIT 200" +
        ")"
    )
    suspend fun trimOldEntries()
}
