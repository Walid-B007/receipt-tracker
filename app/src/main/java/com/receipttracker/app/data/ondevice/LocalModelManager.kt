package com.receipttracker.app.data.ondevice

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed class ModelTransferState {
    data object Idle : ModelTransferState()
    data class Downloading(
        val presetId: String,
        val displayName: String,
        val bytesRead: Long,
        val totalBytes: Long
    ) : ModelTransferState() {
        val progress: Float
            get() = (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    }
    data class Verifying(val presetId: String, val displayName: String) : ModelTransferState()
    data class Importing(val fileName: String) : ModelTransferState()
}

class LocalModelManager(
    private val context: Context,
    private val client: OkHttpClient = defaultDownloadClient()
) {
    val modelsDir: File = File(context.filesDir, "llm_models").apply { mkdirs() }
    val cacheDir: File = File(context.cacheDir, "litertlm_cache").apply { mkdirs() }

    private val _transferState = MutableStateFlow<ModelTransferState>(ModelTransferState.Idle)
    val transferState: StateFlow<ModelTransferState> = _transferState.asStateFlow()

    private val _installedModelsFlow = MutableStateFlow<List<InstalledLocalModel>>(emptyList())
    val installedModelsFlow: StateFlow<List<InstalledLocalModel>> = _installedModelsFlow.asStateFlow()

    @Volatile
    private var activeCall: Call? = null

    @Volatile
    private var cancelRequested = false

    init {
        refreshInstalledModels()
    }

    fun listInstalledModels(): List<InstalledLocalModel> {
        if (!modelsDir.exists()) return emptyList()
        return modelsDir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.length() > 0L && it.name.endsWith(LocalModelCatalog.MODEL_EXTENSION, ignoreCase = true) }
            .sortedWith(compareByDescending<File> { it.lastModified() }.thenBy { it.name.lowercase() })
            .map { file ->
                InstalledLocalModel(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    sizeBytes = file.length(),
                    displayName = LocalModelCatalog.displayNameForFileName(file.name)
                )
            }
    }

    fun refreshInstalledModels(): List<InstalledLocalModel> {
        val models = listInstalledModels()
        _installedModelsFlow.value = models
        return models
    }

    fun resolveModelFile(preferredPath: String): File? {
        if (preferredPath.isNotBlank()) {
            val preferred = File(preferredPath)
            if (preferred.isFile && preferred.length() > 0L) {
                return preferred
            }
        }
        val firstInstalled = listInstalledModels().firstOrNull() ?: return null
        return File(firstInstalled.filePath).takeIf { it.isFile && it.length() > 0L }
    }

    /** Stops the current download or import and discards what was transferred so far. */
    fun cancelTransfer() {
        cancelRequested = true
        activeCall?.cancel()
    }

    /** Bytes already on disk from an interrupted download of [preset], or 0. */
    fun partialDownloadBytes(preset: LocalModelPreset): Long = partFileFor(preset.fileName).length()

    suspend fun downloadPreset(preset: LocalModelPreset): Result<InstalledLocalModel> =
        runTransfer(ModelTransferState.Downloading(preset.id, preset.displayName, 0L, preset.sizeBytes)) {
            val partFile = partFileFor(preset.fileName)
            try {
                // A complete file can be waiting here if the app was closed during the check below.
                if (partFile.length() != preset.sizeBytes) fetchToPartFile(preset, partFile)
                verifyChecksum(preset, partFile)
            } catch (e: IOException) {
                // The partial file is kept on a dropped connection so the next try resumes from it.
                if (cancelRequested) partFile.delete()
                throw e as? ModelDownloadException
                    ?: ModelDownloadException(describeDownloadFailure(e, partFile.length() > 0L), e)
            }
            install(partFile, preset.fileName)
        }

    private suspend fun fetchToPartFile(preset: LocalModelPreset, partFile: File) {
        val alreadyRead = partFile.length()
        // The model is useless without room for the cache the engine builds on first use.
        requireFreeSpace(preset.sizeBytes - alreadyRead + preset.sizeBytes)

        val request = Request.Builder().url(preset.downloadUrl).apply {
            if (alreadyRead > 0L) header("Range", "bytes=$alreadyRead-")
        }.build()
        val call = client.newCall(request)
        activeCall = call
        if (cancelRequested) call.cancel()

        call.execute().use { response ->
            if (response.code == HTTP_RANGE_NOT_SATISFIABLE) {
                partFile.delete()
                throw ModelDownloadException("The partial download was out of date and has been cleared. Please try again.")
            }
            if (!response.isSuccessful) {
                throw ModelDownloadException("Download failed (HTTP ${response.code}). Check your connection and try again.")
            }
            val body = response.body ?: throw ModelDownloadException("Empty download response.")
            val isResuming = response.code == HTTP_PARTIAL_CONTENT
            var bytesRead = if (isResuming) alreadyRead else 0L
            var lastReportedBytes = -PROGRESS_UPDATE_INTERVAL_BYTES

            body.byteStream().use { input ->
                FileOutputStream(partFile, isResuming).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytesRead += count
                        if (bytesRead > preset.sizeBytes) break
                        output.write(buffer, 0, count)
                        if (bytesRead - lastReportedBytes >= PROGRESS_UPDATE_INTERVAL_BYTES) {
                            lastReportedBytes = bytesRead
                            _transferState.value = ModelTransferState.Downloading(
                                preset.id, preset.displayName, bytesRead, preset.sizeBytes
                            )
                        }
                    }
                }
            }
            if (bytesRead > preset.sizeBytes) {
                partFile.delete()
                throw ModelDownloadException(WRONG_FILE)
            }
            if (partFile.length() != preset.sizeBytes) {
                throw ModelDownloadException("The download stopped early. Tap Resume to continue.")
            }
        }
    }

    private fun verifyChecksum(preset: LocalModelPreset, partFile: File) {
        _transferState.value = ModelTransferState.Verifying(preset.id, preset.displayName)
        val actual = partFile.inputStream().use { input ->
            sha256Hex(input) { if (cancelRequested) throw IOException("Model transfer canceled.") }
        }
        if (actual != preset.sha256) {
            partFile.delete()
            throw ModelDownloadException(WRONG_FILE)
        }
    }

    suspend fun importModelFromUri(uri: Uri): Result<InstalledLocalModel> {
        val rawName = withContext(Dispatchers.IO) { queryDisplayName(uri) }
            ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        if (!rawName.endsWith(LocalModelCatalog.MODEL_EXTENSION, ignoreCase = true)) {
            return Result.failure(
                IllegalArgumentException("Please select a LiteRT-LM model file ending in ${LocalModelCatalog.MODEL_EXTENSION}.")
            )
        }
        val safeName = sanitizeFileName(rawName)
        return runTransfer(ModelTransferState.Importing(safeName)) {
            // Its own name, so importing never destroys a resumable download of the same model.
            val importFile = File(modelsDir, "$safeName.import")
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Could not open the selected file.")
                input.use { stream ->
                    FileOutputStream(importFile).use { output ->
                        val buffer = ByteArray(COPY_BUFFER_BYTES)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            if (cancelRequested) throw IOException("Import canceled.")
                            val count = stream.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                    }
                }
                if (importFile.length() <= 0L) throw IOException("Selected model file is empty.")
                install(importFile, safeName)
            } catch (e: IOException) {
                throw if (e.isStorageFull()) IOException(STORAGE_FULL, e) else e
            } finally {
                importFile.delete()
            }
        }
    }

    private suspend fun runTransfer(
        initialState: ModelTransferState,
        block: suspend () -> InstalledLocalModel
    ): Result<InstalledLocalModel> = withContext(Dispatchers.IO) {
        if (!_transferState.compareAndSet(ModelTransferState.Idle, initialState)) {
            return@withContext Result.failure(IllegalStateException("Another model transfer is already in progress."))
        }
        cancelRequested = false
        try {
            modelsDir.mkdirs()
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(if (cancelRequested) IOException("Model transfer canceled.", e) else e)
        } finally {
            activeCall = null
            _transferState.value = ModelTransferState.Idle
        }
    }

    private fun install(source: File, fileName: String): InstalledLocalModel {
        val targetFile = File(modelsDir, fileName)
        if (targetFile.exists()) targetFile.delete()
        if (!source.renameTo(targetFile)) {
            source.copyTo(targetFile, overwrite = true)
            source.delete()
        }
        refreshInstalledModels()
        return InstalledLocalModel(
            fileName = targetFile.name,
            filePath = targetFile.absolutePath,
            sizeBytes = targetFile.length(),
            displayName = LocalModelCatalog.displayNameForFileName(targetFile.name)
        )
    }

    private fun requireFreeSpace(neededBytes: Long) {
        val free = modelsDir.usableSpace
        if (free < neededBytes + FREE_SPACE_MARGIN_BYTES) {
            throw ModelDownloadException(
                "Not enough storage: this needs ${LocalModelCatalog.formatByteSize(neededBytes + FREE_SPACE_MARGIN_BYTES)} " +
                    "and ${LocalModelCatalog.formatByteSize(free)} is free."
            )
        }
    }

    /**
     * The first time a model runs, the engine writes a cache about as large as the model itself. If the
     * storage fills up halfway, native code aborts the whole app and nothing here can catch that, so the
     * space is checked up front. [markEngineCacheReady] records a finished cache, which needs no space.
     */
    fun requireSpaceForEngineCache(modelFile: File, backend: String) {
        val recordedBytes = runCatching { readyMarker(modelFile, backend).readText().trim().toLong() }.getOrNull()
        val missingBytes = missingEngineCacheSpace(
            modelBytes = modelFile.length(),
            freeBytes = cacheDir.usableSpace,
            recordedCacheBytes = recordedBytes,
            currentCacheBytes = engineCacheBytes(modelFile)
        )
        if (missingBytes > 0L) {
            throw ModelStorageException(
                "Not enough storage to start the AI model. Free up ${LocalModelCatalog.formatByteSize(missingBytes)} and try again."
            )
        }
    }

    fun markEngineCacheReady(modelFile: File, backend: String) {
        runCatching { readyMarker(modelFile, backend).writeText(engineCacheBytes(modelFile).toString()) }
    }

    private fun readyMarker(modelFile: File, backend: String) = File(cacheDir, "$backend-${modelFile.name}.ready")

    private fun engineCacheBytes(modelFile: File): Long =
        cacheDir.listFiles().orEmpty().filter { it.name.startsWith(modelFile.name) }.sumOf { it.length() }

    private fun partFileFor(fileName: String) = File(modelsDir, "$fileName.part")

    fun deleteModel(filePath: String): Boolean {
        val file = File(filePath)
        val canonicalModelsDir = runCatching { modelsDir.canonicalPath }.getOrNull()
        val canonicalTarget = runCatching { file.canonicalPath }.getOrNull()
        val allowed = canonicalModelsDir != null &&
            canonicalTarget != null &&
            canonicalTarget.startsWith(canonicalModelsDir + File.separator)
        val deleted = if (allowed && file.exists()) file.delete() else false
        if (deleted) {
            runCatching {
                cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            }
            refreshInstalledModels()
        }
        return deleted
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_')
        return if (base.endsWith(LocalModelCatalog.MODEL_EXTENSION, ignoreCase = true)) {
            base
        } else {
            "imported_model${LocalModelCatalog.MODEL_EXTENSION}"
        }
    }

    companion object {
        private const val PROGRESS_UPDATE_INTERVAL_BYTES = 1024L * 1024L
        private const val COPY_BUFFER_BYTES = 128 * 1024
        private const val FREE_SPACE_MARGIN_BYTES = 300L * 1024 * 1024
        private const val HTTP_PARTIAL_CONTENT = 206
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416

        private fun defaultDownloadClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            // The download host redirects to its CDN, but never away from HTTPS.
            .followSslRedirects(false)
            .build()
    }
}

/** A download failure whose message is already written for the user. */
private class ModelDownloadException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Thrown before the engine starts, because running out of space inside it would crash the app. */
class ModelStorageException(message: String) : IOException(message)

private const val WRONG_FILE =
    "The downloaded file is not the expected AI model, so it was deleted. Please download it again."

private const val STORAGE_FULL = "The phone ran out of storage. Free some space, then try again."

private fun IOException.isStorageFull() = message.orEmpty().contains("ENOSPC")

internal fun sha256Hex(input: InputStream, onChunk: () -> Unit = {}): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(1024 * 1024)
    while (true) {
        onChunk()
        val count = input.read(buffer)
        if (count < 0) break
        digest.update(buffer, 0, count)
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

private const val ENGINE_CACHE_MARGIN_BYTES = 200L * 1024 * 1024

/** How many bytes must be freed before the engine can safely build its cache; 0 when it can start. */
internal fun missingEngineCacheSpace(
    modelBytes: Long,
    freeBytes: Long,
    recordedCacheBytes: Long?,
    currentCacheBytes: Long
): Long {
    val isCacheComplete = recordedCacheBytes != null && currentCacheBytes >= recordedCacheBytes
    if (isCacheComplete) return 0L
    return (modelBytes + ENGINE_CACHE_MARGIN_BYTES - freeBytes).coerceAtLeast(0L)
}

/** Socket errors read like "Software caused connection abort", which tells the user nothing. */
internal fun describeDownloadFailure(error: IOException, hasProgress: Boolean): String = when {
    error.isStorageFull() -> STORAGE_FULL
    hasProgress -> "The connection was lost. Your progress is kept, so you can resume."
    else -> "Could not connect. Check your internet connection and try again."
}
