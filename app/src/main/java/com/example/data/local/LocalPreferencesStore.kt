package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.SanFlixThemePreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray

private val Context.sanFlixDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sanflix_pro_preferences"
)

data class LocalAppPreferences(
    val selectedTheme: SanFlixThemePreset = SanFlixThemePreset.CRIMSON_BLACK,
    val hasCompletedThemeOnboarding: Boolean = false,
    val freeEnhanceUsed: Boolean = false,
    val enhanceExpiryTimestamp: Long = 0L,
    val dataSaverEnabled: Boolean = false,
    val kidsModeEnabled: Boolean = false,
    val pushNotificationsEnabled: Boolean = true,
    val hasPromptedNotificationPermission: Boolean = false,
    val lastSeenNotificationAt: Long = 0L,
    val lastDailyInterstitialAt: Long = 0L,
    val sessionUnlocked: Boolean = false,
    val lastAppBackgroundAt: Long = 0L,
    val adultHubPin: String = "",
    val recentSearches: List<String> = emptyList(),
    val recentInterestTags: List<String> = emptyList(),
    val tmdbApiKeyOverride: String = ""
)

class LocalPreferencesStore(private val context: Context) {

    private object Keys {
        val SELECTED_THEME = stringPreferencesKey("selected_theme")
        val THEME_ONBOARDING_DONE = booleanPreferencesKey("has_completed_theme_onboarding")
        val FREE_ENHANCE_USED = booleanPreferencesKey("free_enhance_used")
        val ENHANCE_EXPIRY_TIMESTAMP = longPreferencesKey("enhance_expiry_timestamp")
        val DATA_SAVER_ENABLED = booleanPreferencesKey("data_saver_enabled")
        val KIDS_MODE_ENABLED = booleanPreferencesKey("kids_mode_enabled")
        val PUSH_NOTIFICATIONS_ENABLED = booleanPreferencesKey("push_notifications_enabled")
        val NOTIFICATION_PERMISSION_PROMPTED = booleanPreferencesKey("notification_permission_prompted")
        val LAST_SEEN_NOTIFICATION_AT = longPreferencesKey("last_seen_notification_at")
        val LAST_DAILY_INTERSTITIAL_AT = longPreferencesKey("last_daily_interstitial_at")
        val SESSION_UNLOCKED = booleanPreferencesKey("session_unlocked")
        val LAST_APP_BACKGROUND_AT = longPreferencesKey("last_app_background_at")
        val ADULT_HUB_PIN = stringPreferencesKey("adult_hub_pin")
        val RECENT_SEARCHES_JSON = stringPreferencesKey("recent_searches_json")
        val RECENT_INTEREST_TAGS_JSON = stringPreferencesKey("recent_interest_tags_json")
        val TMDB_API_KEY_OVERRIDE = stringPreferencesKey("tmdb_api_key_override")
    }

    val preferencesFlow: Flow<LocalAppPreferences> = context.sanFlixDataStore.data.map { prefs ->
        LocalAppPreferences(
            selectedTheme = SanFlixThemePreset.fromId(prefs[Keys.SELECTED_THEME]),
            hasCompletedThemeOnboarding = prefs[Keys.THEME_ONBOARDING_DONE] ?: false,
            freeEnhanceUsed = prefs[Keys.FREE_ENHANCE_USED] ?: false,
            enhanceExpiryTimestamp = prefs[Keys.ENHANCE_EXPIRY_TIMESTAMP] ?: 0L,
            dataSaverEnabled = prefs[Keys.DATA_SAVER_ENABLED] ?: false,
            kidsModeEnabled = prefs[Keys.KIDS_MODE_ENABLED] ?: false,
            pushNotificationsEnabled = prefs[Keys.PUSH_NOTIFICATIONS_ENABLED] ?: true,
            hasPromptedNotificationPermission = prefs[Keys.NOTIFICATION_PERMISSION_PROMPTED] ?: false,
            lastSeenNotificationAt = prefs[Keys.LAST_SEEN_NOTIFICATION_AT] ?: 0L,
            lastDailyInterstitialAt = prefs[Keys.LAST_DAILY_INTERSTITIAL_AT] ?: 0L,
            sessionUnlocked = prefs[Keys.SESSION_UNLOCKED] ?: false,
            lastAppBackgroundAt = prefs[Keys.LAST_APP_BACKGROUND_AT] ?: 0L,
            adultHubPin = prefs[Keys.ADULT_HUB_PIN] ?: "",
            recentSearches = decodeStringList(prefs[Keys.RECENT_SEARCHES_JSON]),
            recentInterestTags = decodeStringList(prefs[Keys.RECENT_INTEREST_TAGS_JSON]),
            tmdbApiKeyOverride = prefs[Keys.TMDB_API_KEY_OVERRIDE] ?: ""
        )
    }

    suspend fun setSelectedTheme(preset: SanFlixThemePreset) {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.SELECTED_THEME] = preset.id
        }
    }

    suspend fun completeThemeOnboarding(preset: SanFlixThemePreset) {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.SELECTED_THEME] = preset.id
            prefs[Keys.THEME_ONBOARDING_DONE] = true
        }
    }

    suspend fun markFirstFreeEnhanceUsed() {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.FREE_ENHANCE_USED] = true
        }
    }

    suspend fun grant24HourEnhancePass(nowMillis: Long = System.currentTimeMillis()) {
        val expiry = nowMillis + 24L * 60L * 60L * 1000L
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.FREE_ENHANCE_USED] = true
            prefs[Keys.ENHANCE_EXPIRY_TIMESTAMP] = expiry
        }
    }

    suspend fun setDataSaverEnabled(enabled: Boolean) {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.DATA_SAVER_ENABLED] = enabled
        }
    }

    suspend fun setKidsModeEnabled(enabled: Boolean) {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.KIDS_MODE_ENABLED] = enabled
        }
    }

    suspend fun setPushNotificationsEnabled(enabled: Boolean) {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.PUSH_NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun markNotificationPermissionPrompted() {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.NOTIFICATION_PERMISSION_PROMPTED] = true
        }
    }

    suspend fun markNotificationsSeen(timestampMillis: Long = System.currentTimeMillis()) {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.LAST_SEEN_NOTIFICATION_AT] = timestampMillis
        }
    }

    suspend fun recordDailyInterstitialShown(timestampMillis: Long = System.currentTimeMillis()) {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.LAST_DAILY_INTERSTITIAL_AT] = timestampMillis
        }
    }

    suspend fun setSessionUnlocked(unlocked: Boolean) {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.SESSION_UNLOCKED] = unlocked
            if (unlocked) {
                prefs[Keys.LAST_APP_BACKGROUND_AT] = 0L
                prefs[Keys.LAST_DAILY_INTERSTITIAL_AT] = System.currentTimeMillis()
            }
        }
    }

    suspend fun recordAppBackgrounded(timestampMillis: Long = System.currentTimeMillis()) {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.LAST_APP_BACKGROUND_AT] = timestampMillis
        }
    }

    suspend fun setAdultHubPin(pin: String) {
        context.sanFlixDataStore.edit { prefs ->
            prefs[Keys.ADULT_HUB_PIN] = pin.filter { it.isDigit() }.take(4)
        }
    }

    suspend fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        context.sanFlixDataStore.edit { prefs ->
            val current = decodeStringList(prefs[Keys.RECENT_SEARCHES_JSON])
            val updated = (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) })
                .take(10)
            prefs[Keys.RECENT_SEARCHES_JSON] = encodeStringList(updated)
        }
    }

    suspend fun clearRecentSearches() {
        context.sanFlixDataStore.edit { prefs ->
            prefs.remove(Keys.RECENT_SEARCHES_JSON)
        }
    }

    suspend fun recordInterestTags(tags: List<String>) {
        val cleanTags = tags.map { it.trim() }.filter { it.length >= 2 }
        if (cleanTags.isEmpty()) return
        context.sanFlixDataStore.edit { prefs ->
            val current = decodeStringList(prefs[Keys.RECENT_INTEREST_TAGS_JSON])
            val merged = (cleanTags + current.filter { existing ->
                cleanTags.none { it.equals(existing, ignoreCase = true) }
            }).take(24)
            prefs[Keys.RECENT_INTEREST_TAGS_JSON] = encodeStringList(merged)
        }
    }

    suspend fun setTmdbApiKeyOverride(apiKey: String) {
        context.sanFlixDataStore.edit { prefs ->
            val clean = apiKey.trim()
            if (clean.isEmpty()) {
                prefs.remove(Keys.TMDB_API_KEY_OVERRIDE)
            } else {
                prefs[Keys.TMDB_API_KEY_OVERRIDE] = clean
            }
        }
    }

    private fun decodeStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotBlank()) add(value)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeStringList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }
}
