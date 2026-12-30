package com.mathlock.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mathlock.app.data.local.entity.AppLockStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AppLockStateDao {
    @Query("SELECT * FROM app_lock_state WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): AppLockStateEntity?

    @Query("SELECT * FROM app_lock_state WHERE packageName = :packageName LIMIT 1")
    fun observeByPackage(packageName: String): Flow<AppLockStateEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AppLockStateEntity)

    @Query("DELETE FROM app_lock_state WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)
}
