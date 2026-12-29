package com.receipttracker.app.ui.screens.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.receipttracker.app.R
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.NeedState
import com.receipttracker.app.data.model.PriceMeasure
import com.receipttracker.app.data.model.ReceiptDates
import com.receipttracker.app.data.model.TrackedItem
import com.receipttracker.app.ui.components.AppCard
import com.receipttracker.app.ui.components.AppChip
import com.receipttracker.app.ui.components.ChipPicture
import com.receipttracker.app.ui.components.ItemPicture
import com.receipttracker.app.ui.components.Scene
import com.receipttracker.app.ui.components.SearchField
import com.receipttracker.app.ui.components.SectionTitle
import com.receipttracker.app.ui.components.SupportingText
import com.receipttracker.app.ui.components.tint
import com.receipttracker.app.ui.theme.appColors
import com.receipttracker.app.ui.theme.tabular

/** Everything ever bought, what is probably needed again first. */
@Composable
internal fun ItemsTab(items: List<TrackedItem>, currency: String, onOpen: (String) -> Unit, listState: LazyListState) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<GroceryCategory?>(null) }
    var onlyNeeded by rememberSaveable { mutableStateOf(false) }

    val categories = remember(items) { GroceryCategory.entries.filter { entry -> items.any { it.product.category == entry } } }
    val neededCount = remember(items) { items.count { it.rhythm?.state == NeedState.LIKELY_NEEDED } }
    val shown = remember(items, query, category, onlyNeeded) {
        items.filter { item ->
            (category == null || item.product.category == category) &&
                (!onlyNeeded || item.rhythm?.state == NeedState.LIKELY_NEEDED) &&
                (query.isBlank() || listOfNotNull(item.product.name, item.product.kind?.displayName)
                    .any { it.contains(query.trim(), ignoreCase = true) })
        }
    }

    // Large text needs the whole width; a wide screen has room for more.
    val columns = with(LocalConfiguration.current) { (screenWidthDp / (180 * fontScale.coerceAtLeast(1f))).toInt() }.coerceIn(1, 5)

    InsightsList(listState) {
        card("search") { SearchField(query, { query = it }, placeholder = "Search items") }
        item(key = "chips") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = SCREEN_MARGIN),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    AppChip("All", selected = category == null && !onlyNeeded, leadingIcon = {
                        Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                    }, onClick = {
                        category = null
                        onlyNeeded = false
                    })
                }
                if (neededCount > 0) {
                    item { AppChip("Likely needed ($neededCount)", selected = onlyNeeded, onClick = { onlyNeeded = !onlyNeeded }) }
                }
                items(categories) { entry ->
                    AppChip(entry.displayName, selected = category == entry, leadingIcon = { ChipPicture(entry) }, onClick = {
                        category = if (category == entry) null else entry
                    })
                }
            }
        }
        if (neededCount > 0) {
            card("explanation") {
                SupportingText(
                    "\u201CLikely needed\u201D is a guess from how often you buy something, not from what is left at home.",
                    Modifier.padding(horizontal = 4.dp)
                )
            }
        }
        if (shown.isEmpty()) {
            card("empty") {
                Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Scene(R.drawable.scene_nothing_found, size = 180.dp)
                    Spacer(Modifier.height(12.dp))
                    SectionTitle("Nothing found")
                }
            }
        }
        items(shown.chunked(columns), key = { it.first().product.key }) { row ->
            Row(
                Modifier.padding(horizontal = SCREEN_MARGIN).height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                row.forEach { TrackedItemCard(it, currency, onOpen, Modifier.weight(1f).fillMaxHeight()) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun TrackedItemCard(item: TrackedItem, currency: String, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val last = item.last
    AppCard(modifier, contentPadding = PaddingValues(8.dp), onClick = { onOpen(item.product.key) }) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(item.product.category.tint().copy(alpha = 0.1f), RoundedCornerShape(18.dp))
        ) {
            // The same height with and without a label, which sits above the picture.
            val space = if (item.rhythm != null) PaddingValues(top = 36.dp, bottom = 12.dp) else PaddingValues(vertical = 24.dp)
            ItemPicture(item.product, Modifier.align(Alignment.Center).padding(space), size = 104.dp, isPlain = true)
            item.rhythm?.let { NeedLabel(it.state, Modifier.padding(8.dp)) }
        }
        Column(Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 6.dp)) {
            Text(
                productTitle(item.product),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            val perUnit = last.comparablePrice.takeIf { it.measure != last.price.measure && it.measure != PriceMeasure.PIECE }
            Text(MoneyUtils.formatPrice(last.price, currency), style = MaterialTheme.typography.titleMedium.tabular)
            perUnit?.let { SupportingText(MoneyUtils.formatPrice(it, currency)) }
            SupportingText(listOfNotNull(last.storeName, last.date?.let { ReceiptDates.formatDayForList(it.toString()) }).joinToString(" · "))
            SupportingText(
                when (val days = item.rhythm?.everyDays) {
                    null -> if (item.timesBought == 1) "Bought once" else "Bought ${item.timesBought} times"
                    1 -> "Every day"
                    else -> "About every $days days"
                }
            )
        }
    }
}

@Composable
private fun NeedLabel(state: NeedState, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.appColors
    val scheme = MaterialTheme.colorScheme
    val (text, container, content) = when (state) {
        NeedState.LIKELY_NEEDED -> Triple("Likely needed", colors.warningContainer, colors.warning)
        NeedState.DUE_SOON -> Triple("Due soon", scheme.primaryContainer, scheme.onPrimaryContainer)
        NeedState.BOUGHT_RECENTLY -> Triple("Bought recently", colors.successContainer, colors.success)
    }
    StateLabel(text, container, content, modifier)
}
