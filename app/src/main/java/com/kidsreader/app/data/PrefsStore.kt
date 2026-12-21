package com.kidsreader.app.data

import android.content.Context
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kidsreader.app.ai.AiConfig
import com.kidsreader.app.core.model.IpaAccent
import com.kidsreader.app.core.model.ReadingSettings
import com.kidsreader.app.core.model.ReadingTheme
import com.kidsreader.app.core.tts.TtsPlayer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "kids_prefs")

/** 轻量配置存储：当前字库 ID、AI 非敏感配置、阅读偏好（API Key 不在这里，走 SecureKeyStore）。 */
class PrefsStore(context: Context) {

    private val appContext = context.applicationContext

    val activeLibraryId: Flow<String?> =
        appContext.dataStore.data.map { it[KEY_ACTIVE_LIBRARY] }

    suspend fun setActiveLibraryId(id: String?) {
        appContext.dataStore.edit { prefs ->
            if (id == null) prefs.remove(KEY_ACTIVE_LIBRARY) else prefs[KEY_ACTIVE_LIBRARY] = id
        }
    }

    val aiConfig: Flow<AiConfig> = appContext.dataStore.data.map { prefs ->
        AiConfig(
            baseUrl = prefs[KEY_AI_BASE_URL] ?: "",
            model = prefs[KEY_AI_MODEL] ?: "",
            temperature = prefs[KEY_AI_TEMPERATURE] ?: DEFAULT_TEMPERATURE,
        )
    }

    suspend fun saveAiConfig(config: AiConfig) {
        appContext.dataStore.edit { prefs ->
            prefs[KEY_AI_BASE_URL] = config.baseUrl.trim()
            prefs[KEY_AI_MODEL] = config.model.trim()
            prefs[KEY_AI_TEMPERATURE] = config.temperature
        }
    }

    // ---------- 阅读偏好 ----------

    val readingSettings: Flow<ReadingSettings> = appContext.dataStore.data.map { prefs ->
        ReadingSettings(
            fontSizeSp = prefs[KEY_READ_FONT_SIZE] ?: ReadingSettings.DEFAULT_FONT_SIZE_SP,
            annotationScale = prefs[KEY_READ_ANNOTATION_SCALE] ?: ReadingSettings.DEFAULT_ANNOTATION_SCALE,
            lineHeight = prefs[KEY_READ_LINE_HEIGHT] ?: ReadingSettings.DEFAULT_LINE_HEIGHT,
            letterSpacingSp = prefs[KEY_READ_LETTER_SPACING] ?: ReadingSettings.DEFAULT_LETTER_SPACING_SP,
            paragraphSpacingSp = prefs[KEY_READ_PARAGRAPH_SPACING] ?: ReadingSettings.DEFAULT_PARAGRAPH_SPACING_SP,
            marginHorizontalDp = prefs[KEY_READ_MARGIN] ?: ReadingSettings.DEFAULT_MARGIN_DP,
            theme = prefs[KEY_READ_THEME]?.let { name ->
                ReadingTheme.entries.firstOrNull { it.name == name }
            } ?: ReadingTheme.LIGHT,
        ).clamped()
    }

    suspend fun saveReadingSettings(settings: ReadingSettings) {
        val s = settings.clamped()
        appContext.dataStore.edit { prefs ->
            prefs[KEY_READ_FONT_SIZE] = s.fontSizeSp
            prefs[KEY_READ_ANNOTATION_SCALE] = s.annotationScale
            prefs[KEY_READ_LINE_HEIGHT] = s.lineHeight
            prefs[KEY_READ_LETTER_SPACING] = s.letterSpacingSp
            prefs[KEY_READ_PARAGRAPH_SPACING] = s.paragraphSpacingSp
            prefs[KEY_READ_MARGIN] = s.marginHorizontalDp
            prefs[KEY_READ_THEME] = s.theme.name
        }
    }

    val ipaAccent: Flow<IpaAccent> = appContext.dataStore.data.map { prefs ->
        prefs[KEY_IPA_ACCENT]?.let { name ->
            IpaAccent.entries.firstOrNull { it.name == name }
        } ?: IpaAccent.AMERICAN
    }

    suspend fun saveIpaAccent(accent: IpaAccent) {
        appContext.dataStore.edit { prefs ->
            prefs[KEY_IPA_ACCENT] = accent.name
        }
    }

    // ---------- 朗读偏好（系统 TTS 语速/音调） ----------

    val ttsRate: Flow<Float> = appContext.dataStore.data.map { prefs ->
        (prefs[KEY_TTS_RATE] ?: TtsPlayer.DEFAULT_RATE)
            .coerceIn(TtsPlayer.MIN_RATE, TtsPlayer.MAX_RATE)
    }

    suspend fun saveTtsRate(rate: Float) {
        appContext.dataStore.edit { prefs ->
            prefs[KEY_TTS_RATE] = rate.coerceIn(TtsPlayer.MIN_RATE, TtsPlayer.MAX_RATE)
        }
    }

    val ttsPitch: Flow<Float> = appContext.dataStore.data.map { prefs ->
        (prefs[KEY_TTS_PITCH] ?: TtsPlayer.DEFAULT_PITCH)
            .coerceIn(TtsPlayer.MIN_RATE, TtsPlayer.MAX_RATE)
    }

    suspend fun saveTtsPitch(pitch: Float) {
        appContext.dataStore.edit { prefs ->
            prefs[KEY_TTS_PITCH] = pitch.coerceIn(TtsPlayer.MIN_RATE, TtsPlayer.MAX_RATE)
        }
    }

    private companion object {
        val KEY_ACTIVE_LIBRARY = stringPreferencesKey("active_library_id")
        val KEY_AI_BASE_URL = stringPreferencesKey("ai_base_url")
        val KEY_AI_MODEL = stringPreferencesKey("ai_model")
        val KEY_AI_TEMPERATURE = doublePreferencesKey("ai_temperature")
        const val DEFAULT_TEMPERATURE = 0.8

        val KEY_READ_FONT_SIZE = floatPreferencesKey("read_font_size_sp")
        val KEY_READ_ANNOTATION_SCALE = floatPreferencesKey("read_annotation_scale")
        val KEY_READ_LINE_HEIGHT = floatPreferencesKey("read_line_height")
        val KEY_READ_LETTER_SPACING = floatPreferencesKey("read_letter_spacing_sp")
        val KEY_READ_PARAGRAPH_SPACING = floatPreferencesKey("read_paragraph_spacing_sp")
        val KEY_READ_MARGIN = floatPreferencesKey("read_margin_dp")
        val KEY_READ_THEME = stringPreferencesKey("read_theme")
        val KEY_IPA_ACCENT = stringPreferencesKey("ipa_accent")
        val KEY_TTS_RATE = floatPreferencesKey("tts_rate")
        val KEY_TTS_PITCH = floatPreferencesKey("tts_pitch")
    }
}
