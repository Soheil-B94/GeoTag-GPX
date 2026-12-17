package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ConflictResolutionMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.geoTagDataStore: DataStore<Preferences> by preferencesDataStore(name = "geotag_settings")

data class GeoTagSettings(
    val timeOffsetMinutes: Int = 0,
    val maxMatchDeltaSeconds: Int = 300, // 5 minutes default, matching tag_gps.py
    val conflictMode: ConflictResolutionMode = ConflictResolutionMode.ASK_PER_PHOTO,
    val outputFolderUriString: String? = null,
    val outputFolderDisplayName: String? = null,
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val TIME_OFFSET_MINUTES = intPreferencesKey("time_offset_minutes")
        val MAX_MATCH_DELTA_SECONDS = intPreferencesKey("max_match_delta_seconds")
        val CONFLICT_MODE = stringPreferencesKey("conflict_mode")
        val OUTPUT_FOLDER_URI = stringPreferencesKey("output_folder_uri")
        val OUTPUT_FOLDER_NAME = stringPreferencesKey("output_folder_name")
    }

    val settingsFlow: Flow<GeoTagSettings> = context.geoTagDataStore.data.map { prefs ->
        val modeName = prefs[Keys.CONFLICT_MODE]
        val mode = ConflictResolutionMode.entries.firstOrNull { it.name == modeName }
            ?: ConflictResolutionMode.ASK_PER_PHOTO

        GeoTagSettings(
            timeOffsetMinutes = prefs[Keys.TIME_OFFSET_MINUTES] ?: 0,
            maxMatchDeltaSeconds = (prefs[Keys.MAX_MATCH_DELTA_SECONDS] ?: 300).coerceAtLeast(1),
            conflictMode = mode,
            outputFolderUriString = prefs[Keys.OUTPUT_FOLDER_URI],
            outputFolderDisplayName = prefs[Keys.OUTPUT_FOLDER_NAME],
        )
    }

    suspend fun setTimeOffsetMinutes(minutes: Int) {
        context.geoTagDataStore.edit { prefs ->
            prefs[Keys.TIME_OFFSET_MINUTES] = minutes.coerceIn(-12 * 60 - 59, 14 * 60 + 59)
        }
    }

    suspend fun setMaxMatchDeltaSeconds(seconds: Int) {
        context.geoTagDataStore.edit { prefs ->
            prefs[Keys.MAX_MATCH_DELTA_SECONDS] = seconds.coerceIn(5, 86_400)
        }
    }

    suspend fun setConflictMode(mode: ConflictResolutionMode) {
        context.geoTagDataStore.edit { prefs ->
            prefs[Keys.CONFLICT_MODE] = mode.name
        }
    }

    suspend fun setOutputFolder(uriString: String?, displayName: String?) {
        context.geoTagDataStore.edit { prefs ->
            if (uriString == null) {
                prefs.remove(Keys.OUTPUT_FOLDER_URI)
                prefs.remove(Keys.OUTPUT_FOLDER_NAME)
            } else {
                prefs[Keys.OUTPUT_FOLDER_URI] = uriString
                prefs[Keys.OUTPUT_FOLDER_NAME] = displayName ?: "GPS_TAGGED"
            }
        }
    }
}
