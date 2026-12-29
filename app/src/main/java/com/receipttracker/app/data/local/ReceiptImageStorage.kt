package com.receipttracker.app.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

class ReceiptImageStorage(private val context: Context) {

    private val receiptsDir: File
        get() = File(context.filesDir, "receipts").apply {
            if (!exists()) mkdirs()
        }

    suspend fun copyScannedImages(uris: List<Uri>): List<String> = withContext(Dispatchers.IO) {
        val batchId = UUID.randomUUID().toString().take(8)
        uris.mapIndexedNotNull { index, uri ->
            saveUriAsJpeg(uri, "receipt_${batchId}_p${index + 1}.jpg")
        }.also { scannerCopies().forEach { it.delete() } }
    }

    /** The scanner leaves its own copy of every page in the cache, where it would outlive a deleted receipt. */
    private fun scannerCopies(): List<File> = File(context.cacheDir, SCANNER_CACHE).listFiles().orEmpty().toList()

    private fun saveUriAsJpeg(uri: Uri, fileName: String): String? {
        val targetFile = File(receiptsDir, fileName)
        return try {
            val bounds = readBounds(uri) ?: return null
            val scale = scaleFor(bounds.outWidth, bounds.outHeight)
            if (scale >= 1f && bounds.outMimeType == "image/jpeg") {
                // Already small enough: keep the scanner's own file, recompressing only blurs digits.
                val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(targetFile).use { output -> input.copyTo(output) }
                }
                if (copied == null) return null
            } else {
                val bitmap = decodeScaled(uri, bounds, scale) ?: return null
                FileOutputStream(targetFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                }
                bitmap.recycle()
            }
            targetFile.absolutePath
        } catch (e: Exception) {
            Log.w(TAG, "Could not store scanned page", e)
            targetFile.delete()
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Not enough memory for scanned page", e)
            targetFile.delete()
            null
        }
    }

    private fun readBounds(uri: Uri): BitmapFactory.Options? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val stream = context.contentResolver.openInputStream(uri) ?: return null
        // Always returns null when only the bounds are read; the size arrives in the options.
        stream.use { BitmapFactory.decodeStream(it, null, options) }
        return options.takeIf { it.outWidth > 0 && it.outHeight > 0 }
    }

    private fun decodeScaled(uri: Uri, bounds: BitmapFactory.Options, scale: Float): Bitmap? {
        var sampleSize = 1
        while (scale * sampleSize * 2 <= 1f) sampleSize *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        } ?: return null

        val width = (bounds.outWidth * scale).roundToInt().coerceAtLeast(1)
        val height = (bounds.outHeight * scale).roundToInt().coerceAtLeast(1)
        if (decoded.width <= width && decoded.height <= height) return decoded
        val scaled = Bitmap.createScaledBitmap(decoded, width, height, true)
        if (scaled != decoded) decoded.recycle()
        return scaled
    }

    /**
     * Stores a photo from a backup under [fileName], which must not come from that backup.
     * Returns null if it is not a JPEG, the only format this app stores.
     */
    fun addPhoto(photo: InputStream, fileName: String): String? {
        if (receiptsDir.usableSpace < MIN_FREE_BYTES) throw IOException("There is not enough free space for the photos.")
        val file = File(receiptsDir, fileName)
        try {
            FileOutputStream(file).use { photo.copyTo(it) }
            val isJpeg = file.inputStream().use { input -> JPEG_START.all { it == input.read() } }
            if (isJpeg) return file.absolutePath
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        file.delete()
        return null
    }

    /** Keeps only files this class stored itself, so a forged path can never be read, uploaded or deleted. */
    fun ownScans(paths: List<String>): List<String> = paths.filter { isDirectlyInside(receiptsDir, it) }

    suspend fun deleteImages(paths: List<String>) = withContext(Dispatchers.IO) {
        ownScans(paths).forEach { path -> runCatching { File(path).delete() } }
    }

    /**
     * Removes scans that no saved receipt points to, e.g. when the app was killed mid-review.
     * Recent files are left alone because they may belong to a receipt still being reviewed.
     */
    suspend fun deleteOrphans(referencedPaths: Set<String>, nowMs: Long = System.currentTimeMillis()) =
        withContext(Dispatchers.IO) {
            val referencedNames = referencedPaths.map { File(it).name }.toSet()
            // Not the newest: a scan can be on its way when Android restarts the app behind the scanner.
            scannerCopies().filter { nowMs - it.lastModified() > SCANNER_COPY_AGE_MS }.forEach { it.delete() }
            receiptsDir.listFiles().orEmpty()
                .filter { it.isFile && it.name !in referencedNames && nowMs - it.lastModified() > ORPHAN_AGE_MS }
                .forEach { it.delete() }
        }

    companion object {
        private const val TAG = "ReceiptImageStorage"
        private const val SCANNER_CACHE = "mlkit_docscan_ui_client"
        private const val MAX_EDGE_PX = 4096
        private const val MAX_PIXELS = 8_000_000
        private const val JPEG_QUALITY = 90
        private val JPEG_START = listOf(0xFF, 0xD8, 0xFF)
        private const val MIN_FREE_BYTES = 200L * 1024 * 1024
        private const val SCANNER_COPY_AGE_MS = 60L * 60 * 1000
        private const val ORPHAN_AGE_MS = 7L * 24 * 60 * 60 * 1000

        internal fun isDirectlyInside(directory: File, path: String): Boolean = try {
            File(path).canonicalFile.parentFile == directory.canonicalFile
        } catch (_: IOException) {
            false
        }

        /**
         * Receipts are long and narrow, so capping the long edge tightly makes the print unreadable
         * (1600 px on a 1:4 receipt leaves 400 px of width). Total pixels are capped instead.
         */
        internal fun scaleFor(width: Int, height: Int): Float {
            val edgeScale = MAX_EDGE_PX.toFloat() / max(width, height)
            val areaScale = sqrt(MAX_PIXELS.toDouble() / (width.toDouble() * height)).toFloat()
            return min(1f, min(edgeScale, areaScale))
        }
    }
}
