package com.receipttracker.app.data

import android.net.Uri
import com.receipttracker.app.data.local.ExtractionMode
import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.LocalLlmBackend
import com.receipttracker.app.data.local.ProductLabelDao
import com.receipttracker.app.data.local.ProductLabelEntity
import com.receipttracker.app.data.local.ReceiptDao
import com.receipttracker.app.data.local.ReceiptEntity
import com.receipttracker.app.data.local.ReceiptImageStorage
import com.receipttracker.app.data.local.ReceiptWithItems
import com.receipttracker.app.data.local.SettingsStore
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.Product
import com.receipttracker.app.data.model.ProductCatalog
import com.receipttracker.app.data.model.PackSize
import com.receipttracker.app.data.model.ProductKind
import com.receipttracker.app.data.ondevice.InstalledLocalModel
import com.receipttracker.app.data.ondevice.LocalLlmReceiptExtractor
import com.receipttracker.app.data.ondevice.LocalModelManager
import com.receipttracker.app.data.remote.ExtractionOutcome
import com.receipttracker.app.data.remote.GeminiReceiptExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import java.io.File

class ReceiptRepository(
    private val dao: ReceiptDao,
    private val labelDao: ProductLabelDao,
    private val imageStorage: ReceiptImageStorage,
    private val extractor: GeminiReceiptExtractor,
    private val localExtractor: LocalLlmReceiptExtractor,
    private val localModelManager: LocalModelManager,
    private val settingsStore: SettingsStore,
    /** Outlives any screen, so cleanup is not cancelled when the user navigates away. */
    private val applicationScope: CoroutineScope
) {
    val installedLocalModelsFlow: StateFlow<List<InstalledLocalModel>>
        get() = localModelManager.installedModelsFlow

    /**
     * Receipts and products with their labels. Every screen reads through this, so a corrected category
     * looks the same everywhere. Nothing is kept once no screen is watching, or it would go stale.
     */
    val catalog: Flow<ProductCatalog> = combine(
        dao.observeAllReceiptsWithItems(), labelDao.observeAll()
    ) { receipts, labels -> ProductCatalog.build(receipts, labels) }.shareIn(
        scope = applicationScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000, replayExpirationMillis = 0),
        replay = 1
    )

    fun searchReceipts(query: String): Flow<List<ReceiptWithItems>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return catalog.map { it.receipts }
        return combine(dao.searchReceiptIds(likePattern(trimmed)), catalog) { ids, catalog ->
            val matches = ids.toSet() + catalog.receiptsWithLabel(trimmed)
            catalog.receipts.filter { it.receipt.id in matches }
        }
    }

    fun observeReceipt(id: Long): Flow<ReceiptWithItems?> =
        combine(dao.observeReceiptById(id), catalog) { receipt, catalog -> receipt?.let(catalog::label) }

    suspend fun getReceiptOnce(id: Long): ReceiptWithItems? =
        dao.getReceiptByIdOnce(id)?.let { catalog.first().label(it) }

    /** What the insights would call these items, so the form shows the same category from the start. */
    suspend fun labelledCategories(storeName: String, items: List<LineItemEntity>): List<GroceryCategory> {
        val current = catalog.first()
        return items.map { current.categoryFor(storeName, it) }
    }

    /** A category changed on a receipt applies to that product everywhere, also in the future. */
    suspend fun learnCategories(storeName: String, items: List<LineItemEntity>) {
        if (items.isEmpty()) return
        val current = catalog.first()
        items.forEach { item ->
            val keys = current.productFor(storeName, item)?.keys ?: setOf(current.keyFor(storeName, item))
            updateLabels(keys) { it.copy(category = item.category, kind = null) }
        }
    }

    suspend fun correctProduct(product: Product, name: String, category: GroceryCategory, kind: ProductKind?, size: PackSize?) =
        updateLabels(product.keys) {
            val isRenamed = name.isNotBlank() && name.trim() != product.name
            val isMoved = category != product.category || kind != product.kind
            it.copy(
                name = if (isRenamed) name.trim() else it.name,
                category = if (isMoved) category.name else it.category,
                kind = if (isMoved) kind?.name else it.kind,
                packSize = if (size != product.size) size?.label else it.packSize
            )
        }

    /** Treats [product] and [other] as one product from now on. */
    suspend fun linkProducts(product: Product, other: Product) =
        updateLabels(setOf(product.key)) { it.copy(sameAs = other.key) }

    /** Back to automatic labels, which also separates products that were linked. */
    suspend fun resetProduct(product: Product) = labelDao.delete(product.keys.toList())

    private suspend fun updateLabels(keys: Set<String>, change: (ProductLabelEntity) -> ProductLabelEntity) {
        val existing = labelDao.find(keys.toList()).associateBy { it.productKey }
        val now = System.currentTimeMillis()
        labelDao.save(keys.map { key -> change(existing[key] ?: ProductLabelEntity(key)).copy(updatedAtEpochMs = now) })
    }

    suspend fun saveScannedUris(uris: List<Uri>): List<String> = imageStorage.copyScannedImages(uris)

    fun ownScans(paths: List<String>): List<String> = imageStorage.ownScans(paths)

    suspend fun extractReceipt(
        imagePaths: List<String>,
        onProgress: (String) -> Unit = {}
    ): ExtractionOutcome {
        val settings = settingsStore.getSettings()
        val files = ownScans(imagePaths).map { File(it) }
        return when (settings.extractionMode) {
            ExtractionMode.ON_DEVICE -> {
                localExtractor.extractFromImages(
                    imageFiles = files,
                    modelPath = settings.localModelPath,
                    preferGpu = settings.localLlmBackend == LocalLlmBackend.GPU,
                    defaultCurrency = settings.defaultCurrency,
                    onProgress = onProgress
                )
            }
            ExtractionMode.CLOUD_GEMINI -> {
                onProgress("Reading receipt with Gemini...")
                extractor.extractFromImages(
                    imageFiles = files,
                    apiKey = settings.effectiveApiKey,
                    model = settings.geminiModel,
                    defaultCurrency = settings.defaultCurrency
                )
            }
        }
    }

    suspend fun saveReceipt(receipt: ReceiptEntity, items: List<LineItemEntity>): Long {
        return if (receipt.id <= 0L) {
            dao.saveNewReceiptWithItems(receipt, items)
        } else {
            dao.replaceReceiptWithItems(receipt, items)
            receipt.id
        }
    }

    suspend fun deleteReceipt(receipt: ReceiptEntity) {
        dao.deleteReceiptById(receipt.id)
        imageStorage.deleteImages(receipt.imagePaths())
    }

    fun discardImages(paths: List<String>) {
        if (paths.isEmpty()) return
        applicationScope.launch { imageStorage.deleteImages(paths) }
    }

    fun cleanUpOrphanedImages() {
        applicationScope.launch {
            // If any stored path list is unreadable this throws, and nothing is deleted.
            runCatching {
                val referenced = dao.getAllImagePathsJson().flatMap(ReceiptEntity::decodeImagePaths).toSet()
                imageStorage.deleteOrphans(referenced)
            }
        }
    }

    companion object {
        /** Escapes LIKE wildcards so searching for "2%" looks for that text, not "2 then anything". */
        internal fun likePattern(query: String): String =
            "%" + query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
    }
}
