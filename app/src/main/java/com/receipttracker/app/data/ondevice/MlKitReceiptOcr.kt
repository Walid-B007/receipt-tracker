package com.receipttracker.app.data.ondevice

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class MlKitReceiptOcr(private val context: Context) {

    suspend fun recognizePages(imageFiles: List<File>): String = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val allPages = mutableListOf<List<OcrLine>>()
            val fallbackTexts = mutableListOf<String>()

            for (file in imageFiles) {
                if (!file.exists() || file.length() <= 0L) continue
                val image = InputImage.fromFilePath(context, Uri.fromFile(file))
                val visionText = processImage(recognizer, image)
                val ocrLines = mutableListOf<OcrLine>()
                var syntheticTop = 0
                for (block in visionText.textBlocks) {
                    for (line in block.lines) {
                        val box = line.boundingBox
                        if (box != null) {
                            ocrLines.add(
                                OcrLine(
                                    text = line.text,
                                    left = box.left,
                                    top = box.top,
                                    right = box.right,
                                    bottom = box.bottom
                                )
                            )
                        } else {
                            ocrLines.add(
                                OcrLine(
                                    text = line.text,
                                    left = 0,
                                    top = syntheticTop,
                                    right = line.text.length * 10,
                                    bottom = syntheticTop + 20
                                )
                            )
                            syntheticTop += 30
                        }
                    }
                }
                if (ocrLines.isNotEmpty()) {
                    allPages.add(ocrLines)
                } else if (visionText.text.isNotBlank()) {
                    fallbackTexts.add(visionText.text.trim())
                }
            }

            val formatted = ReceiptOcrLayoutFormatter.formatPages(allPages)
            if (formatted.isNotBlank()) formatted
            else fallbackTexts.joinToString(separator = "\n\n")
        } finally {
            recognizer.close()
        }
    }

    private suspend fun processImage(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        image: InputImage
    ): Text = suspendCancellableCoroutine { continuation ->
        recognizer.process(image)
            .addOnSuccessListener { result ->
                if (continuation.isActive) {
                    continuation.resume(result)
                }
            }
            .addOnFailureListener { exception ->
                if (continuation.isActive) {
                    continuation.resumeWithException(exception)
                }
            }
            .addOnCanceledListener {
                if (continuation.isActive) {
                    continuation.cancel()
                }
            }
    }
}
