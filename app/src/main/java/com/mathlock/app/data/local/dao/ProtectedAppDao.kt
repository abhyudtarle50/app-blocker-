package com.mathlock.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mathlock.app.data.local.entity.ProtectedAppEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProtectedAppDao {
    @Query("SELECT packageName FROM protected_apps WHERE isProtected = 1")
    fun observeProtectedPackageNames(): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM protected_apps WHERE isProtected = 1")
    fun observeProtectedCount(): Flow<Int>

    @Query("SELECT * FROM protected_apps WHERE isProtected = 1")
    suspend fun getProtectedApps(): List<ProtectedAppEntity>

    @Query("SELECT packageName FROM protected_apps WHERE isProtected = 1")
    suspend fun getProtectedPackageNames(): List<String>

    @Query("SELECT isProtected FROM protected_apps WHERE packageName = :packageName LIMIT 1")
    suspend fun isProtected(packageName: String): Boolean?

    @Query("SELECT createdAt FROM protected_apps WHERE packageName = :packageName LIMIT 1")
    suspend fun getCreatedAt(packageName: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProtectedAppEntity)
}
