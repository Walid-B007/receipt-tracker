package com.receipttracker.app.ui.screens.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.receipttracker.app.data.ReceiptRepository
import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.ReceiptEntity
import com.receipttracker.app.data.local.ReceiptWithItems
import com.receipttracker.app.data.local.SettingsStore
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.ReceiptDates
import com.receipttracker.app.data.model.ReceiptExtractionResult
import com.receipttracker.app.data.model.ReceiptReconciler
import com.receipttracker.app.data.model.ReconciliationReport
import com.receipttracker.app.data.remote.ExtractionOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.RoundingMode
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

data class EditableLineItem(
    val localId: String = UUID.randomUUID().toString(),
    val rawText: String = "",
    val name: String = "",
    val quantityText: String = "1",
    val unit: String = "",
    val totalPriceText: String = "",
    val category: GroceryCategory = GroceryCategory.OTHER,
    /** The category shown before the user touched it; null for items typed by hand. */
    val suggestedCategory: GroceryCategory? = null
) {
    /** The user's own choice is kept as a label; anything else may still be labelled automatically. */
    val hasChosenCategory: Boolean
        get() = category != (suggestedCategory ?: GroceryCategory.OTHER)

    fun totalPriceCents(): Long = MoneyUtils.parseAmountToCents(totalPriceText) ?: 0L

    fun toEntity() = LineItemEntity(
        rawText = rawText.trim(),
        name = name.trim().ifBlank { rawText.trim().ifBlank { "Item" } },
        quantity = MoneyUtils.parseDecimal(quantityText)?.toDouble()?.takeIf { it > 0.0 } ?: 1.0,
        unit = unit.trim().ifBlank { null },
        unitPriceCents = unitPriceCents(),
        totalPriceCents = totalPriceCents(),
        category = category.name
    )

    /** Always derived, so it cannot disagree with a quantity or price the user has corrected. */
    fun unitPriceCents(): Long? {
        val quantity = MoneyUtils.parseDecimal(quantityText)?.takeIf { it.signum() > 0 } ?: return null
        return totalPriceCents().toBigDecimal().divide(quantity, 0, RoundingMode.HALF_UP).toLong()
    }
}

/** Everything the user can edit; comparing two of these tells whether there are unsaved changes. */
data class ReceiptForm(
    val storeName: String = "",
    val storeAddress: String = "",
    val purchaseDate: String = LocalDate.now().toString(),
    val currency: String = "USD",
    val taxText: String = "",
    val discountsText: String = "",
    val totalText: String = "",
    val notes: String = "",
    val items: List<EditableLineItem> = emptyList()
) {
    val isBlank: Boolean
        get() = storeName.isBlank() && items.isEmpty() && notes.isBlank() &&
            (MoneyUtils.parseAmountToCents(totalText) ?: 0L) == 0L

    /** A blank total means "same as the sum", so the user does not have to add it up. */
    val reconciliation: ReconciliationReport
        get() {
            fun report(totalCents: Long) = ReceiptReconciler.reconcile(
                itemsTotalCents = items.map { it.totalPriceCents() },
                discountsCents = MoneyUtils.parseAmountToCents(discountsText) ?: 0L,
                taxCents = MoneyUtils.parseAmountToCents(taxText) ?: 0L,
                receiptTotalCents = totalCents,
                purchaseDate = purchaseDate,
                currencyCode = currency
            )
            val entered = MoneyUtils.parseAmountToCents(totalText)
            return report(entered ?: report(0L).expectedTotalCents.coerceAtLeast(0L))
        }

    val hasInvalidAmount: Boolean
        get() = listOf(taxText, discountsText, totalText).any { !MoneyUtils.isAcceptableAmount(it) }
}

data class ReviewUiState(
    val receiptId: Long = -1L,
    val imagePaths: List<String> = emptyList(),
    val form: ReceiptForm = ReceiptForm(),
    val savedForm: ReceiptForm = form,
    val isExtracting: Boolean = false,
    val extractionStatusText: String = "Preparing receipt...",
    /** Non-blocking hints about what the reader could not make out. */
    val extractionNotices: List<String> = emptyList(),
    val isSaving: Boolean = false,
    val isLoadingExisting: Boolean = false,
    val extractionError: String? = null,
    val extractionNeedsSetup: Boolean = false,
    val saveError: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val savedReceiptId: Long? = null
) {
    val isNewReceipt: Boolean get() = receiptId <= 0L

    val hasUnsavedChanges: Boolean
        get() = savedReceiptId == null && (form != savedForm || (isNewReceipt && imagePaths.isNotEmpty()))
}

class ReviewReceiptViewModel(
    private val receiptId: Long,
    requestedScanPaths: List<String>,
    private val repository: ReceiptRepository,
    private val settingsStore: SettingsStore
) : ViewModel() {

    private val initialScanPaths = repository.ownScans(requestedScanPaths)

    private val _uiState = MutableStateFlow(
        ReviewUiState(
            receiptId = receiptId,
            imagePaths = initialScanPaths,
            isLoadingExisting = receiptId > 0L,
            isExtracting = receiptId <= 0L && initialScanPaths.isNotEmpty()
        )
    )
    val uiState: StateFlow<ReviewUiState> = _uiState.asStateFlow()

    private var extractionJob: Job? = null

    init {
        viewModelScope.launch {
            if (receiptId > 0L) {
                loadExistingReceipt(receiptId)
            } else {
                val blank = ReceiptForm(currency = settingsStore.getSettings().defaultCurrency)
                _uiState.update { it.copy(form = blank, savedForm = blank) }
                if (initialScanPaths.isNotEmpty()) startExtraction(initialScanPaths)
            }
        }
    }

    private suspend fun loadExistingReceipt(id: Long) {
        val existing = repository.getReceiptOnce(id)
        if (existing == null) {
            _uiState.update { it.copy(isLoadingExisting = false, saveError = "Receipt not found.") }
            return
        }
        val form = existing.toForm()
        _uiState.update {
            it.copy(
                receiptId = existing.receipt.id,
                imagePaths = existing.receipt.imagePaths(),
                createdAtEpochMs = existing.receipt.createdAtEpochMs,
                form = form,
                savedForm = form,
                isLoadingExisting = false
            )
        }
    }

    fun retryExtraction() {
        val paths = _uiState.value.imagePaths
        if (paths.isNotEmpty()) startExtraction(paths)
    }

    /** Stops reading and lets the user type instead; the scan itself stays attached. */
    fun cancelExtraction() {
        extractionJob?.cancel()
        _uiState.update { it.copy(isExtracting = false) }
    }

    fun dismissExtractionError() {
        _uiState.update { it.copy(extractionError = null, extractionNeedsSetup = false) }
    }

    private fun startExtraction(paths: List<String>) {
        extractionJob?.cancel()
        _uiState.update {
            it.copy(
                isExtracting = true,
                extractionStatusText = "Preparing receipt...",
                extractionError = null,
                extractionNeedsSetup = false,
                extractionNotices = emptyList()
            )
        }
        extractionJob = viewModelScope.launch {
            val outcome = repository.extractReceipt(
                imagePaths = paths,
                onProgress = { status -> _uiState.update { it.copy(extractionStatusText = status) } }
            )
            val readForm = (outcome as? ExtractionOutcome.Success)?.let { labelled(it.result.toForm(_uiState.value.form)) }
            _uiState.update { state ->
                when (outcome) {
                    is ExtractionOutcome.Success -> state.copy(
                        isExtracting = false,
                        form = readForm ?: state.form,
                        extractionNotices = noticesFor(outcome.result)
                    )
                    is ExtractionOutcome.Error -> state.copy(
                        isExtracting = false,
                        extractionError = outcome.message,
                        extractionNeedsSetup = outcome.needsSetup
                    )
                }
            }
        }
    }

    /** Gives known products the category they have in Insights. */
    private suspend fun labelled(form: ReceiptForm): ReceiptForm {
        val categories = repository.labelledCategories(form.storeName, form.items.map { it.toEntity() })
        return form.copy(
            items = form.items.zip(categories) { item, category ->
                item.copy(category = category, suggestedCategory = category)
            }
        )
    }

    private fun noticesFor(result: ReceiptExtractionResult): List<String> = buildList {
        if (result.isPartial) add("This receipt was too long to read completely. Check the end of the list for missing items.")
        if (result.purchaseDate == null) add("No date found on the receipt. Check the date below.")
    }

    private fun updateForm(change: (ReceiptForm) -> ReceiptForm) =
        _uiState.update { it.copy(form = change(it.form), saveError = null) }

    fun updateStoreName(value: String) = updateForm { it.copy(storeName = value) }
    fun updateStoreAddress(value: String) = updateForm { it.copy(storeAddress = value) }
    fun updatePurchaseDate(value: LocalDate) = updateForm { it.copy(purchaseDate = value.toString()) }
    fun updateCurrency(value: String) = updateForm { it.copy(currency = value) }
    fun updateTaxText(value: String) = updateForm { it.copy(taxText = MoneyUtils.sanitizeAmountInput(value)) }
    fun updateDiscountsText(value: String) = updateForm { it.copy(discountsText = MoneyUtils.sanitizeAmountInput(value)) }
    fun updateTotalText(value: String) = updateForm { it.copy(totalText = MoneyUtils.sanitizeAmountInput(value)) }
    fun updateNotes(value: String) = updateForm { it.copy(notes = value) }

    fun useCalculatedTotal() = updateForm {
        it.copy(totalText = MoneyUtils.centsToPlainString(it.reconciliation.expectedTotalCents))
    }

    fun addOrUpdateItem(item: EditableLineItem) = updateForm { form ->
        val exists = form.items.any { it.localId == item.localId }
        form.copy(
            items = if (exists) form.items.map { if (it.localId == item.localId) item else it } else form.items + item
        )
    }

    fun removeItem(localId: String) = updateForm { form ->
        form.copy(items = form.items.filterNot { it.localId == localId })
    }

    fun restoreItem(item: EditableLineItem, index: Int) = updateForm { form ->
        form.copy(items = form.items.toMutableList().apply { add(index.coerceIn(0, size), item) })
    }

    fun saveReceipt() {
        val state = _uiState.value
        val form = state.form
        val problem = when {
            state.isSaving || state.isExtracting || state.savedReceiptId != null -> return
            form.isBlank && state.imagePaths.isEmpty() -> "Add a store, an item or a total before saving."
            form.hasInvalidAmount -> "One of the amounts is not a valid number."
            ReceiptDates.parseIso(form.purchaseDate) == null -> "Pick a valid purchase date."
            else -> null
        }
        if (problem != null) {
            _uiState.update { it.copy(saveError = problem) }
            return
        }

        val report = form.reconciliation
        val lineItems = form.items.map { it.toEntity() }
        val recategorized = form.items.filter { it.hasChosenCategory }.map { it.toEntity() }
        val receipt = ReceiptEntity(
            id = state.receiptId.coerceAtLeast(0L),
            storeName = form.storeName.trim().ifBlank { "Untitled Store" },
            storeAddress = form.storeAddress.trim().ifBlank { null },
            purchaseDate = form.purchaseDate.trim(),
            currency = form.currency.trim().uppercase(Locale.US).ifBlank { "USD" },
            subtotalCents = report.itemsSumCents,
            taxCents = MoneyUtils.parseAmountToCents(form.taxText) ?: 0L,
            discountsCents = MoneyUtils.parseAmountToCents(form.discountsText) ?: 0L,
            totalCents = report.receiptTotalCents,
            imagePathsJson = ReceiptEntity.encodeImagePaths(state.imagePaths),
            notes = form.notes.trim().ifBlank { null },
            createdAtEpochMs = state.createdAtEpochMs
        )

        _uiState.update { it.copy(isSaving = true, saveError = null) }
        viewModelScope.launch {
            try {
                val savedId = repository.saveReceipt(receipt, lineItems)
                repository.learnCategories(receipt.storeName, recategorized)
                _uiState.update { it.copy(isSaving = false, savedReceiptId = savedId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, saveError = e.localizedMessage ?: "Failed to save receipt.")
                }
            }
        }
    }

    /** Called when the user leaves without saving. */
    fun discard() {
        extractionJob?.cancel()
        val state = _uiState.value
        if (state.isNewReceipt && state.savedReceiptId == null) repository.discardImages(state.imagePaths)
    }

    class Factory(
        private val receiptId: Long,
        private val initialScanPaths: List<String>,
        private val repository: ReceiptRepository,
        private val settingsStore: SettingsStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReviewReceiptViewModel(receiptId, initialScanPaths, repository, settingsStore) as T
        }
    }
}

private fun amountText(cents: Long): String = if (cents == 0L) "" else MoneyUtils.centsToPlainString(cents)

internal fun formatQuantity(quantity: Double): String =
    if (quantity % 1.0 == 0.0) quantity.toLong().toString()
    else String.format(Locale.US, "%.3f", quantity).trimEnd('0').trimEnd('.')

private fun ReceiptWithItems.toForm() = ReceiptForm(
    storeName = receipt.storeName,
    storeAddress = receipt.storeAddress.orEmpty(),
    purchaseDate = receipt.purchaseDate,
    currency = receipt.currency,
    taxText = amountText(receipt.taxCents),
    discountsText = amountText(receipt.discountsCents),
    totalText = MoneyUtils.centsToPlainString(receipt.totalCents),
    notes = receipt.notes.orEmpty(),
    items = items.map { item ->
        EditableLineItem(
            rawText = item.rawText,
            name = item.name,
            quantityText = formatQuantity(item.quantity),
            unit = item.unit.orEmpty(),
            totalPriceText = MoneyUtils.centsToPlainString(item.totalPriceCents),
            category = GroceryCategory.fromWireName(item.category),
            suggestedCategory = GroceryCategory.fromWireName(item.category)
        )
    }
)

private fun ReceiptExtractionResult.toForm(current: ReceiptForm) = ReceiptForm(
    storeName = storeName,
    storeAddress = storeAddress.orEmpty(),
    purchaseDate = purchaseDate ?: current.purchaseDate,
    currency = currency.ifBlank { current.currency },
    taxText = amountText(MoneyUtils.dollarsToCents(tax)),
    discountsText = amountText(MoneyUtils.dollarsToCents(discounts)),
    totalText = amountText(MoneyUtils.dollarsToCents(total)),
    notes = notes.orEmpty().ifBlank { current.notes },
    items = items.map { item ->
        EditableLineItem(
            rawText = item.rawText,
            name = item.name,
            quantityText = formatQuantity(item.quantity),
            unit = item.unit.orEmpty(),
            totalPriceText = MoneyUtils.centsToPlainString(MoneyUtils.dollarsToCents(item.totalPrice)),
            category = GroceryCategory.fromWireName(item.category)
        )
    }
)
