package com.receipttracker.app.ui.screens.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.receipttracker.app.R
import com.receipttracker.app.data.BackupPreview
import com.receipttracker.app.data.local.AppSettings
import com.receipttracker.app.data.local.ExtractionMode
import com.receipttracker.app.data.local.LocalLlmBackend
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.ReceiptDates
import com.receipttracker.app.data.ondevice.InstalledLocalModel
import com.receipttracker.app.data.ondevice.LocalModelCatalog
import com.receipttracker.app.data.ondevice.LocalModelPreset
import com.receipttracker.app.data.ondevice.ModelTransferState
import com.receipttracker.app.ui.components.AppCard
import com.receipttracker.app.ui.components.AppChip
import com.receipttracker.app.ui.components.AppScaffold
import com.receipttracker.app.ui.components.ChoiceRow
import com.receipttracker.app.ui.components.KeepScreenOn
import com.receipttracker.app.ui.components.Notice
import com.receipttracker.app.ui.components.NoticeKind
import com.receipttracker.app.ui.components.Scene
import com.receipttracker.app.ui.components.SectionTitle
import com.receipttracker.app.ui.components.SupportingText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** [onBack] is set when this opens on top of a half-finished receipt instead of as a tab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: (() -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    KeepScreenOn(state.transferState !is ModelTransferState.Idle || state.backupStep != null)

    AppScaffold(
        title = "Settings",
        onBack = onBack,
        backDescription = "Back to receipt",
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "mode") {
                AppCard {
                    SectionTitle("How receipts are read")
                    Spacer(Modifier.height(6.dp))
                    ChoiceRow(
                        title = "On this phone",
                        subtitle = "Free, private and works offline. Needs a one-time model download.",
                        selected = state.extractionMode == ExtractionMode.ON_DEVICE,
                        onClick = { viewModel.selectExtractionMode(ExtractionMode.ON_DEVICE) }
                    )
                    ChoiceRow(
                        title = "Google Gemini",
                        subtitle = "Sends the receipt images to Google. Needs an API key.",
                        selected = state.extractionMode == ExtractionMode.CLOUD_GEMINI,
                        onClick = { viewModel.selectExtractionMode(ExtractionMode.CLOUD_GEMINI) }
                    )
                }
            }
            if (state.extractionMode == ExtractionMode.ON_DEVICE) {
                item(key = "model") { LocalModelCard(state, viewModel) }
                item(key = "hardware") { HardwareCard(state.localLlmBackend, viewModel::selectLocalLlmBackend) }
            } else {
                item(key = "gemini") { GeminiCard(state, viewModel) }
            }
            item(key = "currency") { CurrencyCard(state.selectedCurrency, viewModel::selectCurrency) }
            item(key = "backup") { BackupCard(state, viewModel) }
            item(key = "export") { ExportCard(viewModel) }
        }
    }
}

@Composable
private fun LocalModelCard(state: SettingsUiState, viewModel: SettingsViewModel) {
    var modelToDelete by remember { mutableStateOf<InstalledLocalModel?>(null) }
    val isIdle = state.transferState is ModelTransferState.Idle
    val modelImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importLocalModel(uri)
    }

    AppCard {
        SectionTitle("AI model")
        Spacer(Modifier.height(6.dp))

        state.installedModels.forEach { model ->
            ChoiceRow(
                title = model.displayName,
                subtitle = "Installed · ${LocalModelCatalog.formatByteSize(model.sizeBytes)}",
                selected = state.selectedLocalModelPath == model.filePath,
                onClick = { viewModel.selectLocalModel(model.filePath) }
            ) {
                IconButton(
                    onClick = { modelToDelete = model },
                    enabled = isIdle && !state.isTestingLocalModel
                ) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete ${model.displayName}")
                }
            }
        }
        if (state.installedModels.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            BusyButton(
                label = "Test model",
                busyLabel = "Loading model...",
                isBusy = state.isTestingLocalModel,
                enabled = state.selectedLocalModelPath.isNotBlank(),
                onClick = viewModel::testLocalModel
            )
            state.localModelTestResult?.let {
                Spacer(Modifier.height(8.dp))
                Notice(if (state.localModelTestSucceeded) NoticeKind.SUCCESS else NoticeKind.ERROR, it)
            }
        }

        TransferProgress(state.transferState, onCancel = viewModel::cancelModelTransfer)

        val missingPresets = LocalModelCatalog.PRESETS.filter { preset ->
            state.installedModels.none { it.fileName.equals(preset.fileName, ignoreCase = true) }
        }
        val downloadingId = when (val transfer = state.transferState) {
            is ModelTransferState.Downloading -> transfer.presetId
            is ModelTransferState.Verifying -> transfer.presetId
            else -> null
        }
        missingPresets.filter { it.id != downloadingId }.forEachIndexed { index, preset ->
            if (index > 0 || state.installedModels.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
            PresetRow(
                preset = preset,
                isPartlyDownloaded = remember(state.transferState) { viewModel.hasPartialDownload(preset) },
                enabled = isIdle,
                onDownload = { viewModel.downloadPresetModel(preset) }
            )
        }

        Spacer(Modifier.height(16.dp))
        OutlinedButton(
            onClick = { modelImporter.launch(arrayOf("*/*")) },
            enabled = isIdle,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Import a .litertlm file")
        }
        Spacer(Modifier.height(6.dp))
        SupportingText("Only import a model from a source you trust. The downloads offered here are checked automatically.")
    }

    modelToDelete?.let { model ->
        AlertDialog(
            onDismissRequest = { modelToDelete = null },
            title = { Text("Delete ${model.displayName}?") },
            text = {
                Text("This frees ${LocalModelCatalog.formatByteSize(model.sizeBytes)}. You would have to download it again to use it.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteLocalModel(model)
                        modelToDelete = null
                    }
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { modelToDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PresetRow(preset: LocalModelPreset, isPartlyDownloaded: Boolean, enabled: Boolean, onDownload: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(preset.displayName, style = MaterialTheme.typography.bodyLarge)
            SupportingText(if (preset.isRecommended) "Recommended · ${preset.sizeLabel}" else preset.sizeLabel)
            SupportingText(preset.description)
        }
        Spacer(Modifier.width(12.dp))
        val label = if (isPartlyDownloaded) "Resume" else "Download"
        if (preset.isRecommended) {
            Button(onClick = onDownload, enabled = enabled) { Text(label) }
        } else {
            FilledTonalButton(onClick = onDownload, enabled = enabled) { Text(label) }
        }
    }
}

@Composable
private fun TransferProgress(transfer: ModelTransferState, onCancel: () -> Unit) {
    if (transfer is ModelTransferState.Idle) return
    Column(
        modifier = Modifier
            .padding(vertical = 12.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp))
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
    ) {
        val progress = (transfer as? ModelTransferState.Downloading)?.progress
        Text(
            text = when (transfer) {
                is ModelTransferState.Downloading -> "Downloading ${transfer.displayName}"
                is ModelTransferState.Verifying -> "Checking ${transfer.displayName}"
                is ModelTransferState.Importing -> "Importing ${transfer.fileName}"
                ModelTransferState.Idle -> ""
            },
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(10.dp))
        if (progress != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SupportingText(
                text = if (transfer is ModelTransferState.Downloading) {
                    "${LocalModelCatalog.formatByteSize(transfer.bytesRead)} of ${LocalModelCatalog.formatByteSize(transfer.totalBytes)}. Keep the app open."
                } else {
                    "Keep the app open."
                },
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun HardwareCard(selected: LocalLlmBackend, onSelect: (LocalLlmBackend) -> Unit) {
    AppCard {
        SectionTitle("Run the model on")
        Spacer(Modifier.height(6.dp))
        ChoiceRow(
            title = "GPU",
            subtitle = "Faster. Switches to the CPU by itself if the GPU cannot run the model.",
            selected = selected == LocalLlmBackend.GPU,
            onClick = { onSelect(LocalLlmBackend.GPU) }
        )
        ChoiceRow(
            title = "CPU",
            subtitle = "Slower, but works on every phone.",
            selected = selected == LocalLlmBackend.CPU,
            onClick = { onSelect(LocalLlmBackend.CPU) }
        )
    }
}

@Composable
private fun GeminiCard(state: SettingsUiState, viewModel: SettingsViewModel) {
    var showApiKey by remember { mutableStateOf(false) }
    AppCard {
        SectionTitle("Gemini API key")
        SupportingText("Stored encrypted on this phone and sent only to Google. Get one at aistudio.google.com/apikey.")
        Spacer(Modifier.height(8.dp))
        SupportingText("With a free key, Google may use your receipts to improve its products, and people may read them. This does not apply to paid keys, or in the EEA, UK and Switzerland.")
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = state.apiKeyInput,
            onValueChange = viewModel::onApiKeyChange,
            label = { Text("API key") },
            singleLine = true,
            // Keeps keyboards from learning, suggesting or syncing the key.
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showApiKey = !showApiKey }) {
                    Icon(
                        imageVector = if (showApiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (showApiKey) "Hide key" else "Show key"
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = viewModel::saveApiKey) { Text("Save key") }
            BusyButton(
                label = "Test key",
                busyLabel = "Testing...",
                isBusy = state.isTestingKey,
                enabled = state.apiKeyInput.isNotBlank(),
                onClick = viewModel::testApiKey
            )
        }
        state.keyTestResult?.let {
            Spacer(Modifier.height(12.dp))
            Notice(if (state.keyTestSucceeded) NoticeKind.SUCCESS else NoticeKind.ERROR, it)
        }
        HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        SectionTitle("Gemini model")
        Spacer(Modifier.height(6.dp))
        AppSettings.SUPPORTED_MODELS.forEach { (modelId, label) ->
            ChoiceRow(
                title = label,
                subtitle = modelId,
                selected = state.selectedModel == modelId,
                onClick = { viewModel.selectModel(modelId) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrencyCard(selected: String, onSelect: (String) -> Unit) {
    AppCard {
        SectionTitle("Default currency")
        SupportingText("Used for new receipts, and when a scan does not show a currency.")
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoneyUtils.commonCurrencies.forEach { code ->
                AppChip(selected = selected == code, onClick = { onSelect(code) }, label = code)
            }
        }
    }
}

@Composable
private fun BackupCard(state: SettingsUiState, viewModel: SettingsViewModel) {
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) viewModel.saveBackup(uri)
    }
    // Any type: some file apps do not label a ZIP file as one. The content is checked anyway.
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.readBackup(uri)
    }
    AppCard {
        Scene(R.drawable.scene_backup, Modifier.align(Alignment.CenterHorizontally), size = 120.dp)
        Spacer(Modifier.height(8.dp))
        SectionTitle("Backup")
        SupportingText(
            "Receipts are stored only on this phone. A backup puts them in one file with their photos, your item " +
                "corrections, pack sizes and budget. Keep it somewhere else, such as Google Drive or a computer."
        )
        Spacer(Modifier.height(12.dp))
        if (state.backupStep == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { saver.launch("receipt-tracker-backup_${LocalDate.now()}.zip") },
                    modifier = Modifier.weight(1f)
                ) { Text("Back up") }
                OutlinedButton(
                    onClick = { opener.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f)
                ) { Text("Restore") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    when (state.backupStep) {
                        BackupStep.SAVING -> "Saving and checking the backup..."
                        BackupStep.READING -> "Reading the backup..."
                        BackupStep.RESTORING -> "Restoring..."
                    }
                )
            }
        }
        state.backupResult?.let {
            Spacer(Modifier.height(8.dp))
            Notice(if (state.backupSucceeded) NoticeKind.SUCCESS else NoticeKind.ERROR, it)
        }
        Spacer(Modifier.height(8.dp))
        SupportingText("The file is not encrypted: anyone who has it can read it. Your API key and AI models are not in it.")
    }
    state.backupToRestore?.let { RestoreDialog(it, onRestore = viewModel::restoreBackup, onDismiss = viewModel::dismissRestore) }
}

@Composable
private fun RestoreDialog(preview: BackupPreview, onRestore: () -> Unit, onDismiss: () -> Unit) {
    val backup = preview.backup
    val alreadyHere = backup.receipts.size - preview.newReceipts
    val hasNews = preview.newReceipts > 0 || preview.hasNewLabels
    val madeOn = Instant.ofEpochMilli(backup.createdAtEpochMs).atZone(ZoneId.systemDefault()).toLocalDate()
    val change = when {
        !hasNews -> "Everything in it is already on this phone."
        preview.newReceipts == 0 -> "Its receipts are already on this phone. Your item corrections will be added."
        alreadyHere == 0 -> "All of it will be added to this phone."
        else -> "${counted(preview.newReceipts, "receipt")} will be added. The ${counted(alreadyHere, "receipt")} " +
            "already on this phone will not change."
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasNews) "Restore this backup?" else "Nothing to restore") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val photos = if (backup.photoCount > 0) " and ${counted(backup.photoCount, "photo")}" else ""
                Text("Saved on ${ReceiptDates.formatForDisplay(madeOn.toString())}, with ${counted(backup.receipts.size, "receipt")}$photos.")
                Text(change)
                if (hasNews) Text("Nothing on this phone is deleted.")
            }
        },
        confirmButton = {
            if (hasNews) TextButton(onClick = onRestore) { Text("Restore") }
            else TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = if (hasNews) {
            { TextButton(onClick = onDismiss) { Text("Cancel") } }
        } else null
    )
}

@Composable
private fun ExportCard(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val csvExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) viewModel.exportToUri(context.applicationContext, uri, asCsv = true)
    }
    val jsonExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportToUri(context.applicationContext, uri, asCsv = false)
    }
    AppCard {
        SectionTitle("Export your receipts")
        SupportingText("For use in other programs. CSV opens in Excel or Sheets. An export cannot be restored; use a backup for that.")
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(
                onClick = { csvExporter.launch("receipts_${LocalDate.now()}.csv") },
                modifier = Modifier.weight(1f)
            ) { Text("Export CSV") }
            FilledTonalButton(
                onClick = { jsonExporter.launch("receipts_${LocalDate.now()}.json") },
                modifier = Modifier.weight(1f)
            ) { Text("Export JSON") }
        }
    }
}

@Composable
private fun BusyButton(label: String, busyLabel: String, isBusy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled && !isBusy) {
        if (isBusy) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(if (isBusy) busyLabel else label)
    }
}
