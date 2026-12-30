package com.mathlock.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mathlock.app.data.local.entity.UserProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UserProgressDao {
    @Query("SELECT * FROM user_progress WHERE profileId = :profileId LIMIT 1")
    suspend fun getByProfileId(profileId: String): UserProgressEntity?

    @Query("SELECT * FROM user_progress WHERE profileId = :profileId LIMIT 1")
    fun observeByProfileId(profileId: String): Flow<UserProgressEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: UserProgressEntity)
}
