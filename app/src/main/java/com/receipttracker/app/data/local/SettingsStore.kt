package com.receipttracker.app.data.local

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.receipttracker.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "receipt_tracker_settings",
    // A damaged settings file should fall back to defaults instead of crashing every launch.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    produceMigrations = { listOf(EncryptApiKeyMigration) }
)

private val PLAIN_GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
private val ENCRYPTED_GEMINI_API_KEY = stringPreferencesKey("gemini_api_key_encrypted")

/** Versions up to 1.1.0 stored the API key as plain text. */
private object EncryptApiKeyMigration : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean = PLAIN_GEMINI_API_KEY in currentData

    override suspend fun migrate(currentData: Preferences): Preferences {
        val prefs = currentData.toMutablePreferences()
        val plainKey = prefs.remove(PLAIN_GEMINI_API_KEY)
        // Without a working Keystore the key has to be entered again, which beats losing all settings.
        if (!plainKey.isNullOrBlank() && ENCRYPTED_GEMINI_API_KEY !in currentData) {
            runCatching { prefs[ENCRYPTED_GEMINI_API_KEY] = ApiKeyCipher.encrypt(plainKey) }
        }
        return prefs.toPreferences()
    }

    override suspend fun cleanUp() = Unit
}

enum class ExtractionMode {
    ON_DEVICE,
    CLOUD_GEMINI;

    companion object {
        fun fromStored(value: String?): ExtractionMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: ON_DEVICE
    }
}

enum class LocalLlmBackend {
    GPU,
    CPU;

    companion object {
        fun fromStored(value: String?): LocalLlmBackend =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: GPU
    }
}

data class MonthlyBudget(val cents: Long, val currency: String)

data class AppSettings(
    val extractionMode: ExtractionMode = ExtractionMode.ON_DEVICE,
    val localModelPath: String = "",
    val localLlmBackend: LocalLlmBackend = LocalLlmBackend.GPU,
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_MODEL,
    val defaultCurrency: String = DEFAULT_CURRENCY,
    val monthlyBudget: MonthlyBudget? = null,
    /** Keys of the receipt checks that the user has looked at and found to be fine. */
    val dismissedChecks: Set<String> = emptySet()
) {
    val effectiveApiKey: String
        get() = geminiApiKey.trim().ifBlank { BuildConfig.DEFAULT_GEMINI_API_KEY.trim() }

    val hasApiKey: Boolean
        get() = effectiveApiKey.isNotEmpty()

    companion object {
        const val DEFAULT_MODEL = "gemini-3.8-flash"
        const val FAST_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_CURRENCY = "USD"
        val SUPPORTED_MODELS = listOf(
            DEFAULT_MODEL to "Gemini 3.8 Flash (recommended)",
            FAST_MODEL to "Gemini 3.5 Flash-Lite (faster and cheaper)"
        )

        /** Google shut down 2.5 Flash on 2026-12-01 and limits 2.5 Flash-Lite to earlier users. */
        private val RETIRED_MODELS = mapOf(
            "gemini-2.5-flash" to DEFAULT_MODEL,
            "gemini-2.5-flash-lite" to FAST_MODEL
        )

        fun currentModelFor(stored: String?): String =
            if (stored.isNullOrBlank()) DEFAULT_MODEL else RETIRED_MODELS[stored] ?: stored
    }
}

class SettingsStore(private val context: Context) {
    private object Keys {
        val EXTRACTION_MODE = stringPreferencesKey("extraction_mode")
        val LOCAL_MODEL_PATH = stringPreferencesKey("local_model_path")
        val LOCAL_LLM_BACKEND = stringPreferencesKey("local_llm_backend")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val DEFAULT_CURRENCY = stringPreferencesKey("default_currency")
        val BUDGET_CENTS = longPreferencesKey("monthly_budget_cents")
        val BUDGET_CURRENCY = stringPreferencesKey("monthly_budget_currency")
        val DISMISSED_CHECKS = stringSetPreferencesKey("dismissed_checks")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            extractionMode = ExtractionMode.fromStored(prefs[Keys.EXTRACTION_MODE]),
            localModelPath = prefs[Keys.LOCAL_MODEL_PATH].orEmpty(),
            localLlmBackend = LocalLlmBackend.fromStored(prefs[Keys.LOCAL_LLM_BACKEND]),
            geminiApiKey = prefs[ENCRYPTED_GEMINI_API_KEY]?.let(ApiKeyCipher::decrypt).orEmpty(),
            geminiModel = AppSettings.currentModelFor(prefs[Keys.GEMINI_MODEL]),
            defaultCurrency = prefs[Keys.DEFAULT_CURRENCY].takeUnless { it.isNullOrBlank() }
                ?: AppSettings.DEFAULT_CURRENCY,
            monthlyBudget = prefs[Keys.BUDGET_CENTS]?.let { cents ->
                prefs[Keys.BUDGET_CURRENCY]?.let { MonthlyBudget(cents, it) }
            },
            dismissedChecks = prefs[Keys.DISMISSED_CHECKS].orEmpty()
        )
    }.flowOn(Dispatchers.IO)

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun saveExtractionMode(mode: ExtractionMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.EXTRACTION_MODE] = mode.name
        }
    }

    suspend fun saveLocalModelPath(path: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LOCAL_MODEL_PATH] = path.trim()
        }
    }

    suspend fun saveLocalLlmBackend(backend: LocalLlmBackend) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LOCAL_LLM_BACKEND] = backend.name
        }
    }

    suspend fun saveGeminiApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        context.settingsDataStore.edit { prefs ->
            if (trimmed.isEmpty()) prefs.remove(ENCRYPTED_GEMINI_API_KEY)
            else prefs[ENCRYPTED_GEMINI_API_KEY] = ApiKeyCipher.encrypt(trimmed)
        }
    }

    suspend fun saveGeminiModel(model: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.GEMINI_MODEL] = model.trim().ifBlank { AppSettings.DEFAULT_MODEL }
        }
    }

    /** Null removes the budget. */
    suspend fun saveMonthlyBudget(budget: MonthlyBudget?) {
        context.settingsDataStore.edit { prefs ->
            if (budget == null) {
                prefs.remove(Keys.BUDGET_CENTS)
                prefs.remove(Keys.BUDGET_CURRENCY)
            } else {
                prefs[Keys.BUDGET_CENTS] = budget.cents
                prefs[Keys.BUDGET_CURRENCY] = budget.currency
            }
        }
    }

    suspend fun dismissCheck(key: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DISMISSED_CHECKS] = prefs[Keys.DISMISSED_CHECKS].orEmpty() + key
        }
    }

    /** Only fills in what was never chosen on this phone. */
    suspend fun addFromBackup(currency: String?, budget: MonthlyBudget?, dismissedChecks: Set<String>) {
        context.settingsDataStore.edit { prefs ->
            if (currency != null && prefs[Keys.DEFAULT_CURRENCY] == null) prefs[Keys.DEFAULT_CURRENCY] = currency
            if (budget != null && prefs[Keys.BUDGET_CENTS] == null) {
                prefs[Keys.BUDGET_CENTS] = budget.cents
                prefs[Keys.BUDGET_CURRENCY] = budget.currency
            }
            prefs[Keys.DISMISSED_CHECKS] = prefs[Keys.DISMISSED_CHECKS].orEmpty() + dismissedChecks
        }
    }

    suspend fun saveDefaultCurrency(currency: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_CURRENCY] = currency.trim().uppercase().ifBlank { AppSettings.DEFAULT_CURRENCY }
        }
    }
}
