package com.mathlock.app.domain.security

import com.mathlock.app.domain.model.PermissionHealthState
import kotlinx.coroutines.flow.StateFlow

interface PermissionHealthChecker {
    val state: StateFlow<PermissionHealthState>

    fun refresh(): PermissionHealthState
}
