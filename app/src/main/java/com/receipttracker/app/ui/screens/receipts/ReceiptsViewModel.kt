package com.receipttracker.app.ui.screens.receipts

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.receipttracker.app.data.ReceiptRepository
import com.receipttracker.app.data.local.ExtractionMode
import com.receipttracker.app.data.local.ReceiptWithItems
import com.receipttracker.app.data.local.SettingsStore
import com.receipttracker.app.data.model.Product
import com.receipttracker.app.data.model.ProductCatalog
import com.receipttracker.app.data.model.ReceiptDates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

/** Receipts of one calendar month, with one total per currency (amounts are never mixed). */
data class ReceiptMonthSection(
    val key: String,
    val title: String,
    val totals: List<Pair<String, Long>>,
    val receipts: List<ReceiptWithItems>
)

/** What the insights call the store and the items of a receipt, the most expensive item first. */
data class ReceiptLabels(val storeName: String, val products: List<Product>)

data class ReceiptsUiState(
    val sections: List<ReceiptMonthSection> = emptyList(),
    /** By the id of the receipt. */
    val labels: Map<Long, ReceiptLabels> = emptyMap(),
    val isSearchResult: Boolean = false,
    val extractionMode: ExtractionMode = ExtractionMode.ON_DEVICE,
    val isExtractionReady: Boolean = false,
    val isLoading: Boolean = true
)

class ReceiptsViewModel(
    private val repository: ReceiptRepository,
    settingsStore: SettingsStore
) : ViewModel() {

    private val _query = MutableStateFlow("")

    /** Kept apart from [uiState] so the text field never waits for the database. */
    val query: StateFlow<String> = _query.asStateFlow()

    private data class Results(
        val query: String,
        val sections: List<ReceiptMonthSection>,
        val labels: Map<Long, ReceiptLabels>
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val resultsFlow = _query.transformLatest { query ->
        if (query.isNotBlank()) delay(SEARCH_DEBOUNCE_MS)
        emitAll(
            repository.searchReceipts(query).combine(repository.catalog) { receipts, catalog ->
                Results(query, groupByMonth(receipts), receipts.associate { it.receipt.id to labelsOf(it, catalog) })
            }
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<ReceiptsUiState> = combine(
        resultsFlow,
        settingsStore.settingsFlow,
        repository.installedLocalModelsFlow
    ) { results, settings, installedModels ->
        ReceiptsUiState(
            sections = results.sections,
            labels = results.labels,
            isSearchResult = results.query.isNotBlank(),
            extractionMode = settings.extractionMode,
            isExtractionReady = when (settings.extractionMode) {
                ExtractionMode.ON_DEVICE -> installedModels.isNotEmpty()
                ExtractionMode.CLOUD_GEMINI -> settings.hasApiKey
            },
            isLoading = false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ReceiptsUiState()
    )

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
    }

    suspend fun saveScannedUris(uris: List<Uri>): List<String> = repository.saveScannedUris(uris)

    class Factory(
        private val repository: ReceiptRepository,
        private val settingsStore: SettingsStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReceiptsViewModel(repository, settingsStore) as T
        }
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 180L

        private fun labelsOf(entry: ReceiptWithItems, catalog: ProductCatalog) = ReceiptLabels(
            storeName = catalog.storeName(entry),
            products = entry.items.sortedByDescending { it.totalPriceCents }
                .mapNotNull { catalog.productFor(entry.receipt.storeName, it) }
                .distinctBy { it.key }
        )

        internal fun groupByMonth(receipts: List<ReceiptWithItems>): List<ReceiptMonthSection> =
            receipts.groupBy { ReceiptDates.yearMonthOf(it.receipt.purchaseDate) }
                .entries
                .sortedWith(compareByDescending(nullsLast()) { it.key })
                .map { (month, entries) ->
                    ReceiptMonthSection(
                        key = month?.toString() ?: "undated",
                        title = month?.let { ReceiptDates.formatMonth(it) } ?: "No date",
                        totals = entries.groupBy { it.receipt.currency }
                            .map { (currency, group) -> currency to group.sumOf { it.receipt.totalCents } }
                            .sortedByDescending { it.second }
                            // "A$651.49 + $0.00": an empty receipt in another currency adds nothing.
                            .let { totals -> totals.filter { it.second != 0L }.ifEmpty { totals.take(1) } },
                        receipts = entries
                    )
                }
    }
}
