package com.receipttracker.app.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.ReceiptExtractionResult
import com.receipttracker.app.data.model.ReceiptJsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

sealed class ExtractionOutcome {
    data class Success(val result: ReceiptExtractionResult) : ExtractionOutcome()
    data class Error(
        val message: String,
        val isAuthError: Boolean = false,
        val needsSetup: Boolean = isAuthError
    ) : ExtractionOutcome()
}

object GeminiResponseParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun parseExtractionResponse(responseBody: String, defaultCurrency: String = "USD"): ReceiptExtractionResult {
        val root = json.parseToJsonElement(responseBody).jsonObject
        val candidates = root["candidates"]?.jsonArray
            ?: throw IllegalStateException("Gemini response contained no candidates.")
        if (candidates.isEmpty()) {
            val blockReason = root["promptFeedback"]?.jsonObject
                ?.get("blockReason")?.jsonPrimitive?.content
            throw IllegalStateException(
                if (blockReason != null) "Request blocked by Gemini: $blockReason"
                else "Gemini returned an empty candidates list."
            )
        }

        val firstCandidate = candidates[0].jsonObject
        val parts = firstCandidate["content"]?.jsonObject
            ?.get("parts")?.jsonArray
            ?: throw IllegalStateException("Gemini candidate contained no content parts.")

        // One answer can be split across parts mid-string, so they are joined without a separator.
        val rawJsonText = parts.map { it.jsonObject }
            .filterNot { it["thought"]?.jsonPrimitive?.booleanOrNull == true }
            .mapNotNull { it["text"]?.jsonPrimitive?.contentOrNull }
            .joinToString(separator = "")
            .trim()

        if (rawJsonText.isEmpty()) {
            throw IllegalStateException("Gemini returned empty text output.")
        }

        return ReceiptJsonParser.parseReceiptJson(rawJsonText, defaultCurrency)
    }

    fun parseErrorMessage(errorBody: String?): String? {
        if (errorBody.isNullOrBlank()) return null
        return runCatching {
            val root = json.parseToJsonElement(errorBody).jsonObject
            root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
        }.getOrNull()
    }
}

class GeminiReceiptExtractor(
    private val client: OkHttpClient = defaultHttpClient()
) {
    suspend fun extractFromImages(
        imageFiles: List<File>,
        apiKey: String,
        model: String,
        defaultCurrency: String
    ): ExtractionOutcome = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext ExtractionOutcome.Error(
                message = "No Gemini API key configured. Add your key in Settings first.",
                isAuthError = true
            )
        }
        if (!isWellFormedKey(trimmedKey)) {
            return@withContext ExtractionOutcome.Error(MALFORMED_KEY, isAuthError = true)
        }
        val existingFiles = imageFiles.filter { it.exists() && it.length() > 0L }
        if (existingFiles.isEmpty()) {
            return@withContext ExtractionOutcome.Error("No receipt images available to analyze.")
        }

        val payload = try {
            buildExtractionPayload(existingFiles, defaultCurrency)
        } catch (e: IOException) {
            return@withContext ExtractionOutcome.Error("Failed to read receipt image: ${e.message}")
        }

        try {
            client.newCall(generateRequest(trimmedKey, model, payload)).await().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext mapHttpError(response.code, body)
                }
                ExtractionOutcome.Success(GeminiResponseParser.parseExtractionResponse(body, defaultCurrency))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ExtractionOutcome.Error(
                if (e is SocketTimeoutException) {
                    "Gemini took too long to answer. Please try again."
                } else {
                    "Could not reach Gemini. Check your internet connection and try again."
                }
            )
        } catch (e: Exception) {
            ExtractionOutcome.Error("Could not parse Gemini output: ${e.localizedMessage ?: e::class.simpleName}")
        }
    }

    suspend fun testConnection(apiKey: String, model: String): Result<String> = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter an API key first."))
        }
        if (!isWellFormedKey(trimmedKey)) {
            return@withContext Result.failure(IllegalArgumentException(MALFORMED_KEY))
        }

        val payload = buildJsonObject {
            putJsonArray("contents") {
                addJsonObject {
                    putJsonArray("parts") {
                        addJsonObject {
                            put("text", "Reply with the single word OK.")
                        }
                    }
                }
            }
        }

        try {
            client.newCall(generateRequest(trimmedKey, model, payload)).await().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    Result.success("Connected to ${model.trim()}")
                } else {
                    Result.failure(IllegalStateException(mapHttpError(response.code, body).message))
                }
            }
        } catch (e: IOException) {
            Result.failure(IOException("Could not reach Gemini. Check your internet connection.", e))
        }
    }

    private fun generateRequest(apiKey: String, model: String, payload: JsonObject): Request = Request.Builder()
        .url("$BASE_URL/models/${model.trim()}:generateContent")
        .addHeader("x-goog-api-key", apiKey)
        .addHeader("Content-Type", "application/json")
        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        .build()

    /** Runs the call so that leaving the screen aborts the upload instead of letting it finish. */
    private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                continuation.resume(response) { _, unused, _ -> unused.close() }
            }
        })
    }

    /** Keeps the whole request under Gemini's 20 MB limit once images are base64 encoded. */
    private fun readForUpload(file: File, pageCount: Int): ByteArray {
        val budget = MAX_UPLOAD_BYTES / pageCount
        if (file.length() <= budget) return file.readBytes()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val options = BitmapFactory.Options().apply {
            inSampleSize = if (maxOf(bounds.outWidth, bounds.outHeight) > 3000) 2 else 1
        }
        val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return file.readBytes()
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun buildExtractionPayload(
        imageFiles: List<File>,
        defaultCurrency: String
    ): JsonObject {
        val categoryNames = GroceryCategory.readerChoices.map { it.name }
        val prompt = buildString {
            appendLine("You are an accurate grocery receipt parser.")
            appendLine("The attached image(s) are pages of a single grocery receipt, in order from top to bottom.")
            appendLine("Do NOT duplicate items that overlap between consecutive pages.")
            appendLine("Rules:")
            appendLine("1. Extract storeName, storeAddress (if visible), purchaseDate (YYYY-MM-DD format if visible), and 3-letter ISO currency code (default $defaultCurrency if not clearly printed).")
            appendLine("2. Extract every purchased line item with:")
            appendLine("   - rawText: exact abbreviated text printed on the receipt")
            appendLine("   - name: clean human-readable product name (expand abbreviations like 'GV 2% MLK' -> 'Great Value 2% Milk')")
            appendLine("   - quantity: numeric quantity or weight (e.g. 1, 2, 1.42)")
            appendLine("   - unit: e.g. 'ea', 'lb', 'kg', 'g', 'oz', 'L' when clear")
            appendLine("   - unitPrice: unit price if printed or derivable")
            appendLine("   - totalPrice: final extended line price (positive number)")
            appendLine("   - category: one of ${categoryNames.joinToString(", ")}")
            appendLine("3. Report discounts as a POSITIVE total amount saved (coupons, loyalty savings, multi-buy discounts). Do NOT include discount lines as separate negative line items if already aggregated into discounts.")
            appendLine("4. Report tax as a positive number (0 if none or tax-inclusive without breakdown).")
            appendLine("5. Report total as the final grand total printed on the receipt.")
            appendLine("6. Double-check all decimal points and digits carefully.")
        }

        val parts: JsonArray = buildJsonArray {
            addJsonObject { put("text", prompt) }
            imageFiles.forEach { file ->
                val encoded = Base64.encodeToString(readForUpload(file, imageFiles.size), Base64.NO_WRAP)
                addJsonObject {
                    putJsonObject("inline_data") {
                        put("mime_type", "image/jpeg")
                        put("data", encoded)
                    }
                }
            }
        }

        val responseSchema = buildJsonObject {
            put("type", "OBJECT")
            putJsonObject("properties") {
                putJsonObject("storeName") {
                    put("type", "STRING")
                    put("description", "Merchant or supermarket name.")
                }
                putJsonObject("storeAddress") {
                    put("type", "STRING")
                    put("description", "Store address or city if visible.")
                }
                putJsonObject("purchaseDate") {
                    put("type", "STRING")
                    put("description", "Purchase date formatted as YYYY-MM-DD.")
                }
                putJsonObject("currency") {
                    put("type", "STRING")
                    put("description", "3-letter ISO currency code such as USD, EUR, GBP, CAD, SGD.")
                }
                putJsonObject("subtotal") {
                    put("type", "NUMBER")
                    put("description", "Subtotal before tax and/or discounts if printed.")
                }
                putJsonObject("tax") {
                    put("type", "NUMBER")
                    put("description", "Total sales tax or VAT amount (0 if none).")
                }
                putJsonObject("discounts") {
                    put("type", "NUMBER")
                    put("description", "Total discounts/coupons saved as a positive number (0 if none).")
                }
                putJsonObject("total") {
                    put("type", "NUMBER")
                    put("description", "Final grand total paid.")
                }
                putJsonObject("items") {
                    put("type", "ARRAY")
                    put("description", "Individual purchased items without duplicates across overlapping pages.")
                    putJsonObject("items") {
                        put("type", "OBJECT")
                        putJsonObject("properties") {
                            putJsonObject("rawText") {
                                put("type", "STRING")
                                put("description", "Exact printed text for the item line.")
                            }
                            putJsonObject("name") {
                                put("type", "STRING")
                                put("description", "Normalized readable product name.")
                            }
                            putJsonObject("quantity") {
                                put("type", "NUMBER")
                                put("description", "Item count or weight.")
                            }
                            putJsonObject("unit") {
                                put("type", "STRING")
                                put("description", "Unit such as ea, lb, kg, oz.")
                            }
                            putJsonObject("unitPrice") {
                                put("type", "NUMBER")
                                put("description", "Price per single unit or weight unit if shown.")
                            }
                            putJsonObject("totalPrice") {
                                put("type", "NUMBER")
                                put("description", "Line item total price.")
                            }
                            putJsonObject("category") {
                                put("type", "STRING")
                                putJsonArray("enum") {
                                    categoryNames.forEach { add(it) }
                                }
                            }
                        }
                        putJsonArray("required") {
                            add("rawText")
                            add("name")
                            add("quantity")
                            add("totalPrice")
                            add("category")
                        }
                    }
                }
                putJsonObject("notes") {
                    put("type", "STRING")
                    put("description", "Optional brief note about blurry text or ambiguities.")
                }
            }
            putJsonArray("required") {
                add("storeName")
                add("currency")
                add("tax")
                add("discounts")
                add("total")
                add("items")
            }
        }

        return buildJsonObject {
            putJsonArray("contents") {
                addJsonObject {
                    put("parts", parts)
                }
            }
            putJsonObject("generationConfig") {
                put("responseMimeType", "application/json")
                put("responseSchema", responseSchema)
            }
        }
    }

    private fun mapHttpError(code: Int, body: String): ExtractionOutcome.Error {
        val detail = GeminiResponseParser.parseErrorMessage(body)
        return when (code) {
            400 -> ExtractionOutcome.Error(
                message = detail ?: "Invalid request sent to Gemini (HTTP 400).",
                isAuthError = detail?.contains("API key", ignoreCase = true) == true
            )
            401, 403 -> ExtractionOutcome.Error(
                message = detail ?: "Gemini API key was rejected (HTTP $code). Check your key in Settings.",
                isAuthError = true
            )
            404 -> ExtractionOutcome.Error(
                message = "This Gemini model is not available to your account. Pick another model in Settings.",
                needsSetup = true
            )
            429 -> ExtractionOutcome.Error(
                message = "Gemini API rate limit or quota reached (HTTP 429). Please wait and retry."
            )
            in 500..599 -> ExtractionOutcome.Error(
                message = "Gemini service is temporarily unavailable (HTTP $code). Please retry."
            )
            else -> ExtractionOutcome.Error(
                message = detail ?: "Gemini request failed (HTTP $code)."
            )
        }
    }

    companion object {
        private const val MALFORMED_KEY =
            "This API key contains a character that keys never have. Copy it again from Google AI Studio."
        private const val MAX_UPLOAD_BYTES = 12L * 1024 * 1024
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /** OkHttp rejects other characters with an exception that quotes the whole key, which would then be logged. */
        internal fun isWellFormedKey(key: String): Boolean = key.isNotEmpty() && key.all { it in '!'..'~' }

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            // Current Gemini models think before answering, so a long receipt can take over a minute.
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
