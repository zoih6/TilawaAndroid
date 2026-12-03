package com.tilawa.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tilawa.android.engine.ConfirmPolicy
import com.tilawa.android.engine.PreferredTier
import com.tilawa.android.engine.SessionPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.tilawaDataStore: DataStore<Preferences> by preferencesDataStore(name = "tilawa_prefs")

data class UserSettings(
    val readingTheme: ReadingTheme = ReadingTheme.PAPER_LIGHT,
    val mushafFontSizeSp: Float = 28f,
    val preferredTier: PreferredTier = PreferredTier.AUTO,
    val confirmOnNextWord: Boolean = false,
    val minConfidence: Float = 0.6f,
    val enableVad: Boolean = false,
    val countSelfCorrections: Boolean = false
) {
    fun toSessionPolicy(): SessionPolicy = SessionPolicy(
        confirm = if (confirmOnNextWord) ConfirmPolicy.NextWord else ConfirmPolicy.Delay(2500L),
        minConfidence = minConfidence,
        countSelfCorrections = countSelfCorrections,
        enableVad = enableVad
    )
}

class SettingsRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val THEME = stringPreferencesKey("reading_theme")
        val FONT_SIZE = floatPreferencesKey("mushaf_font_size")
        val TIER = stringPreferencesKey("preferred_tier")
        val CONFIRM_NEXT_WORD = booleanPreferencesKey("confirm_next_word")
        val MIN_CONF = floatPreferencesKey("min_confidence")
        val ENABLE_VAD = booleanPreferencesKey("enable_vad")
        val COUNT_SELF_CORRECTIONS = booleanPreferencesKey("count_self_corrections")
        val HISTORY_JSON = stringPreferencesKey("session_history_json")
    }

    val settingsFlow: Flow<UserSettings> = context.tilawaDataStore.data.map { p ->
        UserSettings(
            readingTheme = ReadingTheme.entries.firstOrNull { it.key == p[Keys.THEME] }
                ?: ReadingTheme.PAPER_LIGHT,
            mushafFontSizeSp = p[Keys.FONT_SIZE] ?: 28f,
            preferredTier = PreferredTier.entries.firstOrNull { it.key == p[Keys.TIER] }
                ?: PreferredTier.AUTO,
            confirmOnNextWord = p[Keys.CONFIRM_NEXT_WORD] ?: false,
            minConfidence = p[Keys.MIN_CONF] ?: 0.6f,
            enableVad = p[Keys.ENABLE_VAD] ?: false,
            countSelfCorrections = p[Keys.COUNT_SELF_CORRECTIONS] ?: false
        )
    }

    val historyFlow: Flow<List<RecitationSessionRecord>> = context.tilawaDataStore.data.map { p ->
        val raw = p[Keys.HISTORY_JSON] ?: return@map emptyList()
        runCatching { json.decodeFromString<List<RecitationSessionRecord>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun updateTheme(theme: ReadingTheme) {
        context.tilawaDataStore.edit { it[Keys.THEME] = theme.key }
    }

    suspend fun updateFontSize(sp: Float) {
        context.tilawaDataStore.edit { it[Keys.FONT_SIZE] = sp.coerceIn(20f, 42f) }
    }

    suspend fun updatePreferredTier(tier: PreferredTier) {
        context.tilawaDataStore.edit { it[Keys.TIER] = tier.key }
    }

    suspend fun updateConfirmOnNextWord(nextWord: Boolean) {
        context.tilawaDataStore.edit { it[Keys.CONFIRM_NEXT_WORD] = nextWord }
    }

    suspend fun updateMinConfidence(value: Float) {
        context.tilawaDataStore.edit { it[Keys.MIN_CONF] = value.coerceIn(0.35f, 0.9f) }
    }

    suspend fun updateEnableVad(enabled: Boolean) {
        context.tilawaDataStore.edit { it[Keys.ENABLE_VAD] = enabled }
    }

    suspend fun appendSessionRecord(record: RecitationSessionRecord) {
        context.tilawaDataStore.edit { prefs ->
            val current = prefs[Keys.HISTORY_JSON]?.let {
                runCatching { json.decodeFromString<List<RecitationSessionRecord>>(it) }.getOrDefault(emptyList())
            }.orEmpty()
            val updated = (listOf(record) + current).take(50)
            prefs[Keys.HISTORY_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun clearHistory() {
        context.tilawaDataStore.edit { it.remove(Keys.HISTORY_JSON) }
    }
}
