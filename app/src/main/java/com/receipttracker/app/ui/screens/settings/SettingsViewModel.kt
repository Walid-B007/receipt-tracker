package com.receipttracker.app.ui.screens.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.receipttracker.app.data.BackupException
import com.receipttracker.app.data.BackupPreview
import com.receipttracker.app.data.ReceiptBackup
import com.receipttracker.app.data.ReceiptExporter
import com.receipttracker.app.data.ReceiptRepository
import com.receipttracker.app.data.local.AppSettings
import com.receipttracker.app.data.local.ExtractionMode
import com.receipttracker.app.data.local.LocalLlmBackend
import com.receipttracker.app.data.local.SettingsStore
import com.receipttracker.app.data.ondevice.InstalledLocalModel
import com.receipttracker.app.data.ondevice.LocalLlmReceiptExtractor
import com.receipttracker.app.data.ondevice.LocalModelManager
import com.receipttracker.app.data.ondevice.LocalModelPreset
import com.receipttracker.app.data.ondevice.ModelTransferState
import com.receipttracker.app.data.remote.GeminiReceiptExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException
import java.security.ProviderException

private const val KEY_NOT_SAVED = "This phone could not store the API key securely, so it was not saved."

internal fun counted(count: Int, noun: String): String = if (count == 1) "1 $noun" else "$count ${noun}s"

data class SettingsUiState(
    val extractionMode: ExtractionMode = ExtractionMode.ON_DEVICE,
    val localLlmBackend: LocalLlmBackend = LocalLlmBackend.GPU,
    val selectedLocalModelPath: String = "",
    val installedModels: List<InstalledLocalModel> = emptyList(),
    val transferState: ModelTransferState = ModelTransferState.Idle,
    val isTestingLocalModel: Boolean = false,
    val localModelTestResult: String? = null,
    val localModelTestSucceeded: Boolean = false,
    val apiKeyInput: String = "",
    val selectedModel: String = AppSettings.DEFAULT_MODEL,
    val selectedCurrency: String = AppSettings.DEFAULT_CURRENCY,
    val isTestingKey: Boolean = false,
    val keyTestResult: String? = null,
    val keyTestSucceeded: Boolean = false,
    val backupStep: BackupStep? = null,
    val backupResult: String? = null,
    val backupSucceeded: Boolean = false,
    val backupToRestore: BackupPreview? = null,
    val statusMessage: String? = null
)

enum class BackupStep { SAVING, READING, RESTORING }

class SettingsViewModel(
    private val settingsStore: SettingsStore,
    private val extractor: GeminiReceiptExtractor,
    private val localExtractor: LocalLlmReceiptExtractor,
    private val localModelManager: LocalModelManager,
    private val repository: ReceiptRepository,
    private val receiptBackup: ReceiptBackup,
    private val applicationScope: CoroutineScope
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val current = settingsStore.getSettings()
            val installed = localModelManager.refreshInstalledModels()
            val resolvedPath = resolveSelectedPath(current.localModelPath, installed)
            if (resolvedPath != current.localModelPath && resolvedPath.isNotEmpty()) {
                settingsStore.saveLocalModelPath(resolvedPath)
            }
            _uiState.update {
                it.copy(
                    extractionMode = current.extractionMode,
                    localLlmBackend = current.localLlmBackend,
                    selectedLocalModelPath = resolvedPath,
                    installedModels = installed,
                    apiKeyInput = current.effectiveApiKey,
                    selectedModel = current.geminiModel,
                    selectedCurrency = current.defaultCurrency
                )
            }
        }
        viewModelScope.launch {
            localModelManager.transferState.collect { transfer ->
                _uiState.update { it.copy(transferState = transfer) }
            }
        }
        viewModelScope.launch {
            localModelManager.installedModelsFlow.collect { installed ->
                _uiState.update { state ->
                    state.copy(
                        installedModels = installed,
                        selectedLocalModelPath = resolveSelectedPath(state.selectedLocalModelPath, installed)
                    )
                }
            }
        }
    }

    private fun resolveSelectedPath(currentPath: String, installed: List<InstalledLocalModel>): String {
        if (currentPath.isNotBlank() && installed.any { it.filePath == currentPath }) {
            return currentPath
        }
        return installed.firstOrNull()?.filePath.orEmpty()
    }

    fun selectExtractionMode(mode: ExtractionMode) {
        _uiState.update { it.copy(extractionMode = mode) }
        viewModelScope.launch {
            settingsStore.saveExtractionMode(mode)
        }
    }

    fun selectLocalLlmBackend(backend: LocalLlmBackend) {
        if (_uiState.value.localLlmBackend == backend) return
        _uiState.update { it.copy(localLlmBackend = backend, localModelTestResult = null) }
        viewModelScope.launch {
            settingsStore.saveLocalLlmBackend(backend)
            localExtractor.unloadModel()
        }
    }

    fun selectLocalModel(modelPath: String) {
        if (_uiState.value.selectedLocalModelPath == modelPath) return
        _uiState.update { it.copy(selectedLocalModelPath = modelPath, localModelTestResult = null) }
        viewModelScope.launch {
            settingsStore.saveLocalModelPath(modelPath)
            localExtractor.unloadModel()
        }
    }

    fun downloadPresetModel(preset: LocalModelPreset) =
        startTransfer("Downloaded") { localModelManager.downloadPreset(preset) }

    fun importLocalModel(uri: Uri) =
        startTransfer("Imported") { localModelManager.importModelFromUri(uri) }

    /** Runs in the application scope: a multi-GB transfer must not die when this screen closes. */
    private fun startTransfer(doneVerb: String, transfer: suspend () -> Result<InstalledLocalModel>) {
        if (localModelManager.transferState.value !is ModelTransferState.Idle) return
        applicationScope.launch {
            transfer().onSuccess { installed ->
                settingsStore.saveLocalModelPath(installed.filePath)
                localExtractor.unloadModel()
                _uiState.update {
                    it.copy(
                        selectedLocalModelPath = installed.filePath,
                        localModelTestResult = null,
                        statusMessage = "$doneVerb ${installed.displayName}."
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.localizedMessage ?: "Model transfer failed.") }
            }
        }
    }

    fun cancelModelTransfer() = localModelManager.cancelTransfer()

    fun hasPartialDownload(preset: LocalModelPreset): Boolean = localModelManager.partialDownloadBytes(preset) > 0L

    fun deleteLocalModel(model: InstalledLocalModel) {
        viewModelScope.launch {
            localExtractor.unloadModel()
            val deleted = withContext(Dispatchers.IO) {
                localModelManager.deleteModel(model.filePath)
            }
            if (deleted) {
                val remaining = localModelManager.listInstalledModels()
                val nextPath = if (_uiState.value.selectedLocalModelPath == model.filePath) {
                    remaining.firstOrNull()?.filePath.orEmpty()
                } else {
                    _uiState.value.selectedLocalModelPath
                }
                settingsStore.saveLocalModelPath(nextPath)
                _uiState.update {
                    it.copy(
                        installedModels = remaining,
                        selectedLocalModelPath = nextPath,
                        localModelTestResult = null,
                        statusMessage = "Deleted ${model.displayName}."
                    )
                }
            } else {
                _uiState.update { it.copy(statusMessage = "Could not delete ${model.displayName}.") }
            }
        }
    }

    fun testLocalModel() {
        val state = _uiState.value
        val modelPath = state.selectedLocalModelPath
        if (modelPath.isBlank()) return
        val preferGpu = state.localLlmBackend == LocalLlmBackend.GPU
        _uiState.update { it.copy(isTestingLocalModel = true, localModelTestResult = null) }
        viewModelScope.launch {
            val result = localExtractor.testLocalModel(modelPath, preferGpu)
            result.onSuccess { msg ->
                _uiState.update {
                    it.copy(
                        isTestingLocalModel = false,
                        localModelTestResult = msg,
                        localModelTestSucceeded = true
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isTestingLocalModel = false,
                        localModelTestResult = err.localizedMessage ?: "Failed to load local model.",
                        localModelTestSucceeded = false
                    )
                }
            }
        }
    }

    fun onApiKeyChange(value: String) {
        _uiState.update { it.copy(apiKeyInput = value, keyTestResult = null) }
    }

    fun saveApiKey() {
        val key = _uiState.value.apiKeyInput.trim()
        viewModelScope.launch {
            val message = when {
                !storeApiKey(key) -> KEY_NOT_SAVED
                key.isEmpty() -> "API key cleared."
                else -> "API key saved on this phone."
            }
            _uiState.update { it.copy(statusMessage = message) }
        }
    }

    /** The Keystore of some phones can fail; the key is then not stored rather than stored unprotected. */
    private suspend fun storeApiKey(key: String): Boolean = try {
        settingsStore.saveGeminiApiKey(key)
        true
    } catch (_: GeneralSecurityException) {
        false
    } catch (_: ProviderException) {
        false
    }

    fun testApiKey() {
        val key = _uiState.value.apiKeyInput.trim()
        val model = _uiState.value.selectedModel
        _uiState.update { it.copy(isTestingKey = true, keyTestResult = null) }
        viewModelScope.launch {
            if (!storeApiKey(key)) _uiState.update { it.copy(statusMessage = KEY_NOT_SAVED) }
            val result = extractor.testConnection(key, model)
            result.onSuccess { msg ->
                _uiState.update {
                    it.copy(isTestingKey = false, keyTestResult = msg, keyTestSucceeded = true)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isTestingKey = false,
                        keyTestResult = err.localizedMessage ?: "Connection failed.",
                        keyTestSucceeded = false
                    )
                }
            }
        }
    }

    fun selectModel(model: String) {
        _uiState.update { it.copy(selectedModel = model, keyTestResult = null) }
        viewModelScope.launch {
            settingsStore.saveGeminiModel(model)
        }
    }

    fun selectCurrency(currency: String) {
        val normalized = currency.trim().uppercase().take(3)
        _uiState.update { it.copy(selectedCurrency = normalized) }
        if (normalized.length == 3) {
            viewModelScope.launch {
                settingsStore.saveDefaultCurrency(normalized)
            }
        }
    }

    fun exportToUri(context: Context, uri: Uri, asCsv: Boolean) {
        viewModelScope.launch {
            val outcome = runCatching {
                val catalog = repository.catalog.first()
                withContext(Dispatchers.IO) {
                    val content = if (asCsv) ReceiptExporter.toCsvFile(catalog) else ReceiptExporter.toJson(catalog)
                    // "wt" truncates, so overwriting a longer old export leaves no trailing garbage.
                    context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                        stream.write(content.toByteArray(Charsets.UTF_8))
                    } ?: error("Could not open destination file.")
                }
                catalog.receipts.size
            }
            outcome.onSuccess { count ->
                val format = if (asCsv) "CSV" else "JSON"
                _uiState.update {
                    it.copy(statusMessage = "Exported ${counted(count, "receipt")} as $format.")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "Export failed: ${err.localizedMessage ?: "Unknown error"}")
                }
            }
        }
    }

    fun saveBackup(uri: Uri) = runBackupStep(BackupStep.SAVING) {
        val backup = receiptBackup.create(uri)
        "Backup saved and checked: ${contents(backup.receipts.size, backup.photoCount, backup.labels.isNotEmpty())}."
    }

    fun readBackup(uri: Uri) = runBackupStep(BackupStep.READING) {
        val preview = receiptBackup.preview(uri)
        _uiState.update { it.copy(backupToRestore = preview) }
        null
    }

    fun restoreBackup() {
        val preview = _uiState.value.backupToRestore ?: return
        dismissRestore()
        runBackupStep(BackupStep.RESTORING) {
            val added = receiptBackup.restore(preview)
            val currency = settingsStore.getSettings().defaultCurrency
            _uiState.update { it.copy(selectedCurrency = currency) }
            val missing = added.missingPhotos.takeIf { it > 0 }?.let { " ${counted(it, "photo")} could not be read." }
            "Restored: ${contents(added.receipts, added.photos, added.hasNewLabels)}.${missing.orEmpty()}"
        }
    }

    fun dismissRestore() {
        _uiState.update { it.copy(backupToRestore = null) }
    }

    /** Not tied to this screen: leaving it must not cut a backup in half. [step] returns what to tell the user. */
    private fun runBackupStep(step: BackupStep, action: suspend () -> String?) {
        if (_uiState.value.backupStep != null) return
        _uiState.update { it.copy(backupStep = step, backupResult = null) }
        applicationScope.launch {
            val outcome = runCatching { action() }
            _uiState.update { state ->
                state.copy(
                    backupStep = null,
                    backupSucceeded = outcome.isSuccess,
                    backupResult = outcome.getOrElse { err ->
                        val reason = err.localizedMessage ?: "Unknown error"
                        when {
                            err is BackupException -> reason
                            step == BackupStep.SAVING -> "The backup was not saved: $reason"
                            step == BackupStep.READING -> "The file could not be opened: $reason"
                            else -> "Nothing was restored: $reason"
                        }
                    }
                )
            }
        }
    }

    private fun contents(receipts: Int, photos: Int, hasLabels: Boolean): String =
        listOfNotNull(
            counted(receipts, "receipt"),
            counted(photos, "photo").takeIf { photos > 0 },
            "your item corrections".takeIf { hasLabels }
        ).joinToString()

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(
        private val settingsStore: SettingsStore,
        private val extractor: GeminiReceiptExtractor,
        private val localExtractor: LocalLlmReceiptExtractor,
        private val localModelManager: LocalModelManager,
        private val repository: ReceiptRepository,
        private val receiptBackup: ReceiptBackup,
        private val applicationScope: CoroutineScope
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                settingsStore = settingsStore,
                extractor = extractor,
                localExtractor = localExtractor,
                localModelManager = localModelManager,
                repository = repository,
                receiptBackup = receiptBackup,
                applicationScope = applicationScope
            ) as T
        }
    }
}
