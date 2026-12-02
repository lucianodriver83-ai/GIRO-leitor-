package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RideScanDao {
    @Query("SELECT * FROM ride_scans ORDER BY timestampMillis DESC LIMIT 200")
    fun observeRecentScans(): Flow<List<RideScanEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScan(entity: RideScanEntity): Long

    @Query("UPDATE ride_scans SET decisionStatusName = :statusName WHERE id = :id")
    suspend fun updateDecisionStatus(id: Long, statusName: String)

    @Query("DELETE FROM ride_scans WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM ride_scans")
    suspend fun clearAll()
}
