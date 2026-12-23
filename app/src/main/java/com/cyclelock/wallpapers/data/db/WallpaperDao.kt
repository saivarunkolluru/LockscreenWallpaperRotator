package com.cyclelock.wallpapers.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface WallpaperDao {
    @Query("SELECT * FROM wallpapers ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<WallpaperEntity>>

    @Query("SELECT * FROM wallpapers ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<WallpaperEntity>

    @Query("SELECT * FROM wallpapers WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): WallpaperEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM wallpapers")
    suspend fun getMaxSortOrder(): Int

    @Query("SELECT COUNT(*) FROM wallpapers")
    suspend fun getCount(): Int

    @Query("SELECT COUNT(*) FROM wallpapers WHERE uri = :uri")
    suspend fun countByUri(uri: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: WallpaperEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<WallpaperEntity>): List<Long>

    @Delete
    suspend fun delete(entity: WallpaperEntity)

    @Query("DELETE FROM wallpapers WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("UPDATE wallpapers SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: Long, sortOrder: Int)

    @Query("UPDATE wallpapers SET cropMode = :cropMode WHERE id = :id")
    suspend fun updateCropMode(id: Long, cropMode: String)

    @Query("UPDATE wallpapers SET isMissing = :isMissing WHERE id = :id")
    suspend fun updateMissing(id: Long, isMissing: Boolean)

    @Query("UPDATE wallpapers SET cachedFilePath = :cachedFilePath, isMissing = 0 WHERE id = :id")
    suspend fun updateCachedFilePath(id: Long, cachedFilePath: String)

    @Transaction
    suspend fun reorderWallpapers(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, id ->
            updateSortOrder(id, index)
        }
    }
}
