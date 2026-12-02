package com.zairvek.zaircut.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.dataStore by preferencesDataStore("zaircut_settings")

enum class ThemeMode { SYSTEM, DARK, LIGHT }
enum class AppLanguage(val tag: String) { SYSTEM(""), ES("es"), EN("en") }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val previewShortSide: Int = 720,
    val autosaveSeconds: Int = 15,
    val copyImports: Boolean = false,
    val defaultAspect: String = "9:16",
    val exportShortSide: Int = 1080,
    val exportFps: Int = 30,
    val exportHevc: Boolean = false,
    val exportFolderUri: String? = null,
    val webdavUrl: String = "",
    val webdavUser: String = "",
    val proxyUrl: String = "",
    val largeText: Boolean = false,
    val showHints: Boolean = true,
    val aiConsentShown: Boolean = false,
    val watermarkText: String = "",
)

class SettingsRepo(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val language = stringPreferencesKey("language")
        val preview = intPreferencesKey("preview_short_side")
        val autosave = intPreferencesKey("autosave_seconds")
        val copyImports = booleanPreferencesKey("copy_imports")
        val aspect = stringPreferencesKey("default_aspect")
        val exportShort = intPreferencesKey("export_short")
        val exportFps = intPreferencesKey("export_fps")
        val exportHevc = booleanPreferencesKey("export_hevc")
        val exportFolder = stringPreferencesKey("export_folder")
        val webdavUrl = stringPreferencesKey("webdav_url")
        val webdavUser = stringPreferencesKey("webdav_user")
        val proxyUrl = stringPreferencesKey("proxy_url")
        val largeText = booleanPreferencesKey("large_text")
        val hints = booleanPreferencesKey("hints")
        val aiConsent = booleanPreferencesKey("ai_consent")
        val watermark = stringPreferencesKey("watermark_text")
    }

    val flow: Flow<AppSettings> = context.dataStore.data.map { p -> read(p) }

    private fun read(p: Preferences) = AppSettings(
        theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
        language = p[K.language]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() } ?: AppLanguage.SYSTEM,
        previewShortSide = p[K.preview] ?: 720,
        autosaveSeconds = p[K.autosave] ?: 15,
        copyImports = p[K.copyImports] ?: false,
        defaultAspect = p[K.aspect] ?: "9:16",
        exportShortSide = p[K.exportShort] ?: 1080,
        exportFps = p[K.exportFps] ?: 30,
        exportHevc = p[K.exportHevc] ?: false,
        exportFolderUri = p[K.exportFolder],
        webdavUrl = p[K.webdavUrl] ?: "",
        webdavUser = p[K.webdavUser] ?: "",
        proxyUrl = p[K.proxyUrl] ?: "",
        largeText = p[K.largeText] ?: false,
        showHints = p[K.hints] ?: true,
        aiConsentShown = p[K.aiConsent] ?: false,
        watermarkText = p[K.watermark] ?: "",
    )

    suspend fun update(f: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val n = f(read(p))
            p[K.theme] = n.theme.name; p[K.language] = n.language.name; p[K.preview] = n.previewShortSide
            p[K.autosave] = n.autosaveSeconds; p[K.copyImports] = n.copyImports; p[K.aspect] = n.defaultAspect
            p[K.exportShort] = n.exportShortSide; p[K.exportFps] = n.exportFps; p[K.exportHevc] = n.exportHevc
            if (n.exportFolderUri != null) p[K.exportFolder] = n.exportFolderUri else p.remove(K.exportFolder)
            p[K.webdavUrl] = n.webdavUrl; p[K.webdavUser] = n.webdavUser; p[K.proxyUrl] = n.proxyUrl
            p[K.largeText] = n.largeText; p[K.hints] = n.showHints; p[K.aiConsent] = n.aiConsentShown; p[K.watermark] = n.watermarkText
        }
    }
}

/**
 * Claves de servicios externos y contraseñas, cifradas con una clave del Android Keystore
 * (AES-GCM, no exportable). Nunca se escriben en registros ni se incluyen en la APK.
 */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("zaircut_secrets", Context.MODE_PRIVATE)
    private val alias = "zaircut_secrets_v1"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return gen.generateKey()
    }

    fun put(name: String, value: String?) {
        if (value.isNullOrEmpty()) { prefs.edit().remove(name).apply(); return }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val enc = c.doFinal(value.toByteArray())
        prefs.edit().putString(name, Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(enc, Base64.NO_WRAP)).apply()
    }

    fun get(name: String): String? {
        val s = prefs.getString(name, null) ?: return null
        return runCatching {
            val (iv, data) = s.split(":").let { Base64.decode(it[0], Base64.NO_WRAP) to Base64.decode(it[1], Base64.NO_WRAP) }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(c.doFinal(data))
        }.getOrNull()
    }

    fun has(name: String) = prefs.contains(name)
    fun remove(name: String) = prefs.edit().remove(name).apply()

    /** Muestra solo los últimos 4 caracteres. */
    fun masked(name: String): String? = get(name)?.let { if (it.length <= 4) "••••" else "••••" + it.takeLast(4) }
}
