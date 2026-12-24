package com.finpulse

import android.app.KeyguardManager
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.finpulse.model.Currency
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsStore by preferencesDataStore("settings")
data class UserSettings(val dark: Boolean, val lock: Boolean, val currency: Currency, val url: String)

@Singleton
class SettingsStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val darkKey = booleanPreferencesKey("dark")
    private val lockKey = booleanPreferencesKey("lock")
    private val currencyKey = stringPreferencesKey("currency")
    private val urlKey = stringPreferencesKey("url")
    private val tokenKey = stringPreferencesKey("token")
    val settings = context.settingsStore.data.map { preferences ->
        UserSettings(preferences[darkKey] ?: false,
            preferences[lockKey] ?: (context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true),
            preferences[currencyKey]?.let { runCatching { Currency.valueOf(it) }.getOrNull() } ?: Currency.RUB,
            preferences[urlKey].orEmpty())
    }
    suspend fun dark(value: Boolean) { context.settingsStore.edit { it[darkKey] = value } }
    suspend fun lock(value: Boolean) { context.settingsStore.edit { it[lockKey] = value } }
    suspend fun currency(value: Currency) { context.settingsStore.edit { it[currencyKey] = value.name } }
    suspend fun connect(url: String, token: String) {
        require(token.isNotBlank())
        val encrypted = encodeToken(token)
        context.settingsStore.edit { it[urlKey] = url; it[tokenKey] = encrypted }
    }
    suspend fun logout() { context.settingsStore.edit { it.remove(urlKey); it.remove(tokenKey) } }
    suspend fun credentials(): Pair<String,String>? {
        val prefs = context.settingsStore.data.first()
        val url = prefs[urlKey] ?: return null
        val encrypted = prefs[tokenKey] ?: return null
        return url to decodeToken(encrypted)
    }
    @Synchronized private fun loadOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey("finpulseToken", null) as? SecretKey
        if(existing != null) return existing
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("finpulseToken", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun encodeToken(token: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,loadOrCreateKey())
        return Base64.encodeToString(cipher.iv,Base64.NO_WRAP) + ":" + Base64.encodeToString(cipher.doFinal(token.toByteArray(Charsets.UTF_8)),Base64.NO_WRAP)
    }
    private fun decodeToken(encoded: String): String {
        val (iv,content)=encoded.split(":",limit=2)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,loadOrCreateKey(),GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)))
        return cipher.doFinal(Base64.decode(content,Base64.NO_WRAP)).toString(Charsets.UTF_8)
    }
}
