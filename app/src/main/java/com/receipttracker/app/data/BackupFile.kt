package com.receipttracker.app.data

import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.ProductLabelEntity
import com.receipttracker.app.data.local.ReceiptEntity
import com.receipttracker.app.data.local.ReceiptWithItems
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.EOFException
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A problem with a backup that can be shown to the user as it is. */
class BackupException(message: String) : Exception(message)

/** Kept apart from the database classes, so changing the database cannot make old backups unreadable. */
@Serializable
data class Backup(
    val format: String,
    val version: Int,
    val createdAtEpochMs: Long,
    val receipts: List<BackupReceipt>,
    val labels: List<BackupLabel> = emptyList(),
    val settings: BackupSettings = BackupSettings()
) {
    val photoCount: Int get() = receipts.sumOf { it.photos.size }

    companion object {
        const val FORMAT = "receipt-tracker-backup"
        const val VERSION = 1
    }
}

@Serializable
data class BackupReceipt(
    val id: Long,
    val storeName: String,
    val storeAddress: String? = null,
    val purchaseDate: String,
    val currency: String,
    val subtotalCents: Long? = null,
    val taxCents: Long,
    val discountsCents: Long,
    val totalCents: Long,
    val notes: String? = null,
    val createdAtEpochMs: Long,
    val photos: List<String> = emptyList(),
    val items: List<BackupItem> = emptyList()
) {
    fun toEntity(imagePaths: List<String>) = ReceiptEntity(
        storeName = storeName,
        storeAddress = storeAddress,
        purchaseDate = purchaseDate,
        currency = currency,
        subtotalCents = subtotalCents,
        taxCents = taxCents,
        discountsCents = discountsCents,
        totalCents = totalCents,
        imagePathsJson = ReceiptEntity.encodeImagePaths(imagePaths),
        notes = notes,
        createdAtEpochMs = createdAtEpochMs
    )

    companion object {
        fun of(entry: ReceiptWithItems, photos: List<String> = emptyList()) = with(entry.receipt) {
            BackupReceipt(
                id, storeName, storeAddress, purchaseDate, currency, subtotalCents, taxCents, discountsCents,
                totalCents, notes, createdAtEpochMs, photos, entry.items.sortedBy { it.id }.map(BackupItem::of)
            )
        }
    }
}

@Serializable
data class BackupItem(
    val rawText: String,
    val name: String,
    val quantity: Double,
    val unit: String? = null,
    val unitPriceCents: Long? = null,
    val totalPriceCents: Long,
    val category: String
) {
    fun toEntity() = LineItemEntity(
        rawText = rawText,
        name = name,
        quantity = quantity,
        unit = unit,
        unitPriceCents = unitPriceCents,
        totalPriceCents = totalPriceCents,
        category = category
    )

    companion object {
        fun of(item: LineItemEntity) = with(item) {
            BackupItem(rawText, name, quantity, unit, unitPriceCents, totalPriceCents, category)
        }
    }
}

@Serializable
data class BackupLabel(
    val productKey: String,
    val name: String? = null,
    val category: String? = null,
    val kind: String? = null,
    val sameAs: String? = null,
    val packSize: String? = null,
    val updatedAtEpochMs: Long
) {
    fun toEntity() = ProductLabelEntity(productKey, name, category, kind, sameAs, packSize, updatedAtEpochMs)

    companion object {
        fun of(label: ProductLabelEntity) = with(label) {
            BackupLabel(productKey, name, category, kind, sameAs, packSize, updatedAtEpochMs)
        }
    }
}

/** Never the API key: the file is not encrypted. */
@Serializable
data class BackupSettings(
    val defaultCurrency: String? = null,
    val budgetCents: Long? = null,
    val budgetCurrency: String? = null,
    val dismissedChecks: Set<String> = emptySet()
)

/** What a backup adds to a phone. The phone's own receipts are left alone, so restoring twice is harmless. */
class RestorePlan(
    val newReceipts: List<BackupReceipt>,
    /** Receipts that are on the phone already: their number in the backup, and on the phone. */
    val knownIds: Map<Long, Long>,
    val labels: List<ProductLabelEntity>
) {
    companion object {
        fun of(backup: Backup, receipts: List<ReceiptWithItems>, labels: List<ProductLabelEntity>): RestorePlan {
            val onPhone = receipts.map { BackupReceipt.of(it) }
            val knownIds = mutableMapOf<Long, Long>()
            // Each receipt on the phone answers for one in the backup, so two identical purchases stay two.
            fun match(key: (BackupReceipt) -> Any) {
                val taken = knownIds.values.toSet()
                val open = onPhone.filter { it.id !in taken }.groupByTo(mutableMapOf(), key)
                backup.receipts.filter { it.id !in knownIds }.forEach { receipt ->
                    open[key(receipt)]?.removeFirstOrNull()?.let { knownIds[receipt.id] = it.id }
                }
            }
            match(::contentOf)
            // Edited since the backup: the content differs, the moment it was first saved does not.
            match { it.createdAtEpochMs }

            val labelsOnPhone = labels.associateBy { it.productKey }
            return RestorePlan(
                newReceipts = backup.receipts.filter { it.id !in knownIds },
                knownIds = knownIds,
                labels = backup.labels.map { it.toEntity() }.filter { label ->
                    labelsOnPhone[label.productKey]?.let { it.updatedAtEpochMs < label.updatedAtEpochMs } ?: true
                }
            )
        }

        private fun contentOf(receipt: BackupReceipt): Any = listOf(
            receipt.storeName.trim().lowercase(), receipt.purchaseDate, receipt.currency, receipt.totalCents,
            receipt.items.map { "${it.totalPriceCents} ${it.rawText}" }.sorted()
        )
    }
}

/** A ZIP file with the data as JSON and the receipt photos next to it. */
object BackupFile {
    private const val DATA_ENTRY = "backup.json"
    private const val PHOTO_FOLDER = "photos/"

    // A real backup stays far below these. They stop a harmful file from filling the memory or storage,
    // and a text of megabytes could be stored but never read back from the database.
    private const val MAX_DATA_BYTES = 32L * 1024 * 1024
    private const val MAX_PHOTO_BYTES = 40L * 1024 * 1024
    private const val MAX_TEXT_LENGTH = 100_000

    private const val NOT_A_BACKUP = "This file is not a Receipt Tracker backup."
    private const val DAMAGED = "This backup is damaged and cannot be read."

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Serializable
    private data class Header(val format: String = "", val version: Int = 0)

    fun write(output: OutputStream, backup: Backup, photos: Map<String, File>) {
        ZipOutputStream(output.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(DATA_ENTRY))
            zip.write(json.encodeToString(backup).toByteArray())
            zip.closeEntry()
            // JPEG files are compressed already.
            zip.setLevel(Deflater.NO_COMPRESSION)
            photos.forEach { (name, file) ->
                zip.putNextEntry(ZipEntry(PHOTO_FOLDER + name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun readData(input: InputStream): Backup = explainingDamage {
        val text = ZipInputStream(input.buffered()).use { zip ->
            generateSequence { zip.nextEntry }.firstOrNull { it.name == DATA_ENTRY } ?: throw BackupException(NOT_A_BACKUP)
            CappedStream(zip, MAX_DATA_BYTES).readBytes().toString(Charsets.UTF_8)
        }
        val header = json.decodeFromString<Header>(text)
        if (header.format != Backup.FORMAT) throw BackupException(NOT_A_BACKUP)
        if (header.version > Backup.VERSION) {
            throw BackupException("This backup was made with a newer version of the app. Update the app first.")
        }
        json.decodeFromString<Backup>(text).also { if (!isSound(it)) throw BackupException(DAMAGED) }
    }

    /**
     * Names come from the file and only serve to find the receipt a photo belongs to: never use one as a path.
     * Reading to the end also checks every photo against its checksum.
     */
    fun readPhotos(input: InputStream, onPhoto: (name: String, photo: InputStream) -> Unit) = explainingDamage {
        ZipInputStream(input.buffered()).use { zip ->
            generateSequence { zip.nextEntry }
                .filter { !it.isDirectory && it.name.startsWith(PHOTO_FOLDER) }
                .forEach { onPhoto(it.name.removePrefix(PHOTO_FOLDER), CappedStream(zip, MAX_PHOTO_BYTES)) }
        }
    }

    private fun isSound(backup: Backup): Boolean {
        val photos = backup.receipts.flatMap { it.photos }
        val texts = backup.receipts.asSequence().flatMap { receipt ->
            sequenceOf(receipt.storeName, receipt.storeAddress, receipt.purchaseDate, receipt.currency, receipt.notes) +
                receipt.items.asSequence().flatMap { sequenceOf(it.rawText, it.name, it.unit, it.category) }
        } + backup.labels.asSequence().flatMap {
            sequenceOf(it.productKey, it.name, it.category, it.kind, it.sameAs, it.packSize)
        } + backup.settings.dismissedChecks
        return backup.receipts.distinctBy { it.id }.size == backup.receipts.size &&
            photos.distinct().size == photos.size &&
            texts.all { it == null || it.length <= MAX_TEXT_LENGTH }
    }

    private inline fun <T> explainingDamage(read: () -> T): T = try {
        read()
    } catch (_: ZipException) {
        throw BackupException(DAMAGED)
    } catch (_: EOFException) {
        throw BackupException(DAMAGED)
    } catch (_: IllegalArgumentException) { // Includes everything that is wrong with the JSON.
        throw BackupException(DAMAGED)
    }

    /** Leaves the ZIP file open, and stops when an entry turns out larger than it can be. */
    private class CappedStream(input: InputStream, private var left: Long) : FilterInputStream(input) {
        override fun read(): Int = super.read().also { if (it >= 0) count(1) }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            super.read(buffer, offset, length).also { if (it > 0) count(it) }

        override fun close() = Unit

        private fun count(bytes: Int) {
            left -= bytes
            if (left < 0) throw BackupException(DAMAGED)
        }
    }
}
