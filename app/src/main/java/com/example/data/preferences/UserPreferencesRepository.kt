package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.i18n.AppLanguage
import com.example.ui.theme.AppFontChoice
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "foliodesk_prefs")

data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.PAPER_LIGHT,
    val language: AppLanguage = AppLanguage.UK,
    val readerFont: AppFontChoice = AppFontChoice.NEWSREADER,
    val codeFont: AppFontChoice = AppFontChoice.JETBRAINS_MONO,
    val fontSizeSp: Float = 17f,
    val lineHeightMultiplier: Float = 1.6f,
    val horizontalPaddingDp: Int = 20,
    val textAlignJustify: Boolean = false,
    val readerDimAlpha: Float = 0f,
    val ttsSpeed: Float = 1.0f,
    val preferCloudGemini: Boolean = false,
    // Document embedded & custom font support
    val useDocumentEmbeddedFont: Boolean = true,
    val customImportedFontPath: String? = null,
    // EPUB Reader parity controls
    val readerPagedMode: Boolean = false,
    val readerParagraphIndent: Boolean = true,
    val readerParagraphSpacingDp: Int = 14,
    val readerBoldText: Boolean = false,
    val readerTwoColumnLandscape: Boolean = true,
    val readerKeepScreenOn: Boolean = true,
    val readerVolumeKeyNav: Boolean = true,
    val readerShowMiniStatusBar: Boolean = true,
    val readerAutoScrollSpeed: Float = 1.0f,
    // Smart adaptive PDF defaults
    val pdfAutoCropMargins: Boolean = true,
    val pdfDefaultLayoutMode: String = "auto",
    val pdfScrollMode: Boolean = true,
    // Office Suite complexity mode: false = Simple mobile mode, true = Full Pro Office (Pivot, 55+ formulas, Charts, Word Tables, Slide Studio)
    val officeProMode: Boolean = true
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val LANG = stringPreferencesKey("language")
        val READER_FONT = stringPreferencesKey("reader_font")
        val CODE_FONT = stringPreferencesKey("code_font")
        val FONT_SIZE = floatPreferencesKey("font_size_sp")
        val LINE_HEIGHT = floatPreferencesKey("line_height_mult")
        val PADDING_DP = intPreferencesKey("horizontal_padding_dp")
        val JUSTIFY = booleanPreferencesKey("text_align_justify")
        val DIM_ALPHA = floatPreferencesKey("reader_dim_alpha")
        val TTS_SPEED = floatPreferencesKey("tts_speed")
        val PREFER_CLOUD = booleanPreferencesKey("prefer_cloud_gemini")

        val USE_DOC_FONT = booleanPreferencesKey("use_doc_embedded_font")
        val CUSTOM_FONT_PATH = stringPreferencesKey("custom_imported_font_path")
        val READER_PAGED = booleanPreferencesKey("reader_paged_mode")
        val READER_INDENT = booleanPreferencesKey("reader_para_indent")
        val READER_PARA_SPACE = intPreferencesKey("reader_para_spacing_dp")
        val READER_BOLD = booleanPreferencesKey("reader_bold_text")
        val READER_TWO_COL = booleanPreferencesKey("reader_two_col_landscape")
        val READER_KEEP_ON = booleanPreferencesKey("reader_keep_screen_on")
        val READER_VOL_KEYS = booleanPreferencesKey("reader_volume_key_nav")
        val READER_MINI_BAR = booleanPreferencesKey("reader_show_mini_bar")
        val READER_AUTO_SCROLL = floatPreferencesKey("reader_auto_scroll_speed")
        val PDF_AUTO_CROP = booleanPreferencesKey("pdf_auto_crop_margins")
        val PDF_LAYOUT_MODE = stringPreferencesKey("pdf_default_layout_mode")
        val PDF_SCROLL_MODE = booleanPreferencesKey("pdf_scroll_mode")
        val OFFICE_PRO_MODE = booleanPreferencesKey("office_pro_mode")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { p ->
        UserPreferences(
            themeMode = AppThemeMode.fromId(p[Keys.THEME]),
            language = AppLanguage.fromCode(p[Keys.LANG]),
            readerFont = AppFontChoice.fromId(p[Keys.READER_FONT]),
            codeFont = AppFontChoice.fromId(p[Keys.CODE_FONT] ?: AppFontChoice.JETBRAINS_MONO.id),
            fontSizeSp = p[Keys.FONT_SIZE] ?: 17f,
            lineHeightMultiplier = p[Keys.LINE_HEIGHT] ?: 1.6f,
            horizontalPaddingDp = p[Keys.PADDING_DP] ?: 20,
            textAlignJustify = p[Keys.JUSTIFY] ?: false,
            readerDimAlpha = p[Keys.DIM_ALPHA] ?: 0f,
            ttsSpeed = p[Keys.TTS_SPEED] ?: 1.0f,
            preferCloudGemini = p[Keys.PREFER_CLOUD] ?: false,
            useDocumentEmbeddedFont = p[Keys.USE_DOC_FONT] ?: true,
            customImportedFontPath = p[Keys.CUSTOM_FONT_PATH]?.takeIf { it.isNotBlank() },
            readerPagedMode = p[Keys.READER_PAGED] ?: false,
            readerParagraphIndent = p[Keys.READER_INDENT] ?: true,
            readerParagraphSpacingDp = p[Keys.READER_PARA_SPACE] ?: 14,
            readerBoldText = p[Keys.READER_BOLD] ?: false,
            readerTwoColumnLandscape = p[Keys.READER_TWO_COL] ?: true,
            readerKeepScreenOn = p[Keys.READER_KEEP_ON] ?: true,
            readerVolumeKeyNav = p[Keys.READER_VOL_KEYS] ?: true,
            readerShowMiniStatusBar = p[Keys.READER_MINI_BAR] ?: true,
            readerAutoScrollSpeed = p[Keys.READER_AUTO_SCROLL] ?: 1.0f,
            pdfAutoCropMargins = p[Keys.PDF_AUTO_CROP] ?: true,
            pdfDefaultLayoutMode = p[Keys.PDF_LAYOUT_MODE] ?: "auto",
            pdfScrollMode = p[Keys.PDF_SCROLL_MODE] ?: true,
            officeProMode = p[Keys.OFFICE_PRO_MODE] ?: true
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME] = mode.id }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANG] = language.code }
    }

    suspend fun setReaderFont(font: AppFontChoice) {
        context.dataStore.edit {
            it[Keys.READER_FONT] = font.id
            it[Keys.CUSTOM_FONT_PATH] = ""
        }
    }

    suspend fun setCodeFont(font: AppFontChoice) {
        context.dataStore.edit { it[Keys.CODE_FONT] = font.id }
    }

    suspend fun setFontSize(sizeSp: Float) {
        context.dataStore.edit { it[Keys.FONT_SIZE] = sizeSp.coerceIn(12f, 34f) }
    }

    suspend fun setLineHeight(mult: Float) {
        context.dataStore.edit { it[Keys.LINE_HEIGHT] = mult.coerceIn(1.15f, 2.3f) }
    }

    suspend fun setHorizontalPadding(dp: Int) {
        context.dataStore.edit { it[Keys.PADDING_DP] = dp.coerceIn(8, 44) }
    }

    suspend fun setJustify(justify: Boolean) {
        context.dataStore.edit { it[Keys.JUSTIFY] = justify }
    }

    suspend fun setDimAlpha(alpha: Float) {
        context.dataStore.edit { it[Keys.DIM_ALPHA] = alpha.coerceIn(0f, 0.55f) }
    }

    suspend fun setTtsSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.TTS_SPEED] = speed.coerceIn(0.6f, 2.0f) }
    }

    suspend fun setPreferCloudGemini(cloud: Boolean) {
        context.dataStore.edit { it[Keys.PREFER_CLOUD] = cloud }
    }

    suspend fun setUseDocumentEmbeddedFont(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_DOC_FONT] = enabled }
    }

    suspend fun setCustomImportedFontPath(path: String?) {
        context.dataStore.edit { it[Keys.CUSTOM_FONT_PATH] = path.orEmpty() }
    }

    suspend fun setReaderPagedMode(paged: Boolean) {
        context.dataStore.edit { it[Keys.READER_PAGED] = paged }
    }

    suspend fun setReaderParagraphIndent(indent: Boolean) {
        context.dataStore.edit { it[Keys.READER_INDENT] = indent }
    }

    suspend fun setReaderParagraphSpacing(dp: Int) {
        context.dataStore.edit { it[Keys.READER_PARA_SPACE] = dp.coerceIn(4, 32) }
    }

    suspend fun setReaderBoldText(bold: Boolean) {
        context.dataStore.edit { it[Keys.READER_BOLD] = bold }
    }

    suspend fun setReaderTwoColumnLandscape(enabled: Boolean) {
        context.dataStore.edit { it[Keys.READER_TWO_COL] = enabled }
    }

    suspend fun setReaderKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.READER_KEEP_ON] = enabled }
    }

    suspend fun setReaderVolumeKeyNav(enabled: Boolean) {
        context.dataStore.edit { it[Keys.READER_VOL_KEYS] = enabled }
    }

    suspend fun setReaderShowMiniStatusBar(enabled: Boolean) {
        context.dataStore.edit { it[Keys.READER_MINI_BAR] = enabled }
    }

    suspend fun setReaderAutoScrollSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.READER_AUTO_SCROLL] = speed.coerceIn(0.3f, 3.0f) }
    }

    suspend fun setPdfAutoCropMargins(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PDF_AUTO_CROP] = enabled }
    }

    suspend fun setPdfDefaultLayoutMode(modeId: String) {
        context.dataStore.edit { it[Keys.PDF_LAYOUT_MODE] = modeId }
    }

    suspend fun setPdfScrollMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PDF_SCROLL_MODE] = enabled }
    }

    suspend fun setOfficeProMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.OFFICE_PRO_MODE] = enabled }
    }
}
