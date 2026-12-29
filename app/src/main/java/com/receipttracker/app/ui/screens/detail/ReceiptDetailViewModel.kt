package com.receipttracker.app.ui.screens.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.receipttracker.app.data.ReceiptRepository
import com.receipttracker.app.data.local.ReceiptWithItems
import com.receipttracker.app.data.model.Product
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ReceiptDetailUiState {
    data object Loading : ReceiptDetailUiState
    data object NotFound : ReceiptDetailUiState
    /** [storeName] is the name used in the insights; [products] tells what each line is, by the id of the line. */
    data class Loaded(
        val entry: ReceiptWithItems,
        val storeName: String,
        val products: Map<Long, Product>
    ) : ReceiptDetailUiState
}

class ReceiptDetailViewModel(
    receiptId: Long,
    private val repository: ReceiptRepository
) : ViewModel() {

    val uiState: StateFlow<ReceiptDetailUiState> = repository.observeReceipt(receiptId)
        .combine(repository.catalog) { entry, catalog ->
            if (entry == null) ReceiptDetailUiState.NotFound
            else ReceiptDetailUiState.Loaded(
                entry = entry,
                storeName = catalog.storeName(entry),
                products = entry.items.mapNotNull { item ->
                    catalog.productFor(entry.receipt.storeName, item)?.let { item.id to it }
                }.toMap()
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ReceiptDetailUiState.Loading
        )

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    fun deleteReceipt() {
        val current = (uiState.value as? ReceiptDetailUiState.Loaded)?.entry?.receipt ?: return
        viewModelScope.launch {
            repository.deleteReceipt(current)
            _deleted.value = true
        }
    }

    class Factory(
        private val receiptId: Long,
        private val repository: ReceiptRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReceiptDetailViewModel(receiptId, repository) as T
        }
    }
}
