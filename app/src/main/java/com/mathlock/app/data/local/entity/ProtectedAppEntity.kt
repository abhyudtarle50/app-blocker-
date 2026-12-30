package com.mathlock.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "protected_apps")
data class ProtectedAppEntity(
    @PrimaryKey
    val packageName: String,
    val displayName: String,
    val isProtected: Boolean,
    val createdAt: Long
)
