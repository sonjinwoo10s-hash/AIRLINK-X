package com.example.airlinkx.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.airlinkx.core.domain.AppLanguage
import com.example.airlinkx.core.domain.AppThemeMode
import com.example.airlinkx.core.domain.LinoVoiceStyle
import com.example.airlinkx.core.domain.PowerMode
import com.example.airlinkx.core.domain.UserPreferencesState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.airLinkDataStore: DataStore<Preferences> by preferencesDataStore(name = "airlinkx_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val ACTIVE_PROFILE_ID = longPreferencesKey("active_profile_id")
        val POWER_MODE = stringPreferencesKey("power_mode")
        val GESTURE_SENSITIVITY = floatPreferencesKey("gesture_sensitivity")
        val GESTURE_COOLDOWN_MS = longPreferencesKey("gesture_cooldown_ms")
        val SCROLL_SENSITIVITY = floatPreferencesKey("scroll_sensitivity")
        val POINTER_SPEED = floatPreferencesKey("pointer_speed")
        val DIAGNOSTIC_OVERLAY = booleanPreferencesKey("diagnostic_overlay")
        val SHOW_AIR_POINTER = booleanPreferencesKey("show_air_pointer")
        val AUTO_ACCEPT_TRUSTED = booleanPreferencesKey("auto_accept_trusted")
        val LOW_POWER_FPS_CAP = intPreferencesKey("low_power_fps_cap")
        val PERFORMANCE_FPS_CAP = intPreferencesKey("performance_fps_cap")
        val LINO_BACKGROUND_ENABLED = booleanPreferencesKey("lino_background_enabled")
        val LINO_PAUSED = booleanPreferencesKey("lino_paused")
        val LINO_WAKE_WORD = stringPreferencesKey("lino_wake_word")
        val LINO_TTS_ENABLED = booleanPreferencesKey("lino_tts_enabled")
        val LINO_VOICE_STYLE = stringPreferencesKey("lino_voice_style")
        val LINO_TTS_VOICE_NAME = stringPreferencesKey("lino_tts_voice_name")
        val LINO_TTS_SPEECH_RATE = floatPreferencesKey("lino_tts_speech_rate")
        val LINO_TTS_PITCH = floatPreferencesKey("lino_tts_pitch")
        val LINO_CONFIRM_SENSITIVE = booleanPreferencesKey("lino_confirm_sensitive")
        val LINO_RESUME_ON_BOOT = booleanPreferencesKey("lino_resume_on_boot")
        val LINO_CONFIDENCE_THRESHOLD = floatPreferencesKey("lino_confidence_threshold")
    }

    val preferencesFlow: Flow<UserPreferencesState> = context.airLinkDataStore.data.map { prefs ->
        val lang = prefs[Keys.LANGUAGE]?.let { code ->
            AppLanguage.entries.firstOrNull { it.code == code }
        } ?: AppLanguage.ENGLISH
        val power = prefs[Keys.POWER_MODE]?.let { name ->
            runCatching { PowerMode.valueOf(name) }.getOrNull()
        } ?: PowerMode.BALANCED

        val theme = prefs[Keys.THEME_MODE]?.let { name ->
            runCatching { AppThemeMode.valueOf(name) }.getOrNull()
        } ?: AppThemeMode.DARK
        val voiceStyle = prefs[Keys.LINO_VOICE_STYLE]?.let { name ->
            runCatching { LinoVoiceStyle.valueOf(name) }.getOrNull()
        } ?: LinoVoiceStyle.SYSTEM_DEFAULT

        UserPreferencesState(
            language = lang,
            themeMode = theme,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID] ?: 1L,
            powerMode = power,
            gestureSensitivity = prefs[Keys.GESTURE_SENSITIVITY] ?: 0.72f,
            gestureCooldownMs = prefs[Keys.GESTURE_COOLDOWN_MS] ?: 900L,
            scrollSensitivity = prefs[Keys.SCROLL_SENSITIVITY] ?: 1.0f,
            pointerSpeed = prefs[Keys.POINTER_SPEED] ?: 1.25f,
            showDiagnosticOverlay = prefs[Keys.DIAGNOSTIC_OVERLAY] ?: true,
            showAirPointer = prefs[Keys.SHOW_AIR_POINTER] ?: true,
            autoAcceptTrustedDevices = prefs[Keys.AUTO_ACCEPT_TRUSTED] ?: false,
            lowPowerFpsCap = prefs[Keys.LOW_POWER_FPS_CAP] ?: 12,
            performanceFpsCap = prefs[Keys.PERFORMANCE_FPS_CAP] ?: 30,
            linoBackgroundEnabled = prefs[Keys.LINO_BACKGROUND_ENABLED] ?: false,
            linoPaused = prefs[Keys.LINO_PAUSED] ?: false,
            linoWakeWord = prefs[Keys.LINO_WAKE_WORD]?.takeIf { it.isNotBlank() } ?: "LINO",
            linoTtsEnabled = prefs[Keys.LINO_TTS_ENABLED] ?: true,
            linoVoiceStyle = voiceStyle,
            linoTtsVoiceName = prefs[Keys.LINO_TTS_VOICE_NAME] ?: "",
            linoTtsSpeechRate = prefs[Keys.LINO_TTS_SPEECH_RATE] ?: 1.0f,
            linoTtsPitch = prefs[Keys.LINO_TTS_PITCH] ?: 1.0f,
            linoConfirmSensitive = prefs[Keys.LINO_CONFIRM_SENSITIVE] ?: true,
            linoResumeOnBoot = prefs[Keys.LINO_RESUME_ON_BOOT] ?: false,
            linoConfidenceThreshold = prefs[Keys.LINO_CONFIDENCE_THRESHOLD] ?: 0.55f
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.airLinkDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.airLinkDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.airLinkDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setActiveProfileId(profileId: Long) {
        context.airLinkDataStore.edit { it[Keys.ACTIVE_PROFILE_ID] = profileId }
    }

    suspend fun setPowerMode(mode: PowerMode) {
        context.airLinkDataStore.edit { it[Keys.POWER_MODE] = mode.name }
    }

    suspend fun setGestureSensitivity(value: Float) {
        context.airLinkDataStore.edit { it[Keys.GESTURE_SENSITIVITY] = value.coerceIn(0.35f, 0.95f) }
    }

    suspend fun setGestureCooldownMs(ms: Long) {
        context.airLinkDataStore.edit { it[Keys.GESTURE_COOLDOWN_MS] = ms.coerceIn(250L, 3000L) }
    }

    suspend fun setScrollSensitivity(value: Float) {
        context.airLinkDataStore.edit { it[Keys.SCROLL_SENSITIVITY] = value.coerceIn(0.4f, 2.5f) }
    }

    suspend fun setPointerSpeed(value: Float) {
        context.airLinkDataStore.edit { it[Keys.POINTER_SPEED] = value.coerceIn(0.5f, 3.0f) }
    }

    suspend fun setDiagnosticOverlay(enabled: Boolean) {
        context.airLinkDataStore.edit { it[Keys.DIAGNOSTIC_OVERLAY] = enabled }
    }

    suspend fun setShowAirPointer(enabled: Boolean) {
        context.airLinkDataStore.edit { it[Keys.SHOW_AIR_POINTER] = enabled }
    }

    suspend fun setAutoAcceptTrusted(enabled: Boolean) {
        context.airLinkDataStore.edit { it[Keys.AUTO_ACCEPT_TRUSTED] = enabled }
    }

    suspend fun setLinoBackgroundEnabled(enabled: Boolean) {
        context.airLinkDataStore.edit {
            it[Keys.LINO_BACKGROUND_ENABLED] = enabled
            if (!enabled) it[Keys.LINO_PAUSED] = false
        }
    }

    suspend fun setLinoPaused(paused: Boolean) {
        context.airLinkDataStore.edit { it[Keys.LINO_PAUSED] = paused }
    }

    suspend fun setLinoWakeWord(wakeWord: String) {
        val sanitized = wakeWord.trim().take(24).ifBlank { "LINO" }
        context.airLinkDataStore.edit { it[Keys.LINO_WAKE_WORD] = sanitized }
    }

    suspend fun setLinoTtsEnabled(enabled: Boolean) {
        context.airLinkDataStore.edit { it[Keys.LINO_TTS_ENABLED] = enabled }
    }

    suspend fun setLinoVoiceStyle(style: LinoVoiceStyle) {
        context.airLinkDataStore.edit { it[Keys.LINO_VOICE_STYLE] = style.name }
    }

    suspend fun setLinoTtsVoiceName(voiceName: String) {
        context.airLinkDataStore.edit { it[Keys.LINO_TTS_VOICE_NAME] = voiceName.trim() }
    }

    suspend fun setLinoTtsSpeechRate(rate: Float) {
        context.airLinkDataStore.edit { it[Keys.LINO_TTS_SPEECH_RATE] = rate.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setLinoTtsPitch(pitch: Float) {
        context.airLinkDataStore.edit { it[Keys.LINO_TTS_PITCH] = pitch.coerceIn(0.6f, 1.6f) }
    }

    suspend fun setLinoConfirmSensitive(enabled: Boolean) {
        context.airLinkDataStore.edit { it[Keys.LINO_CONFIRM_SENSITIVE] = enabled }
    }

    suspend fun setLinoResumeOnBoot(enabled: Boolean) {
        context.airLinkDataStore.edit { it[Keys.LINO_RESUME_ON_BOOT] = enabled }
    }

    suspend fun setLinoConfidenceThreshold(value: Float) {
        context.airLinkDataStore.edit { it[Keys.LINO_CONFIDENCE_THRESHOLD] = value.coerceIn(0.35f, 0.85f) }
    }
}
