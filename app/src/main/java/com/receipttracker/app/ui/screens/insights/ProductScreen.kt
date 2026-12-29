package com.receipttracker.app.ui.screens.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.receipttracker.app.data.ReceiptRepository
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.PackSize
import com.receipttracker.app.data.model.PriceMeasure
import com.receipttracker.app.data.model.PricePoint
import com.receipttracker.app.data.model.Product
import com.receipttracker.app.data.model.ProductKind
import com.receipttracker.app.data.model.Purchase
import com.receipttracker.app.data.model.ReceiptDates
import com.receipttracker.app.data.model.SpendingInsightsCalculator
import com.receipttracker.app.ui.components.AppCard
import com.receipttracker.app.ui.components.AppScaffold
import com.receipttracker.app.ui.components.ItemPicture
import com.receipttracker.app.ui.components.SectionTitle
import com.receipttracker.app.ui.components.StoreBadge
import com.receipttracker.app.ui.components.SupportingText
import com.receipttracker.app.ui.components.tint
import com.receipttracker.app.ui.screens.review.formatQuantity
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ProductUiState {
    data object Loading : ProductUiState
    data object NotFound : ProductUiState
    data class Loaded(
        val product: Product,
        val currency: String,
        /** Per store, most recently visited first. */
        val priceHistory: List<Pair<String, List<PricePoint>>>,
        /** Products that could be the same one, the likeliest first. */
        val others: List<Product>
    ) : ProductUiState
}

class ProductViewModel(productKey: String, private val repository: ReceiptRepository) : ViewModel() {

    val uiState: StateFlow<ProductUiState> = repository.catalog.map { catalog ->
        val product = catalog.product(productKey) ?: return@map ProductUiState.NotFound
        // Amounts in different currencies cannot be shown as one history.
        val currency = product.purchases.groupingBy { it.currency }.eachCount().maxBy { it.value }.key
        ProductUiState.Loaded(
            product = product,
            currency = currency,
            priceHistory = SpendingInsightsCalculator.priceHistory(product, currency).toList()
                .sortedByDescending { (_, points) -> points.last().date },
            others = catalog.products.filter { it.key != product.key }.sortedWith(
                compareByDescending<Product> { it.comparisonName != null && it.comparisonName == product.comparisonName }
                    .thenByDescending { it.kind != null && it.kind == product.kind }
                    .thenByDescending { it.category == product.category }
                    .thenBy { it.name.lowercase() }
            )
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProductUiState.Loading)

    private fun change(action: suspend (Product) -> Unit) {
        val product = (uiState.value as? ProductUiState.Loaded)?.product ?: return
        viewModelScope.launch { action(product) }
    }

    fun correct(name: String, category: GroceryCategory, kind: ProductKind?, size: PackSize?) =
        change { repository.correctProduct(it, name, category, kind, size) }

    fun linkTo(other: Product) = change { repository.linkProducts(it, other) }

    fun reset() = change { repository.resetProduct(it) }

    class Factory(private val productKey: String, private val repository: ReceiptRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ProductViewModel(productKey, repository) as T
    }
}

@Composable
fun ProductScreen(
    viewModel: ProductViewModel,
    onBack: () -> Unit,
    onReceiptClick: (Long) -> Unit,
    startEditing: Boolean = false
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var isEditing by rememberSaveable { mutableStateOf(startEditing) }
    val loaded = state as? ProductUiState.Loaded

    // The last receipt with this product was deleted.
    LaunchedEffect(state) { if (state is ProductUiState.NotFound) onBack() }

    AppScaffold(
        title = "Item",
        onBack = onBack,
        actions = {
            if (loaded != null) {
                IconButton(onClick = { isEditing = true }) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit label")
                }
            }
        }
    ) { innerPadding ->
        if (loaded == null) return@AppScaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProductHeader(loaded.product, loaded.currency, onAddSize = { isEditing = true })
            loaded.priceHistory.forEach { (store, points) -> PriceHistoryCard(store, points, loaded.currency) }
            PurchasesCard(loaded.product, loaded.currency, onReceiptClick)
        }
    }

    if (isEditing && loaded != null) {
        ProductLabelSheet(
            product = loaded.product,
            others = loaded.others,
            onDismiss = { isEditing = false },
            onSave = { name, category, kind, size ->
                viewModel.correct(name, category, kind, size)
                isEditing = false
            },
            onLink = { other ->
                viewModel.linkTo(other)
                isEditing = false
            },
            onReset = {
                viewModel.reset()
                isEditing = false
            }
        )
    }
}

@Composable
private fun ProductHeader(product: Product, currency: String, onAddSize: () -> Unit) {
    val purchases = product.purchases.filter { it.currency == currency }
    AppCard {
        Box(
            Modifier
                .fillMaxWidth()
                .background(product.category.tint().copy(alpha = 0.1f), RoundedCornerShape(18.dp))
                .padding(vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) { ItemPicture(product, size = 168.dp, isPlain = true) }
        Spacer(Modifier.height(16.dp))
        Text(productTitle(product), style = MaterialTheme.typography.headlineSmall)
        SupportingText(
            listOfNotNull(product.category.displayName, product.kind?.displayName).distinct().joinToString(" · ")
        )
        Spacer(Modifier.height(16.dp))
        Row {
            SmallStat("Spent", MoneyUtils.formatCents(purchases.sumOf { it.totalCents }, currency), Modifier.weight(1f))
            val weight = purchases.sumOf { it.weight ?: 0.0 }
            val pieces = purchases.sumOf { it.pieces ?: 0.0 }
            SmallStat("Bought", if (weight > pieces) weightText(weight, purchases) else formatQuantity(pieces), Modifier.weight(1f))
        }
        purchases.lastOrNull { it.isReliable }?.let { last ->
            Spacer(Modifier.height(12.dp))
            val comparable = last.comparablePrice.takeIf { it.measure != last.price.measure && it.measure != PriceMeasure.PIECE }
            SupportingText(
                "Last price ${MoneyUtils.formatPrice(last.price, currency)}" +
                    comparable?.let { ", which is ${MoneyUtils.formatPrice(it, currency)}" }.orEmpty()
            )
        }
        if (product.needsSize) {
            TextButton(onClick = onAddSize, contentPadding = PaddingValues(0.dp)) {
                Text("Add the pack size to compare prices")
            }
        }
    }
}

@Composable
private fun PriceHistoryCard(store: String, points: List<PricePoint>, currency: String) {
    AppCard {
        SectionTitle("Price at $store")
        Spacer(Modifier.height(8.dp))
        val prices = points.map { it.price.cents }
        val isSteady = prices.max() - prices.min() <= 2L
        if (points.size < 2 || isSteady) {
            Text(MoneyUtils.formatPrice(points.last().price, currency), style = MaterialTheme.typography.titleLarge)
            SupportingText(
                if (points.size < 2) "Bought on one day so far. The history appears once you buy it again."
                else "The same price on ${points.size} days since ${day(points.first())}."
            )
            return@AppCard
        }
        var selectedIndex by rememberSaveable(points.size) { mutableIntStateOf(points.lastIndex) }
        val selected = points[selectedIndex.coerceIn(points.indices)]
        SupportingText(day(selected))
        Text(MoneyUtils.formatPrice(selected.price, currency), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        PriceChart(
            points = points,
            selectedIndex = selectedIndex,
            onSelect = { selectedIndex = it },
            description = "Price from ${MoneyUtils.formatPrice(points.first().price, currency)} on ${day(points.first())} " +
                "to ${MoneyUtils.formatPrice(points.last().price, currency)} on ${day(points.last())}"
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            ChartEnd(points.first(), currency, Alignment.Start)
            ChartEnd(points.last(), currency, Alignment.End)
        }
    }
}

@Composable
private fun ChartEnd(point: PricePoint, currency: String, alignment: Alignment.Horizontal) {
    Column(horizontalAlignment = alignment) {
        SupportingText(day(point))
        SupportingText(MoneyUtils.formatCents(point.price.cents, currency))
    }
}

/** A stepped line: a price holds until the day a different one was paid. */
@Composable
private fun PriceChart(points: List<PricePoint>, selectedIndex: Int, onSelect: (Int) -> Unit, description: String) {
    val line = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    val guide = MaterialTheme.colorScheme.outlineVariant
    val days = points.map { ChronoUnit.DAYS.between(points.first().date, it.date).toFloat() }
    val low = points.minOf { it.price.cents }.toFloat()
    val high = points.maxOf { it.price.cents }.toFloat()

    fun x(index: Int, width: Float, inset: Float) = inset + days[index] / days.last() * (width - 2 * inset)

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(120.dp)
            .semantics { contentDescription = description }
            .pointerInput(points) {
                detectTapGestures { tap ->
                    val inset = 8.dp.toPx()
                    onSelect(points.indices.minBy { abs(x(it, size.width.toFloat(), inset) - tap.x) })
                }
            }
    ) {
        val inset = 8.dp.toPx()
        fun y(index: Int) = inset + (high - points[index].price.cents) / (high - low) * (size.height - 2 * inset)
        val path = Path().apply {
            moveTo(x(0, size.width, inset), y(0))
            for (index in 1..points.lastIndex) {
                lineTo(x(index, size.width, inset), y(index - 1))
                lineTo(x(index, size.width, inset), y(index))
            }
        }
        val selectedX = x(selectedIndex, size.width, inset)
        drawLine(guide, Offset(selectedX, 0f), Offset(selectedX, size.height), strokeWidth = 1.dp.toPx())
        drawPath(path, line, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        points.indices.forEach { index ->
            val center = Offset(x(index, size.width, inset), y(index))
            drawCircle(surface, radius = 7.dp.toPx(), center = center)
            drawCircle(line, radius = if (index == selectedIndex) 6.dp.toPx() else 4.dp.toPx(), center = center)
        }
    }
}

@Composable
private fun PurchasesCard(product: Product, currency: String, onReceiptClick: (Long) -> Unit) {
    AppCard {
        SectionTitle("Purchases")
        Spacer(Modifier.height(6.dp))
        // The same thing is often scanned several times at the till; one visit is one row.
        product.purchases.groupBy { it.receiptId }.values.reversed().forEach { visit ->
            val first = visit.first()
            val amount = if (first.weight != null) weightText(visit.sumOf { it.weight ?: 0.0 }, visit)
            else "${formatQuantity(visit.sumOf { it.pieces ?: 0.0 })} x ${MoneyUtils.formatPrice(first.price, first.currency)}"
            ProductLine(
                title = first.date?.let { ReceiptDates.formatForDisplay(it.toString()) } ?: "No date",
                subtitle = "$amount · ${first.storeName}",
                value = MoneyUtils.formatCents(visit.sumOf { it.totalCents }, first.currency),
                onClick = { onReceiptClick(first.receiptId) },
                picture = { StoreBadge(first.storeName, size = 40.dp) }
            )
        }
    }
}

private fun day(point: PricePoint) = ReceiptDates.formatDayForList(point.date.toString())

private fun weightText(weight: Double, purchases: List<Purchase>): String {
    val unit = if (purchases.any { it.price.measure == PriceMeasure.POUND }) "lb" else "kg"
    return "${formatQuantity(weight)} $unit"
}
