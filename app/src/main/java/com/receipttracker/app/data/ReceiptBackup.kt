package com.receipttracker.app.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.receipttracker.app.data.local.MonthlyBudget
import com.receipttracker.app.data.local.ReceiptDatabase
import com.receipttracker.app.data.local.ReceiptImageStorage
import com.receipttracker.app.data.local.SettingsStore
import com.receipttracker.app.data.model.ReceiptCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.UUID

/** A backup the user picked, and what restoring it would do. */
data class BackupPreview(val uri: Uri, val backup: Backup, val newReceipts: Int, val hasNewLabels: Boolean)

data class RestoreResult(val receipts: Int, val photos: Int, val missingPhotos: Int, val hasNewLabels: Boolean)

/** Saves everything that cannot be scanned or downloaded again to one file, and adds it back. */
class ReceiptBackup(
    private val context: Context,
    private val database: ReceiptDatabase,
    private val imageStorage: ReceiptImageStorage,
    private val settingsStore: SettingsStore
) {
    private val receiptDao = database.receiptDao()
    private val labelDao = database.productLabelDao()

    suspend fun create(uri: Uri): Backup = withContext(Dispatchers.IO) {
        val (receipts, labels) = database.withTransaction { receiptDao.getAllReceiptsWithItems() to labelDao.getAll() }
        val photosByReceipt = receipts.associate { entry ->
            entry.receipt.id to imageStorage.ownScans(entry.receipt.imagePaths()).map(::File).filter { it.isFile }
        }
        val settings = settingsStore.getSettings()
        val backup = Backup(
            format = Backup.FORMAT,
            version = Backup.VERSION,
            createdAtEpochMs = System.currentTimeMillis(),
            receipts = receipts.map { entry ->
                BackupReceipt.of(entry, photosByReceipt.getValue(entry.receipt.id).map { it.name })
            },
            labels = labels.map(BackupLabel::of),
            settings = BackupSettings(
                defaultCurrency = settings.defaultCurrency,
                budgetCents = settings.monthlyBudget?.cents,
                budgetCurrency = settings.monthlyBudget?.currency,
                dismissedChecks = settings.dismissedChecks
            )
        )
        // "wt" truncates, so overwriting a longer old backup leaves no trailing garbage.
        val output = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw BackupException("Could not open the chosen file.")
        output.use { BackupFile.write(it, backup, photosByReceipt.values.flatten().associateBy { file -> file.name }) }
        check(uri, backup)
        backup
    }

    /** A backup that cannot be read is worse than none, so it is read back before it is reported as saved. */
    private fun check(uri: Uri, expected: Backup) {
        val photos = mutableSetOf<String>()
        val isComplete = open(uri).use(BackupFile::readData) == expected &&
            open(uri).use { input -> BackupFile.readPhotos(input) { name, _ -> photos += name } }
                .let { photos == expected.receipts.flatMapTo(mutableSetOf()) { it.photos } }
        if (!isComplete) throw BackupException("The saved file is not complete. Try another place, such as Downloads.")
    }

    suspend fun preview(uri: Uri): BackupPreview = withContext(Dispatchers.IO) {
        val backup = open(uri).use(BackupFile::readData)
        val plan = RestorePlan.of(backup, receiptDao.getAllReceiptsWithItems(), labelDao.getAll())
        BackupPreview(uri, backup, plan.newReceipts.size, plan.labels.isNotEmpty())
    }

    suspend fun restore(preview: BackupPreview): RestoreResult = withContext(Dispatchers.IO) {
        val backup = preview.backup
        val now = System.currentTimeMillis()
        val pathsByPhoto = mutableMapOf<String, String>()
        val phoneIds = mutableMapOf<Long, Long>()
        val plan = try {
            // All or nothing: a failure halfway leaves the phone as it was.
            database.withTransaction {
                val plan = RestorePlan.of(backup, receiptDao.getAllReceiptsWithItems(), labelDao.getAll())
                addPhotos(preview.uri, plan.newReceipts.flatMapTo(mutableSetOf()) { it.photos }, pathsByPhoto)
                phoneIds += plan.knownIds
                plan.newReceipts.forEach { receipt ->
                    phoneIds[receipt.id] = receiptDao.saveNewReceiptWithItems(
                        receipt.toEntity(receipt.photos.mapNotNull(pathsByPhoto::get)), receipt.items.map { it.toEntity() }
                    )
                }
                labelDao.save(plan.labels.map { it.copy(updatedAtEpochMs = minOf(it.updatedAtEpochMs, now)) })
                plan
            }
        } catch (e: Throwable) {
            imageStorage.deleteImages(pathsByPhoto.values.toList())
            throw e
        }
        with(backup.settings) {
            settingsStore.addFromBackup(
                currency = defaultCurrency,
                budget = budgetCents?.let { cents -> budgetCurrency?.let { MonthlyBudget(cents, it) } },
                dismissedChecks = dismissedChecks.mapNotNullTo(mutableSetOf()) { ReceiptCheck.renumber(it, phoneIds) }
            )
        }
        RestoreResult(
            receipts = plan.newReceipts.size,
            photos = pathsByPhoto.size,
            missingPhotos = plan.newReceipts.sumOf { it.photos.size } - pathsByPhoto.size,
            hasNewLabels = plan.labels.isNotEmpty()
        )
    }

    private fun addPhotos(uri: Uri, wanted: Set<String>, pathsByPhoto: MutableMap<String, String>) {
        if (wanted.isEmpty()) return
        val batchId = UUID.randomUUID().toString().take(8)
        open(uri).use { input ->
            BackupFile.readPhotos(input) { name, photo ->
                if (name in wanted && name !in pathsByPhoto) {
                    imageStorage.addPhoto(photo, "receipt_${batchId}_p${pathsByPhoto.size + 1}.jpg")
                        ?.let { pathsByPhoto[name] = it }
                }
            }
        }
    }

    private fun open(uri: Uri): InputStream =
        context.contentResolver.openInputStream(uri) ?: throw BackupException("Could not open the chosen file.")
}
