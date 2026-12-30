package com.mathlock.app.data.remote

import com.mathlock.app.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest

/**
 * Lazily initializes the singleton [SupabaseClient] with [Auth] and [Postgrest].
 * Returns null when `SUPABASE_URL` or `SUPABASE_ANON_KEY` is blank so offline/CI
 * builds without `local.properties` credentials never crash.
 */
object SupabaseProvider {

    val isConfigured: Boolean
        get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    val clientOrNull: SupabaseClient? by lazy {
        if (!isConfigured) {
            null
        } else {
            createSupabaseClient(
                supabaseUrl = BuildConfig.SUPABASE_URL,
                supabaseKey = BuildConfig.SUPABASE_ANON_KEY
            ) {
                install(Auth) {
                    scheme = "mathlock"
                    host = "auth"
                }
                install(Postgrest)
            }
        }
    }
}
