package com.receipttracker.app.ui.screens.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receipttracker.app.data.local.MonthlyBudget
import com.receipttracker.app.data.model.CategoryChange
import com.receipttracker.app.data.model.CategorySpend
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.InsightPeriod
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.MonthSpend
import com.receipttracker.app.data.model.ProductSpend
import com.receipttracker.app.data.model.ReceiptCheck
import com.receipttracker.app.data.model.ReceiptDates
import com.receipttracker.app.data.model.SpendingInsights
import com.receipttracker.app.data.model.StoreSpend
import com.receipttracker.app.ui.components.AppCard
import com.receipttracker.app.ui.components.AppChip
import com.receipttracker.app.ui.components.CategoryPicture
import com.receipttracker.app.ui.components.HeroCard
import com.receipttracker.app.ui.components.PictureTile
import com.receipttracker.app.ui.components.SectionTitle
import com.receipttracker.app.ui.components.StoreTile
import com.receipttracker.app.ui.components.SupportingText
import com.receipttracker.app.ui.components.chartColor
import com.receipttracker.app.ui.components.chartOrder
import com.receipttracker.app.ui.components.picture
import com.receipttracker.app.ui.screens.review.AmountField
import com.receipttracker.app.ui.theme.tabular
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private const val ITEMS_SHOWN = 5
private const val CHANGES_SHOWN = 4
private const val CHECKS_SHOWN = 3

/** Where the money went, in the chosen period. */
@Composable
internal fun SpendingTab(
    state: InsightsUiState,
    viewModel: InsightsViewModel,
    navigation: InsightsNavigation,
    listState: LazyListState
) {
    val insights = state.insights
    val currency = insights.currency
    var showBudgetDialog by rememberSaveable { mutableStateOf(false) }

    InsightsList(listState) {
        item(key = "filters") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = SCREEN_MARGIN),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(InsightPeriod.entries) { period ->
                    AppChip(period.label, selected = period == state.period, onClick = { viewModel.selectPeriod(period) })
                }
            }
        }
        card("summary") {
            SummaryCard(state.period, insights, state.budget, onEditBudget = { showBudgetDialog = true })
        }
        if (insights.checks.isNotEmpty()) {
            card("checks") { ChecksCard(insights.checks, currency, navigation.openReceipt, viewModel::dismissCheck) }
        }
        card("categories") {
            CategoryCard(insights.categories, currency) { navigation.openItems(it, state.period, currency) }
        }
        if (insights.categoryChanges.isNotEmpty()) {
            card("changes") {
                CategoryChangesCard(insights.categoryChanges, state.period.previousLabel, currency) {
                    navigation.openItems(it, state.period, currency)
                }
            }
        }
        card("months") { MonthlyTrendCard(insights.months, currency) }
        if (insights.stores.isNotEmpty()) {
            item(key = "stores") { StoreStrip(insights.stores, currency) }
        }
        if (insights.products.isNotEmpty()) {
            card("products") {
                TopItemsCard(insights.products, currency, navigation.openProduct) {
                    navigation.openItems(null, state.period, currency)
                }
            }
        }
    }

    if (showBudgetDialog) {
        BudgetDialog(
            current = state.budget,
            onDismiss = { showBudgetDialog = false },
            onSave = { cents ->
                viewModel.saveBudget(cents)
                showBudgetDialog = false
            }
        )
    }
}

@Composable
private fun SummaryCard(
    period: InsightPeriod,
    insights: SpendingInsights,
    budget: MonthlyBudget?,
    onEditBudget: () -> Unit
) {
    HeroCard {
        SupportingText(if (period == InsightPeriod.ALL_TIME) "Total spent" else "Spent, ${period.label.lowercase()}")
        BasicText(
            text = MoneyUtils.formatCents(insights.totalSpendCents, insights.currency),
            style = MaterialTheme.typography.displaySmall.copy(color = MaterialTheme.colorScheme.onSurface),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 42.sp)
        )
        insights.previousSpendCents?.takeIf { it > 0L }?.let { previous ->
            Spacer(Modifier.height(4.dp))
            ChangeLine(insights.totalSpendCents, previous, period.previousLabel)
        }
        if (period == InsightPeriod.THIS_MONTH) {
            Spacer(Modifier.height(12.dp))
            insights.monthForecastCents?.let { forecast ->
                SupportingText(
                    "About ${MoneyUtils.formatRounded(forecast, insights.currency)} by the end of the month at your usual pace"
                )
                Spacer(Modifier.height(6.dp))
            }
            BudgetLine(insights.totalSpendCents, budget, insights.currency, onEditBudget)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HeroStat("Receipts", insights.receiptCount.toString(), Modifier.weight(1f).fillMaxHeight())
            HeroStat(
                "Average receipt",
                MoneyUtils.formatCents(insights.averageBasketCents, insights.currency),
                Modifier.weight(1f).fillMaxHeight()
            )
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String, modifier: Modifier = Modifier) = SmallStat(
    label,
    value,
    modifier
        .background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(18.dp))
        .padding(horizontal = 14.dp, vertical = 10.dp)
)

/** Shows the proportions at a glance, around the largest category. The rows below name every colour, with amounts. */
@Composable
private fun SpendingDonut(categories: List<CategorySpend>, modifier: Modifier = Modifier) {
    val slices = chartOrder.mapNotNull { category -> categories.firstOrNull { it.category == category } }
        .groupBy({ it.category.chartColor() }, { it.totalCents })
        .map { (color, amounts) -> color to amounts.sum() }
    val total = slices.sumOf { it.second }.coerceAtLeast(1L).toFloat()
    val largest = categories.first()
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clearAndSetSemantics {}) {
            PictureTile(largest.category.picture, largest.category, size = 72.dp, isPlain = true)
            Text("${(largest.totalCents * 100f / total).roundToInt()}%", style = MaterialTheme.typography.titleLarge)
        }
        DonutRing(slices, total, Modifier.matchParentSize())
    }
}

@Composable
private fun DonutRing(slices: List<Pair<Color, Long>>, total: Float, modifier: Modifier) {
    Canvas(modifier.semantics { contentDescription = "Chart of the spending by category, listed below" }) {
        val width = 22.dp.toPx()
        val radius = (size.minDimension - width) / 2
        val gap = if (slices.size > 1) Math.toDegrees(2.dp.toPx() / radius.toDouble()).toFloat() else 0f
        var start = -90f
        slices.forEach { (color, cents) ->
            val sweep = cents / total * 360f
            drawArc(
                color = color,
                startAngle = start + gap / 2,
                sweepAngle = (sweep - gap).coerceAtLeast(0.8f),
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2),
                style = Stroke(width)
            )
            start += sweep
        }
    }
}

@Composable
private fun BudgetLine(spentCents: Long, budget: MonthlyBudget?, currency: String, onEdit: () -> Unit) {
    if (budget == null) {
        TextButton(onClick = onEdit, contentPadding = PaddingValues(0.dp)) { Text("Set a monthly budget") }
        return
    }
    val left = budget.cents - spentCents
    val isOver = left < 0L
    val total = MoneyUtils.formatCents(budget.cents, currency)
    LinearProgressIndicator(
        progress = { (spentCents.toFloat() / budget.cents).coerceIn(0f, 1f) },
        color = if (isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        drawStopIndicator = {},
        modifier = Modifier.fillMaxWidth().height(10.dp)
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = if (isOver) "${MoneyUtils.formatCents(-left, currency)} over your $total budget"
            else "${MoneyUtils.formatCents(left, currency)} left of $total",
            style = MaterialTheme.typography.bodyMedium,
            color = if (isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onEdit) { Text("Change") }
    }
}

@Composable
private fun BudgetDialog(current: MonthlyBudget?, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var amount by rememberSaveable { mutableStateOf(current?.let { MoneyUtils.centsToPlainString(it.cents) }.orEmpty()) }
    val cents = MoneyUtils.parseAmountToCents(amount) ?: 0L
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Monthly budget") },
        text = {
            AmountField(
                label = "Amount per month",
                value = amount,
                onValueChange = { amount = MoneyUtils.sanitizeAmountInput(it) },
                imeAction = ImeAction.Done
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(cents) }, enabled = cents > 0L) { Text("Save") }
        },
        dismissButton = {
            if (current == null) TextButton(onClick = onDismiss) { Text("Cancel") }
            else TextButton(onClick = { onSave(0L) }) { Text("Remove budget") }
        }
    )
}

@Composable
private fun ChangeLine(currentCents: Long, previousCents: Long, previousLabel: String) {
    val percent = ((currentCents - previousCents) * 100.0 / previousCents).roundToInt()
    val (icon, text) = when {
        percent > 0 -> Icons.AutoMirrored.Filled.TrendingUp to "$percent% more than $previousLabel"
        percent < 0 -> Icons.AutoMirrored.Filled.TrendingDown to "${abs(percent)}% less than $previousLabel"
        else -> Icons.AutoMirrored.Filled.TrendingFlat to "About the same as $previousLabel"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(6.dp))
        SupportingText(text)
    }
}

/** Mistakes in receipts skew everything below, so they come before the charts. */
@Composable
private fun ChecksCard(
    checks: List<ReceiptCheck>,
    currency: String,
    onOpen: (Long) -> Unit,
    onDismiss: (String) -> Unit
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    AppCard {
        SectionTitle("Worth checking")
        Spacer(Modifier.height(4.dp))
        checks.take(if (showAll) checks.size else CHECKS_SHOWN).forEach { check ->
            ClickableRow(onClick = { onOpen(check.receiptId) }) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when (check) {
                            is ReceiptCheck.Duplicate -> "Saved ${check.copies} times?"
                            is ReceiptCheck.DoesNotAddUp -> "Items don't add up to the total"
                        },
                        style = MaterialTheme.typography.bodyLarge
                    )
                    SupportingText(
                        "${check.storeName} · ${ReceiptDates.formatDayForList(check.date.toString())} · " +
                            MoneyUtils.formatCents(check.totalCents, currency)
                    )
                }
                IconButton(onClick = { onDismiss(check.key) }) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Ignore, this receipt is fine",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (!showAll && checks.size > CHECKS_SHOWN) {
            TextButton(onClick = { showAll = true }, contentPadding = PaddingValues(0.dp)) { Text("Show all ${checks.size}") }
        }
    }
}

@Composable
private fun CategoryCard(categories: List<CategorySpend>, currency: String, onClick: (GroceryCategory) -> Unit) {
    AppCard {
        SectionTitle("Categories")
        Spacer(Modifier.height(6.dp))
        if (categories.isEmpty()) {
            SupportingText("No items in this period yet. Add items to a receipt to see where the money goes.")
            return@AppCard
        }
        val total = categories.sumOf { it.totalCents }
        val largest = categories.first().totalCents
        SpendingDonut(categories, Modifier.padding(vertical = 10.dp).size(188.dp).align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(8.dp))
        categories.forEach { entry ->
            SpendBarRow(
                picture = { CategoryPicture(entry.category) },
                label = entry.category.displayName,
                cents = entry.totalCents,
                largestCents = largest,
                totalCents = total,
                currency = currency,
                color = entry.category.chartColor(),
                onClick = { onClick(entry.category) }
            )
        }
    }
}

@Composable
private fun CategoryChangesCard(
    changes: List<CategoryChange>,
    previousLabel: String,
    currency: String,
    onClick: (GroceryCategory) -> Unit
) {
    AppCard {
        SectionTitle("What changed")
        SupportingText("Compared with $previousLabel")
        Spacer(Modifier.height(6.dp))
        changes.take(CHANGES_SHOWN).forEach { change ->
            ProductLine(
                picture = { CategoryPicture(change.category) },
                title = change.category.displayName,
                subtitle = if (change.changeCents > 0L) "Spent more" else "Spent less",
                value = MoneyUtils.formatSigned(change.changeCents, currency),
                onClick = { onClick(change.category) }
            )
        }
    }
}

/** One value label at a time: the tapped month's, which starts as the current month. */
@Composable
private fun MonthlyTrendCard(months: List<MonthSpend>, currency: String) {
    var selectedIndex by rememberSaveable { mutableIntStateOf(months.lastIndex) }
    val selected = months.getOrNull(selectedIndex) ?: return
    val maxCents = max(months.maxOf { it.totalCents }, 1L)

    AppCard {
        SectionTitle("Last ${months.size} months")
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                SupportingText(ReceiptDates.formatMonth(selected.month))
                Text(
                    MoneyUtils.formatCents(selected.totalCents, currency),
                    style = MaterialTheme.typography.titleLarge
                )
            }
            SupportingText(receiptCountText(selected.receiptCount))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            months.forEachIndexed { index, month ->
                val isSelected = index == selectedIndex
                val spoken = "${ReceiptDates.formatMonth(month.month)}, " +
                    "${MoneyUtils.formatCents(month.totalCents, currency)}, ${receiptCountText(month.receiptCount)}"
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .selectable(
                            selected = isSelected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                            onClick = { selectedIndex = index }
                        )
                        .semantics(mergeDescendants = true) { contentDescription = spoken },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.height(128.dp), contentAlignment = Alignment.BottomCenter) {
                        if (month.totalCents > 0L) {
                            val fraction = (month.totalCents.toFloat() / maxCents).coerceIn(0.02f, 1f)
                            Box(
                                Modifier
                                    .width(30.dp)
                                    .fillMaxHeight(fraction)
                                    .background(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = if (isSelected) 1f else 0.38f),
                                        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)
                                    )
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = month.month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StoreStrip(stores: List<StoreSpend>, currency: String) {
    Column {
        SectionTitle("Top stores", Modifier.padding(horizontal = SCREEN_MARGIN + 4.dp))
        Spacer(Modifier.height(8.dp))
        LazyRow(
            contentPadding = PaddingValues(start = SCREEN_MARGIN, end = SCREEN_MARGIN, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(stores) { store ->
                AppCard(Modifier.width(158.dp), contentPadding = PaddingValues(12.dp)) {
                    StoreTile(store.storeName, Modifier.align(Alignment.CenterHorizontally), size = 78.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(store.storeName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        MoneyUtils.formatCents(store.totalCents, currency),
                        style = MaterialTheme.typography.titleMedium.tabular
                    )
                    SupportingText(receiptCountText(store.receiptCount))
                }
            }
        }
    }
}

@Composable
private fun TopItemsCard(
    products: List<ProductSpend>,
    currency: String,
    onClick: (String) -> Unit,
    onShowAll: () -> Unit
) {
    var byQuantity by rememberSaveable { mutableStateOf(false) }
    AppCard {
        SectionTitle("Top items")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppChip("Most spent", selected = !byQuantity, onClick = { byQuantity = false })
            AppChip("Most bought", selected = byQuantity, onClick = { byQuantity = true })
        }
        val shown = if (byQuantity) products.sortedByDescending { it.pieces } else products
        shown.take(ITEMS_SHOWN).forEach { ProductSpendLine(it, currency, onClick) }
        if (products.size > ITEMS_SHOWN) {
            TextButton(onClick = onShowAll, contentPadding = PaddingValues(0.dp)) { Text("All ${products.size} items") }
        }
    }
}

private fun receiptCountText(count: Int): String = when (count) {
    0 -> "No receipts"
    1 -> "1 receipt"
    else -> "$count receipts"
}
