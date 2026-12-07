package com.example.chikchik.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.chikchik.BuildConfig

class SecurityManager(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val sharedPreferences = EncryptedSharedPreferences.create(
        context,
        "chikchik_secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveApiKey(apiKey: String) {
        sharedPreferences.edit().putString(KEY_API_KEY, apiKey).apply()
    }

    fun getApiKey(): String? {
        val savedKey = sharedPreferences.getString(KEY_API_KEY, null)
        return if (!savedKey.isNullOrBlank()) {
            savedKey
        } else {
            BuildConfig.AI_API_KEY.takeIf { it.isNotBlank() }
        }
    }

    fun setServiceEnabled(enabled: Boolean) {
        sharedPreferences.edit().putBoolean(KEY_SERVICE_ENABLED, enabled).apply()
    }

    fun isServiceEnabled(): Boolean {
        return sharedPreferences.getBoolean(KEY_SERVICE_ENABLED, true)
    }

    fun saveSelectedModel(model: String) {
        sharedPreferences.edit().putString(KEY_SELECTED_MODEL, model).apply()
    }

    fun getSelectedModel(): String? {
        return sharedPreferences.getString(KEY_SELECTED_MODEL, null)
    }

    fun setAutoClickEnabled(enabled: Boolean) {
        sharedPreferences.edit().putBoolean(KEY_AUTO_CLICK_ENABLED, enabled).apply()
    }

    fun isAutoClickEnabled(): Boolean {
        return sharedPreferences.getBoolean(KEY_AUTO_CLICK_ENABLED, false)
    }

    fun setAutoCopyEnabled(enabled: Boolean) {
        sharedPreferences.edit().putBoolean(KEY_AUTO_COPY_ENABLED, enabled).apply()
    }

    fun isAutoCopyEnabled(): Boolean {
        return sharedPreferences.getBoolean(KEY_AUTO_COPY_ENABLED, true)
    }

    companion object {
        private const val KEY_API_KEY = "ai_api_key"
        private const val KEY_SERVICE_ENABLED = "service_enabled"
        private const val KEY_SELECTED_MODEL = "selected_model"
        private const val KEY_AUTO_CLICK_ENABLED = "auto_click_enabled"
        private const val KEY_AUTO_COPY_ENABLED = "auto_copy_enabled"
    }
}
