package com.safelayer.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID
import kotlinx.coroutines.flow.first

private val Context.preferences by preferencesDataStore("safe_layer")
private val installation = stringPreferencesKey("installation_id")

suspend fun deviceId(context: Context): String {
    val prefs = context.preferences
    prefs.data.first()[installation]?.let { return it }
    val updated = prefs.edit { if (it[installation] == null) it[installation] = UUID.randomUUID().toString() }
    return checkNotNull(updated[installation])
}
