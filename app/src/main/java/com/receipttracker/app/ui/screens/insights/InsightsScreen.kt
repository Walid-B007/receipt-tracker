package com.receipttracker.app.ui.screens.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.receipttracker.app.R
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.InsightPeriod
import com.receipttracker.app.ui.components.AppChip
import com.receipttracker.app.ui.components.AppScaffold
import com.receipttracker.app.ui.components.EmptyState
import com.receipttracker.app.ui.components.SegmentedSwitch

internal val SCREEN_MARGIN = 16.dp

private enum class InsightsTab(val label: String) { SPENDING("Spending"), PRICES("Prices"), ITEMS("Items") }

/** Where a tap on the overview leads. */
class InsightsNavigation(
    val openItems: (category: GroceryCategory?, period: InsightPeriod, currency: String) -> Unit,
    val openProduct: (key: String) -> Unit,
    val addPackSize: (key: String) -> Unit,
    val openReceipt: (id: Long) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(
    viewModel: InsightsViewModel,
    navigation: InsightsNavigation
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(InsightsTab.SPENDING) }
    // Kept here, so that every tab is where it was left.
    val listStates = InsightsTab.entries.associateWith { rememberLazyListState() }

    AppScaffold(title = "Insights") { innerPadding ->
        if (state.isLoading) return@AppScaffold
        val insights = state.insights
        if (state.items.isEmpty()) {
            EmptyState(
                picture = R.drawable.scene_insights,
                title = "Your insights will grow here",
                body = "Add a few receipts to see where the money goes, what prices do and what you may need again.",
                modifier = Modifier.padding(innerPadding)
            )
            return@AppScaffold
        }
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            SegmentedSwitch(
                labels = InsightsTab.entries.map { it.label },
                selectedIndex = tab.ordinal,
                onSelect = { tab = InsightsTab.entries[it] },
                modifier = Modifier.padding(horizontal = SCREEN_MARGIN, vertical = 6.dp)
            )
            // Amounts of different currencies are never added up, so this applies to all tabs.
            if (insights.availableCurrencies.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(start = SCREEN_MARGIN, end = SCREEN_MARGIN, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(insights.availableCurrencies) { code ->
                        AppChip(code, selected = code == insights.currency, onClick = { viewModel.selectCurrency(code) })
                    }
                }
            }
            when (tab) {
                InsightsTab.SPENDING -> SpendingTab(state, viewModel, navigation, listStates.getValue(tab))
                InsightsTab.PRICES -> PricesTab(insights, navigation, listStates.getValue(tab))
                InsightsTab.ITEMS -> ItemsTab(state.items, insights.currency, navigation.openProduct, listStates.getValue(tab))
            }
        }
    }
}

/** Entries are as wide as the screen, so that rows which scroll sideways can run to its edges; see [card]. */
@Composable
internal fun InsightsList(state: LazyListState, content: LazyListScope.() -> Unit) = LazyColumn(
    state = state,
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = content
)

/** An entry with the usual margin at both sides. */
internal fun LazyListScope.card(key: String, content: @Composable LazyItemScope.() -> Unit) = item(key = key) {
    Box(Modifier.padding(horizontal = SCREEN_MARGIN)) { this@item.content() }
}
