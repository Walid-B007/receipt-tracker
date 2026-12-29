package com.receipttracker.app.data.ondevice

import java.util.Locale

data class LocalModelPreset(
    val id: String,
    val displayName: String,
    val fileName: String,
    val sizeBytes: Long,
    /** Points at one fixed revision, so the file behind it cannot be swapped later. */
    val downloadUrl: String,
    /** Published checksum of exactly that file; anything else is never handed to the native engine. */
    val sha256: String,
    val description: String,
    val isRecommended: Boolean = false
) {
    val sizeLabel: String get() = LocalModelCatalog.formatByteSize(sizeBytes)
}

data class InstalledLocalModel(
    val fileName: String,
    val filePath: String,
    val sizeBytes: Long,
    val displayName: String
)

object LocalModelCatalog {
    const val MODEL_EXTENSION = ".litertlm"

    val PRESETS: List<LocalModelPreset> = listOf(
        LocalModelPreset(
            id = "qwen3_4b_mixed_int4",
            displayName = "Qwen3 4B (INT4)",
            fileName = "qwen3_4b_mixed_int4.litertlm",
            sizeBytes = 2_272_935_936L,
            downloadUrl = "https://huggingface.co/litert-community/Qwen3-4B/resolve/69b011704fdc6859cee4413087e4b6487537afbc/qwen3_4b_mixed_int4.litertlm",
            sha256 = "4877b236f09c0b519958612afeb3c6fc6575c7ce56080d0d3a5406150e0ff9ce",
            description = "Most accurate. For phones with 12 GB of RAM or more, such as the Galaxy S26 Ultra.",
            isRecommended = true
        ),
        LocalModelPreset(
            id = "qwen2_5_1_5b_q8",
            displayName = "Qwen2.5 1.5B Instruct (Q8)",
            fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            sizeBytes = 1_597_922_856L,
            downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/60257f9f1d00ca1f24cc5ce3b829b4139be1ca2b/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            sha256 = "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e",
            description = "Smaller and faster. Best for short receipts.",
            isRecommended = false
        )
    )

    fun displayNameForFileName(fileName: String): String {
        val preset = PRESETS.firstOrNull { it.fileName.equals(fileName, ignoreCase = true) }
        if (preset != null) return preset.displayName
        val withoutExt = fileName.removeSuffix(MODEL_EXTENSION).removeSuffix(MODEL_EXTENSION.uppercase(Locale.US))
        return withoutExt
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { fileName }
    }

    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.0f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
