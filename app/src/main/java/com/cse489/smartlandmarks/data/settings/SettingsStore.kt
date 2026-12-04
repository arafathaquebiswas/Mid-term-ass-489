package com.cse489.smartlandmarks.data.settings

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds the student API key. Defaults to the build-time value (local.properties, never committed);
 * the user can override it in Settings. Stored in app-private SharedPreferences (backups disabled).
 */
class SettingsStore(context: Context, defaultApiKey: String) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _apiKey = MutableStateFlow(prefs.getString(KEY_API_KEY, null) ?: defaultApiKey.trim())
    val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    fun currentKey(): String = _apiKey.value

    fun setApiKey(value: String) {
        val trimmed = value.trim()
        prefs.edit { putString(KEY_API_KEY, trimmed) }
        _apiKey.value = trimmed
    }

    private companion object {
        const val PREFS_NAME = "settings"
        const val KEY_API_KEY = "api_key"
    }
}
