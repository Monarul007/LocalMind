package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.InferenceBackend
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "localmind_settings")

data class UserSettings(
    val selectedModelId: String = "gemma-4-e2b",
    val customModelPath: String? = null,
    val backend: InferenceBackend = InferenceBackend.GPU,
    val temperature: Double = 0.7,
    val topP: Double = 0.95,
    val topK: Int = 40,
    val maxTokens: Int = 2048,
    val enableThinking: Boolean = true,
    val speakResponses: Boolean = false,
    val themePreference: ThemePreference = ThemePreference.DARK
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
        val CUSTOM_MODEL_PATH = stringPreferencesKey("custom_model_path")
        val BACKEND = stringPreferencesKey("backend")
        val TEMPERATURE = doublePreferencesKey("temperature")
        val TOP_P = doublePreferencesKey("top_p")
        val TOP_K = intPreferencesKey("top_k")
        val MAX_TOKENS = intPreferencesKey("max_tokens")
        val ENABLE_THINKING = booleanPreferencesKey("enable_thinking")
        val SPEAK_RESPONSES = booleanPreferencesKey("speak_responses")
        val THEME_PREF = stringPreferencesKey("theme_pref")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            selectedModelId = prefs[Keys.SELECTED_MODEL_ID] ?: "gemma-4-e2b",
            customModelPath = prefs[Keys.CUSTOM_MODEL_PATH],
            backend = prefs[Keys.BACKEND]?.let { name ->
                InferenceBackend.entries.firstOrNull { it.name == name }
            } ?: InferenceBackend.GPU,
            temperature = prefs[Keys.TEMPERATURE] ?: 0.7,
            topP = prefs[Keys.TOP_P] ?: 0.95,
            topK = prefs[Keys.TOP_K] ?: 40,
            maxTokens = prefs[Keys.MAX_TOKENS] ?: 2048,
            enableThinking = prefs[Keys.ENABLE_THINKING] ?: true,
            speakResponses = prefs[Keys.SPEAK_RESPONSES] ?: false,
            themePreference = prefs[Keys.THEME_PREF]?.let { name ->
                ThemePreference.entries.firstOrNull { it.name == name }
            } ?: ThemePreference.DARK
        )
    }

    suspend fun setSelectedModel(modelId: String, customPath: String? = null) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SELECTED_MODEL_ID] = modelId
            if (customPath != null) {
                prefs[Keys.CUSTOM_MODEL_PATH] = customPath
            } else if (modelId != "custom") {
                prefs.remove(Keys.CUSTOM_MODEL_PATH)
            }
        }
    }

    suspend fun setBackend(backend: InferenceBackend) {
        context.dataStore.edit { it[Keys.BACKEND] = backend.name }
    }

    suspend fun setSampling(temperature: Double, topP: Double, topK: Int, maxTokens: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TEMPERATURE] = temperature.coerceIn(0.0, 2.0)
            prefs[Keys.TOP_P] = topP.coerceIn(0.1, 1.0)
            prefs[Keys.TOP_K] = topK.coerceIn(1, 200)
            prefs[Keys.MAX_TOKENS] = maxTokens.coerceIn(256, 8192)
        }
    }

    suspend fun setEnableThinking(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ENABLE_THINKING] = enabled }
    }

    suspend fun setSpeakResponses(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPEAK_RESPONSES] = enabled }
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME_PREF] = theme.name }
    }
}
