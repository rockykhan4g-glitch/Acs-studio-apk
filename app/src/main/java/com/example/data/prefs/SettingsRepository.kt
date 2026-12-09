package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppLanguage
import com.example.model.BuildMode
import com.example.model.IdeSettings
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "acs_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FONT_SIZE = intPreferencesKey("editor_font_size")
        val SDK_PATH = stringPreferencesKey("sdk_path")
        val JDK_PATH = stringPreferencesKey("jdk_path")
        val BUILD_MODE = stringPreferencesKey("build_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val REMOTE_BUILD_URL = stringPreferencesKey("remote_build_url")
        val AUTO_INDENT = booleanPreferencesKey("auto_indent")
        val WORD_WRAP = booleanPreferencesKey("word_wrap")
        val KEYSTORE_ALIAS = stringPreferencesKey("active_keystore_alias")
    }

    val settingsFlow: Flow<IdeSettings> = context.settingsDataStore.data.map { prefs ->
        val defaultSdk = "${context.filesDir.absolutePath}/toolchain/android-sdk-36"
        val defaultJdk = "${context.filesDir.absolutePath}/toolchain/jdk-17"
        IdeSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DARK,
            editorFontSizeSp = (prefs[Keys.FONT_SIZE] ?: 14).coerceIn(10, 24),
            sdkPath = prefs[Keys.SDK_PATH] ?: defaultSdk,
            jdkPath = prefs[Keys.JDK_PATH] ?: defaultJdk,
            buildMode = prefs[Keys.BUILD_MODE]?.let { runCatching { BuildMode.valueOf(it) }.getOrNull() }
                ?: BuildMode.DEBUG,
            language = prefs[Keys.LANGUAGE]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.BILINGUAL,
            remoteBuildUrl = prefs[Keys.REMOTE_BUILD_URL] ?: "",
            autoIndent = prefs[Keys.AUTO_INDENT] ?: true,
            wordWrap = prefs[Keys.WORD_WRAP] ?: false,
            activeKeystoreAlias = prefs[Keys.KEYSTORE_ALIAS] ?: "acs_debug"
        )
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateFontSize(sizeSp: Int) {
        context.settingsDataStore.edit { it[Keys.FONT_SIZE] = sizeSp.coerceIn(10, 24) }
    }

    suspend fun updateLanguage(language: AppLanguage) {
        context.settingsDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun updateBuildMode(mode: BuildMode) {
        context.settingsDataStore.edit { it[Keys.BUILD_MODE] = mode.name }
    }

    suspend fun updateAutoIndent(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_INDENT] = enabled }
    }

    suspend fun updateWordWrap(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.WORD_WRAP] = enabled }
    }

    suspend fun updateSdkPath(path: String) {
        context.settingsDataStore.edit { it[Keys.SDK_PATH] = path.trim() }
    }

    suspend fun updateJdkPath(path: String) {
        context.settingsDataStore.edit { it[Keys.JDK_PATH] = path.trim() }
    }

    suspend fun updateRemoteBuildUrl(url: String) {
        context.settingsDataStore.edit { it[Keys.REMOTE_BUILD_URL] = url.trim() }
    }

    suspend fun updateActiveKeystoreAlias(alias: String) {
        context.settingsDataStore.edit { it[Keys.KEYSTORE_ALIAS] = alias.trim() }
    }
}
