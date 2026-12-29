package com.receipttracker.app.ui.screens.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.receipttracker.app.data.ReceiptRepository
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.InsightPeriod
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.ProductKind
import com.receipttracker.app.data.model.ProductSpend
import com.receipttracker.app.data.model.SpendingInsightsCalculator
import com.receipttracker.app.ui.components.AppCard
import com.receipttracker.app.ui.components.AppChip
import com.receipttracker.app.ui.components.AppScaffold
import com.receipttracker.app.ui.components.SearchField
import com.receipttracker.app.ui.components.chartColor
import com.receipttracker.app.ui.components.SectionTitle
import com.receipttracker.app.ui.components.SupportingText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/** The products of one category in one period, or of all categories when [category] is null. */
class ItemsViewModel(
    val category: GroceryCategory?,
    val period: InsightPeriod,
    val currency: String,
    repository: ReceiptRepository
) : ViewModel() {

    /** Null while loading. */
    val products: StateFlow<List<ProductSpend>?> = repository.catalog.map { catalog ->
        SpendingInsightsCalculator.productSpend(catalog, period, currency, LocalDate.now())
            .filter { category == null || it.product.category == category }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    class Factory(
        private val category: GroceryCategory?,
        private val period: InsightPeriod,
        private val currency: String,
        private val repository: ReceiptRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ItemsViewModel(category, period, currency, repository) as T
    }
}

@Composable
fun ItemsScreen(viewModel: ItemsViewModel, onBack: () -> Unit, onProductClick: (String) -> Unit) {
    val loaded by viewModel.products.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var kindName by rememberSaveable { mutableStateOf<String?>(null) }
    var byQuantity by rememberSaveable { mutableStateOf(false) }

    AppScaffold(title = viewModel.category?.displayName ?: "All items", onBack = onBack) { innerPadding ->
        val products = loaded ?: return@AppScaffold
        val kinds = remember(products) { SpendingInsightsCalculator.kindSpend(products) }
        val shown = remember(products, query, kindName, byQuantity) {
            products
                .filter { kindName == null || it.product.kind?.name.orEmpty() == kindName }
                .filter { entry ->
                    query.isBlank() || listOfNotNull(entry.product.name, entry.product.kind?.displayName)
                        .any { it.contains(query.trim(), ignoreCase = true) }
                }
                .let { list -> if (byQuantity) list.sortedByDescending { it.pieces } else list }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            item(key = "total") {
                SupportingText(viewModel.period.label)
                Text(
                    MoneyUtils.formatCents(products.sumOf { it.totalCents }, viewModel.currency),
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(Modifier.height(12.dp))
            }
            if (viewModel.category == null) {
                item(key = "search") {
                    SearchField(query, { query = it }, placeholder = "Search items", modifier = Modifier.padding(bottom = 8.dp))
                }
            } else if (kinds.size > 1) {
                item(key = "kinds") {
                    AppCard(Modifier.padding(bottom = 12.dp)) {
                        SectionTitle("By type")
                        Spacer(Modifier.height(6.dp))
                        kinds.forEach { entry ->
                            SpendBarRow(
                                label = kindLabel(entry.kind),
                                cents = entry.totalCents,
                                largestCents = kinds.first().totalCents,
                                totalCents = kinds.sumOf { it.totalCents },
                                currency = viewModel.currency,
                                color = viewModel.category.chartColor(),
                                onClick = {
                                    val tapped = entry.kind?.name.orEmpty()
                                    kindName = if (kindName == tapped) null else tapped
                                }
                            )
                        }
                    }
                }
            }
            item(key = "sort") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppChip("Most spent", selected = !byQuantity, onClick = { byQuantity = false })
                    AppChip("Most bought", selected = byQuantity, onClick = { byQuantity = true })
                    kindName?.let { name ->
                        AppChip(
                            label = kindLabel(ProductKind.fromStored(name)),
                            selected = true,
                            onClick = { kindName = null },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Show all types",
                                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                                )
                            }
                        )
                    }
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") { SupportingText("Nothing found.", Modifier.padding(vertical = 16.dp)) }
            }
            if (shown.isNotEmpty()) {
                item(key = "gap") { Spacer(Modifier.height(6.dp)) }
            }
            items(shown, key = { it.product.key }) { entry ->
                AppCard(Modifier.padding(bottom = 8.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                    ProductSpendLine(entry, viewModel.currency, onProductClick)
                }
            }
        }
    }
}

private fun kindLabel(kind: ProductKind?): String = kind?.displayName ?: "Other"
