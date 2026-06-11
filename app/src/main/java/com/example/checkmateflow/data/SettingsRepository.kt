package com.example.checkmateflow.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.checkmateflow.domain.model.ChessGame
import com.example.checkmateflow.domain.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    /**
     * [allowStructuredMapKeys] is required because [ChessBoard.pieces] is
     * `Map<Square, Piece>` — JSON only supports string keys natively, so
     * kotlinx.serialization must encode the map as an array of [key, value] pairs.
     * Without this flag every call to [saveGame] would throw a
     * SerializationException and silently leave the DataStore unwritten.
     *
     * [ignoreUnknownKeys] lets saved games from an older build decode cleanly
     * if new fields are added to the domain model in the future.
     *
     * [coerceInputValues] prevents crashes when a saved enum value is no longer
     * recognised — the field falls back to its declared default instead.
     */
    private val json = Json {
        ignoreUnknownKeys      = true
        allowStructuredMapKeys = true
        coerceInputValues      = true
    }

    companion object {
        private val USER_SETTINGS = stringPreferencesKey("user_settings")
        private val SAVED_GAME = stringPreferencesKey("saved_game")
    }

    val userSettingsFlow: Flow<UserSettings> = context.dataStore.data.map { preferences ->
        val jsonString = preferences[USER_SETTINGS]
        if (jsonString != null) {
            try {
                json.decodeFromString<UserSettings>(jsonString)
            } catch (e: Exception) {
                UserSettings()
            }
        } else {
            UserSettings()
        }
    }

    val savedGameFlow: Flow<ChessGame?> = context.dataStore.data.map { preferences ->
        val jsonString = preferences[SAVED_GAME]
        if (jsonString != null) {
            try {
                json.decodeFromString<ChessGame>(jsonString)
            } catch (e: Exception) {
                null
            }
        } else {
            null
        }
    }

    suspend fun saveUserSettings(settings: UserSettings) {
        context.dataStore.edit { preferences ->
            preferences[USER_SETTINGS] = json.encodeToString(settings)
        }
    }

    suspend fun saveGame(game: ChessGame) {
        context.dataStore.edit { preferences ->
            preferences[SAVED_GAME] = json.encodeToString(game)
        }
    }

    suspend fun clearGame() {
        context.dataStore.edit { preferences ->
            preferences.remove(SAVED_GAME)
        }
    }
}
