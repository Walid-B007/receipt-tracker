package com.receipttracker.app.data.ondevice

import android.util.Log
import com.receipttracker.app.BuildConfig
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LiteRtLmJniException
import com.google.ai.edge.litertlm.SamplerConfig
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.PrintedReceiptParser
import com.receipttracker.app.data.model.ReceiptExtractionResult
import com.receipttracker.app.data.model.ReceiptGrounding
import com.receipttracker.app.data.model.ReceiptJsonParser
import com.receipttracker.app.data.remote.ExtractionOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class LocalLlmReceiptExtractor(
    private val ocr: MlKitReceiptOcr,
    private val modelManager: LocalModelManager
) {
    private val engineMutex = Mutex()
    private var cachedEngine: Engine? = null
    private var cachedModelPath: String? = null
    private var cachedPreferGpu: Boolean? = null
    private var activeBackendLabel: String = CPU_LABEL

    suspend fun unloadModel() {
        engineMutex.withLock {
            unloadModelLocked()
        }
    }

    private fun unloadModelLocked() {
        runCatching { cachedEngine?.close() }
        cachedEngine = null
        cachedModelPath = null
        cachedPreferGpu = null
    }

    private fun getOrInitEngineLocked(
        modelFile: File,
        preferGpu: Boolean,
        onProgress: (String) -> Unit
    ): Engine {
        val existing = cachedEngine
        if (existing != null && cachedModelPath == modelFile.absolutePath && cachedPreferGpu == preferGpu) {
            return existing
        }

        unloadModelLocked()
        modelManager.cacheDir.mkdirs()

        if (preferGpu) {
            onProgress("Loading the AI model...")
            try {
                modelManager.requireSpaceForEngineCache(modelFile, GPU_LABEL)
                val gpuConfig = EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.GPU(),
                    maxNumTokens = MAX_NUM_TOKENS,
                    cacheDir = modelManager.cacheDir.absolutePath
                )
                val engine = Engine(gpuConfig)
                engine.initialize()
                modelManager.markEngineCacheReady(modelFile, GPU_LABEL)
                cachedEngine = engine
                cachedModelPath = modelFile.absolutePath
                cachedPreferGpu = true
                activeBackendLabel = GPU_LABEL
                return engine
            } catch (_: Throwable) {
                // Fall back to CPU backend if GPU/OpenCL initialization fails on this device or model.
            }
        }

        onProgress(if (preferGpu) "Loading the AI model on the CPU..." else "Loading the AI model...")
        modelManager.requireSpaceForEngineCache(modelFile, CPU_LABEL)
        val cpuConfig = EngineConfig(
            modelPath = modelFile.absolutePath,
            backend = Backend.CPU(),
            maxNumTokens = MAX_NUM_TOKENS,
            cacheDir = modelManager.cacheDir.absolutePath
        )
        val engine = Engine(cpuConfig)
        engine.initialize()
        modelManager.markEngineCacheReady(modelFile, CPU_LABEL)
        cachedEngine = engine
        cachedModelPath = modelFile.absolutePath
        cachedPreferGpu = preferGpu
        activeBackendLabel = CPU_LABEL
        return engine
    }

    suspend fun extractFromImages(
        imageFiles: List<File>,
        modelPath: String,
        preferGpu: Boolean,
        defaultCurrency: String,
        onProgress: (String) -> Unit = {}
    ): ExtractionOutcome = withContext(Dispatchers.IO) {
        val existingFiles = imageFiles.filter { it.exists() && it.length() > 0L }
        if (existingFiles.isEmpty()) {
            return@withContext ExtractionOutcome.Error("No receipt images available to analyze.")
        }

        val modelFile = modelManager.resolveModelFile(modelPath)
            ?: return@withContext ExtractionOutcome.Error(
                message = "No on-device AI model installed. Download or import a .litertlm model in Settings.",
                needsSetup = true
            )

        onProgress("Finding the text on the receipt...")
        val ocrText = try {
            PrintedReceiptParser.repairAmounts(ocr.recognizePages(existingFiles))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext ExtractionOutcome.Error(
                "The text on the image could not be read: ${e.localizedMessage ?: e::class.simpleName}"
            )
        }

        if (ocrText.isBlank()) {
            return@withContext ExtractionOutcome.Error(
                "No readable text was found on the receipt. Try a sharper, better lit photo."
            )
        }

        val isQwen3 = modelFile.name.contains("qwen3", ignoreCase = true)
        val userPrompt = buildUserPrompt(
            ocrText = ocrText,
            defaultCurrency = defaultCurrency,
            appendNoThink = isQwen3
        )

        val rawOutput = try {
            engineMutex.withLock {
                try {
                    generateLocked(modelFile, preferGpu, userPrompt, onProgress)
                } catch (e: LiteRtLmJniException) {
                    // Some GPU drivers load a model but fail once it runs, so the CPU gets one try.
                    if (!preferGpu || activeBackendLabel != GPU_LABEL) throw e
                    onProgress("The GPU could not run the model, trying the CPU...")
                    unloadModelLocked()
                    generateLocked(modelFile, preferGpu = false, userPrompt, onProgress)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: OutOfMemoryError) {
            unloadModel()
            return@withContext ExtractionOutcome.Error(
                "Device ran out of memory running the local model. Try switching to CPU or a smaller .litertlm model in Settings."
            )
        } catch (e: LinkageError) {
            return@withContext ExtractionOutcome.Error("The local AI engine is not supported on this device.")
        } catch (e: ModelStorageException) {
            return@withContext ExtractionOutcome.Error(e.message.orEmpty())
        } catch (e: Exception) {
            return@withContext ExtractionOutcome.Error(
                "Local AI inference failed: ${e.localizedMessage ?: e::class.simpleName}"
            )
        }

        // Receipts are private: debug builds only, and only after: adb shell setprop log.tag.ReceiptLlm DEBUG
        if (BuildConfig.DEBUG && Log.isLoggable(LOG_TAG, Log.DEBUG)) Log.d(LOG_TAG, "OCR:\n$ocrText\nANSWER:\n$rawOutput")

        if (rawOutput.isBlank()) {
            return@withContext ExtractionOutcome.Error("Local AI model returned an empty response.")
        }

        val printed = PrintedReceiptParser.parse(ocrText, defaultCurrency)
        val answer = try {
            ReceiptJsonParser.parseReceiptJson(rawOutput, defaultCurrency)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
        when {
            answer != null -> ExtractionOutcome.Success(ReceiptGrounding.ground(answer, printed))
            // Without a usable answer the printed rows still save the user from typing everything.
            printed.items.isNotEmpty() -> ExtractionOutcome.Success(
                ReceiptGrounding.ground(ReceiptExtractionResult(currency = defaultCurrency), printed)
            )
            else -> ExtractionOutcome.Error(UNREADABLE_ANSWER)
        }
    }

    private suspend fun generateLocked(
        modelFile: File,
        preferGpu: Boolean,
        userPrompt: String,
        onProgress: (String) -> Unit
    ): String {
        val engine = getOrInitEngineLocked(modelFile, preferGpu, onProgress)
        val conversationConfig = ConversationConfig(
            systemInstruction = Contents.of(buildSystemPrompt()),
            samplerConfig = SamplerConfig(topK = 20, topP = 0.9, temperature = 0.1)
        )
        onProgress("Reading the items...")
        val output = StringBuilder()
        var reportedItems = 0
        engine.createConversation(conversationConfig).use { conversation ->
            conversation.sendMessageStream(userPrompt).collect { chunk ->
                output.append(chunk.toString())
                val items = output.split("\"rawText\"").size - 1
                if (items > reportedItems) {
                    reportedItems = items
                    onProgress("Reading the items... $items found")
                }
            }
        }
        return output.toString()
    }

    suspend fun testLocalModel(
        modelPath: String,
        preferGpu: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        val modelFile = modelManager.resolveModelFile(modelPath)
            ?: return@withContext Result.failure(
                IllegalStateException("No .litertlm model installed yet.")
            )
        val isQwen3 = modelFile.name.contains("qwen3", ignoreCase = true)
        val prompt = if (isQwen3) "Reply with the single word OK.\n/no_think" else "Reply with the single word OK."

        try {
            engineMutex.withLock {
                val engine = getOrInitEngineLocked(modelFile, preferGpu) {}
                val conversationConfig = ConversationConfig(
                    samplerConfig = SamplerConfig(
                        topK = 10,
                        topP = 0.9,
                        temperature = 0.0
                    )
                )
                val sb = StringBuilder()
                engine.createConversation(conversationConfig).use { conversation ->
                    conversation.sendMessageStream(prompt).collect { chunk ->
                        sb.append(chunk.toString())
                    }
                }
                val note = if (preferGpu && activeBackendLabel == CPU_LABEL) " The GPU cannot run it on this phone." else ""
                Result.success("The model works, running on the $activeBackendLabel.$note")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: OutOfMemoryError) {
            unloadModel()
            Result.failure(IllegalStateException("Out of memory loading ${modelFile.name}. Try a smaller model or CPU backend."))
        } catch (_: LinkageError) {
            Result.failure(IllegalStateException("The local AI engine is not supported on this device."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildSystemPrompt(): String =
        "You turn the text of grocery receipts into JSON. Copy every number exactly as printed and never calculate one. Answer with JSON only."

    /** Small models follow a worked example far better than a long list of rules. */
    private fun buildUserPrompt(
        ocrText: String,
        defaultCurrency: String,
        appendNoThink: Boolean
    ): String = buildString {
        appendLine("Turn the receipt into one JSON object with these fields: storeName, storeAddress, purchaseDate (YYYY-MM-DD), currency (3-letter code, $defaultCurrency if not printed), items, discounts, tax, total.")
        appendLine("items has one entry for EVERY product row: rawText, name (readable, abbreviations written out), quantity, unit (only for weighed items), totalPrice, category.")
        appendLine("category is one of: ${GroceryCategory.readerChoices.joinToString(", ") { it.name }}")
        appendLine("Discount rows are not items; discounts is their sum as a positive number.")
        appendLine("total is the number printed next to TOTAL. Do not add tax to it.")
        appendLine("Rows repeated at the start of a new page are the same product, so list them once.")
        appendLine()
        appendLine("Example receipt:")
        appendLine("FRESH MART")
        appendLine("2026-03-15 10:22")
        appendLine("GV 2% MLK    3.98")
        appendLine("BANANAS 1.2 kg    1.44")
        appendLine("COUPON    -0.50")
        appendLine("TOTAL    4.92")
        appendLine("Example answer:")
        appendLine("""{"storeName":"Fresh Mart","purchaseDate":"2026-03-15","currency":"$defaultCurrency","items":[{"rawText":"GV 2% MLK","name":"Great Value 2% Milk","quantity":1,"totalPrice":3.98,"category":"DAIRY_EGGS"},{"rawText":"BANANAS 1.2 kg","name":"Bananas","quantity":1.2,"unit":"kg","totalPrice":1.44,"category":"PRODUCE"}],"discounts":0.50,"tax":0,"total":4.92}""")
        appendLine()
        appendLine("Receipt:")
        appendLine(ocrText)
        append("Answer:")
        if (appendNoThink) append("\n/no_think")
    }

    companion object {
        private const val MAX_NUM_TOKENS = 4096
        private const val LOG_TAG = "ReceiptLlm"
        private const val GPU_LABEL = "GPU"
        private const val CPU_LABEL = "CPU"
        private const val UNREADABLE_ANSWER =
            "The local model's answer could not be read as a receipt. Retry, or enter the receipt manually."
    }
}
