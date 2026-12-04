package com.cse489.smartlandmarks.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LandmarkDao {

    @Query("SELECT * FROM landmarks WHERE isActive = 1 ORDER BY title COLLATE NOCASE")
    fun observeActive(): Flow<List<LandmarkEntity>>

    @Query("SELECT * FROM landmarks WHERE isActive = 0 ORDER BY deletedAt DESC")
    fun observeDeleted(): Flow<List<LandmarkEntity>>

    @Query("SELECT * FROM landmarks WHERE id = :id")
    fun observeById(id: Int): Flow<LandmarkEntity?>

    @Query("SELECT * FROM landmarks WHERE id = :id")
    suspend fun getById(id: Int): LandmarkEntity?

    @Upsert
    suspend fun upsertAll(items: List<LandmarkEntity>)

    @Query("DELETE FROM landmarks WHERE isActive = 1 AND id NOT IN (:ids)")
    suspend fun deleteActiveNotIn(ids: List<Int>)

    @Query("DELETE FROM landmarks WHERE isActive = 1")
    suspend fun deleteAllActive()

    @Query("UPDATE landmarks SET isActive = 0, deletedAt = :deletedAt WHERE id = :id")
    suspend fun markDeleted(id: Int, deletedAt: Long)

    @Query("UPDATE landmarks SET isActive = 1, deletedAt = NULL WHERE id = :id")
    suspend fun markRestored(id: Int)

    @Query("DELETE FROM landmarks")
    suspend fun clear()

    /**
     * Makes the cache mirror the server's active list in one transaction: active rows the server
     * no longer returns are dropped, everything returned is upserted as active. Rows this app
     * soft-deleted (isActive = 0) are kept so they can still be restored.
     */
    @Transaction
    suspend fun replaceActive(items: List<LandmarkEntity>) {
        if (items.isEmpty()) deleteAllActive() else deleteActiveNotIn(items.map { it.id })
        upsertAll(items)
    }
}
