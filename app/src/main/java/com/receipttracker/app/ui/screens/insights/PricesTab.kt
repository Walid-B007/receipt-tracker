package com.receipttracker.app.ui.screens.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.receipttracker.app.R
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.PriceChange
import com.receipttracker.app.data.model.Product
import com.receipttracker.app.data.model.SpendingInsights
import com.receipttracker.app.data.model.SpendingInsightsCalculator
import com.receipttracker.app.data.model.StoreComparison
import com.receipttracker.app.data.model.StorePrice
import com.receipttracker.app.ui.components.AppCard
import com.receipttracker.app.ui.components.ItemPicture
import com.receipttracker.app.ui.components.Scene
import com.receipttracker.app.ui.components.SectionTitle
import com.receipttracker.app.ui.components.StoreBadge
import com.receipttracker.app.ui.components.SupportingText
import com.receipttracker.app.ui.components.tint
import com.receipttracker.app.ui.theme.appColors
import com.receipttracker.app.ui.theme.tabular
import kotlin.math.abs
import kotlin.math.roundToInt

private const val ROWS_PER_CARD = 5
private const val TILES_PER_ROW = 2

/** What things cost: between stores, and over time. Does not depend on the period chosen for the spending. */
@Composable
internal fun PricesTab(insights: SpendingInsights, navigation: InsightsNavigation, listState: LazyListState) {
    val currency = insights.currency
    InsightsList(listState) {
        if (insights.storeComparisons.isEmpty() && insights.needingSize.isEmpty() && insights.priceChanges.isEmpty()) {
            card("empty") {
                AppCard {
                    Scene(R.drawable.scene_insights, Modifier.align(Alignment.CenterHorizontally), size = 170.dp)
                    Spacer(Modifier.height(12.dp))
                    SectionTitle("Nothing to compare yet")
                    SupportingText("Prices appear here once you buy the same thing in two stores, or again at a new price.")
                }
            }
        }
        if (insights.storeComparisons.isNotEmpty()) {
            card("comparisons-title") {
                TabHeading("Compare stores", "The latest price you paid in each store")
            }
            items(insights.storeComparisons, key = { "compare-${it.name}" }) { comparison ->
                ComparisonCard(comparison, currency, navigation.openProduct, Modifier.padding(horizontal = SCREEN_MARGIN))
            }
        }
        if (insights.needingSize.isNotEmpty()) {
            card("sizes-title") {
                TabHeading("Pack size needed", "More than one store sells you this kind of item. Add the size once to compare the price per kg.")
            }
            item(key = "sizes") {
                LazyRow(
                    contentPadding = PaddingValues(start = SCREEN_MARGIN, end = SCREEN_MARGIN, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(insights.needingSize, key = { it.key }) { product ->
                        MissingSizeCard(product, onOpen = { navigation.openProduct(product.key) }) {
                            navigation.addPackSize(product.key)
                        }
                    }
                }
            }
        }
        if (insights.priceChanges.isNotEmpty()) {
            card("prices") { PriceChangesCard(insights.priceChanges, currency, navigation.openProduct) }
        }
    }
}

@Composable
private fun TabHeading(title: String, explanation: String) {
    Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp)) {
        SectionTitle(title)
        SupportingText(explanation)
    }
}

@Composable
private fun ComparisonCard(
    comparison: StoreComparison,
    currency: String,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    AppCard(modifier) {
        SectionTitle(comparison.name)
        val isCheaper = comparison.savingPercent >= SpendingInsightsCalculator.MIN_CHANGE_PERCENT
        Spacer(Modifier.height(6.dp))
        StateLabel(
            if (isCheaper) "${comparison.savingPercent.roundToInt()}% less at ${comparison.prices.first().storeName}"
            else "About the same",
            container = if (isCheaper) MaterialTheme.appColors.successContainer else MaterialTheme.colorScheme.surfaceVariant,
            content = if (isCheaper) MaterialTheme.appColors.success else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            comparison.prices.chunked(TILES_PER_ROW).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { price ->
                        PriceTile(price, currency, isCheaper && price === comparison.prices.first(), onClick, Modifier.weight(1f))
                    }
                    repeat(TILES_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun PriceTile(
    price: StorePrice,
    currency: String,
    isCheapest: Boolean,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.appColors
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .clip(shape)
            .clickable(role = Role.Button) { onClick(price.product.key) }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(price.product.category.tint().copy(alpha = 0.1f), shape)
                .then(if (isCheapest) Modifier.border(2.dp, colors.success, shape) else Modifier)
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            ItemPicture(price.product, size = 100.dp, isPlain = true)
        }
        Spacer(Modifier.height(10.dp))
        // Clear of the rounded corners, which would cut into the letters.
        Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StoreBadge(price.storeName, size = 32.dp)
                Spacer(Modifier.width(8.dp))
                Text(price.storeName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                MoneyUtils.formatPrice(price.price, currency),
                style = MaterialTheme.typography.titleMedium.tabular,
                color = if (isCheapest) colors.success else Color.Unspecified
            )
            SupportingText(productTitle(price.product))
        }
    }
}

/** Many shops do not print the weight, without which prices per kilogram cannot be compared. */
@Composable
private fun MissingSizeCard(product: Product, onOpen: () -> Unit, onAdd: () -> Unit) {
    AppCard(Modifier.width(164.dp), contentPadding = PaddingValues(12.dp), onClick = onOpen) {
        ItemPicture(product, Modifier.align(Alignment.CenterHorizontally), size = 104.dp, isPlain = true)
        Spacer(Modifier.height(8.dp))
        // Always two lines high, so that the buttons of all cards line up.
        Text(product.name, style = MaterialTheme.typography.titleSmall, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            product.storeNames.joinToString(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("Add size") }
    }
}

@Composable
private fun PriceChangesCard(changes: List<PriceChange>, currency: String, onClick: (String) -> Unit) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    AppCard {
        SectionTitle("Price changes")
        SupportingText("Things you bought again at a new price, in the last 6 months")
        Spacer(Modifier.height(6.dp))
        changes.take(if (showAll) changes.size else ROWS_PER_CARD).forEach { change ->
            val isUp = change.percent > 0.0
            ProductLine(
                picture = { ItemPicture(change.product) },
                title = change.product.name,
                subtitle = "${MoneyUtils.formatCents(change.before.cents, currency)} → " +
                    "${MoneyUtils.formatPrice(change.now, currency)} · ${change.storeName}",
                value = "${if (isUp) "+" else "\u2212"}${abs(change.percent).roundToInt()}%",
                valueColor = if (isUp) MaterialTheme.appColors.warning else MaterialTheme.appColors.success,
                valueIcon = if (isUp) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown,
                onClick = { onClick(change.product.key) }
            )
        }
        if (!showAll && changes.size > ROWS_PER_CARD) {
            TextButton(onClick = { showAll = true }, contentPadding = PaddingValues(0.dp)) { Text("Show all ${changes.size}") }
        }
    }
}
