package com.receipttracker.app.ui.screens.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.receipttracker.app.data.ReceiptRepository
import com.receipttracker.app.data.local.MonthlyBudget
import com.receipttracker.app.data.local.SettingsStore
import com.receipttracker.app.data.model.InsightPeriod
import com.receipttracker.app.data.model.SpendingInsights
import com.receipttracker.app.data.model.SpendingInsightsCalculator
import com.receipttracker.app.data.model.TrackedItem
import com.receipttracker.app.data.model.TrackedItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class InsightsUiState(
    val period: InsightPeriod = InsightPeriod.THIS_MONTH,
    val insights: SpendingInsights = SpendingInsights(currency = "USD"),
    val items: List<TrackedItem> = emptyList(),
    /** Only when it is in the currency being shown. */
    val budget: MonthlyBudget? = null,
    val isLoading: Boolean = true
)

class InsightsViewModel(
    repository: ReceiptRepository,
    private val settingsStore: SettingsStore
) : ViewModel() {

    private val periodFlow = MutableStateFlow(InsightPeriod.THIS_MONTH)
    private val chosenCurrencyFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<InsightsUiState> = combine(
        periodFlow,
        chosenCurrencyFlow,
        repository.catalog,
        settingsStore.settingsFlow
    ) { period, chosenCurrency, catalog, settings ->
        val today = LocalDate.now()
        val insights = SpendingInsightsCalculator.calculate(
            catalog = catalog,
            period = period,
            defaultCurrency = settings.defaultCurrency,
            today = today,
            dismissedChecks = settings.dismissedChecks,
            chosenCurrency = chosenCurrency
        )
        InsightsUiState(
            period = period,
            insights = insights,
            items = TrackedItems.of(catalog, insights.currency, today),
            budget = settings.monthlyBudget?.takeIf { it.currency == insights.currency },
            isLoading = false
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = InsightsUiState()
    )

    fun selectPeriod(period: InsightPeriod) {
        periodFlow.value = period
    }

    fun selectCurrency(currency: String) {
        chosenCurrencyFlow.value = currency
    }

    /** Zero removes the budget. */
    fun saveBudget(cents: Long) {
        val currency = uiState.value.insights.currency
        viewModelScope.launch {
            settingsStore.saveMonthlyBudget(if (cents > 0L) MonthlyBudget(cents, currency) else null)
        }
    }

    fun dismissCheck(key: String) {
        viewModelScope.launch { settingsStore.dismissCheck(key) }
    }

    class Factory(
        private val repository: ReceiptRepository,
        private val settingsStore: SettingsStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return InsightsViewModel(repository, settingsStore) as T
        }
    }
}
