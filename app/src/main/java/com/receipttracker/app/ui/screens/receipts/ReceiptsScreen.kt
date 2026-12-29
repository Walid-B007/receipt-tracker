package com.receipttracker.app.ui.screens.receipts

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.receipttracker.app.R
import com.receipttracker.app.data.local.ExtractionMode
import com.receipttracker.app.data.local.ReceiptWithItems
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.Product
import com.receipttracker.app.data.model.ReceiptDates
import com.receipttracker.app.ui.components.AppCard
import com.receipttracker.app.ui.components.AppScaffold
import com.receipttracker.app.ui.components.EmptyState
import com.receipttracker.app.ui.components.HeroCard
import com.receipttracker.app.ui.components.ItemPicture
import com.receipttracker.app.ui.components.Notice
import com.receipttracker.app.ui.components.NoticeKind
import com.receipttracker.app.ui.components.Scene
import com.receipttracker.app.ui.components.SearchField
import com.receipttracker.app.ui.components.StoreTile
import com.receipttracker.app.ui.components.SupportingText
import com.receipttracker.app.ui.components.picture
import com.receipttracker.app.ui.theme.appColors
import com.receipttracker.app.ui.theme.tabular
import kotlinx.coroutines.launch

@Composable
fun ReceiptsScreen(
    viewModel: ReceiptsViewModel,
    onReceiptClick: (Long) -> Unit,
    onNewScanReady: (List<String>) -> Unit,
    onManualEntryClick: () -> Unit,
    onOpenSettingsClick: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var isPreparingScan by remember { mutableStateOf(false) }

    val scannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pageUris = scanResult?.pages?.map { it.imageUri }.orEmpty()
            if (pageUris.isNotEmpty()) {
                isPreparingScan = true
                scope.launch {
                    val savedPaths = viewModel.saveScannedUris(pageUris)
                    isPreparingScan = false
                    if (savedPaths.isNotEmpty()) {
                        onNewScanReady(savedPaths)
                    } else {
                        snackbarHostState.showSnackbar("Could not save scanned receipt images.")
                    }
                }
            }
        }
    }

    fun launchDocumentScanner() {
        val activity = context as? Activity
        if (activity == null) {
            scope.launch { snackbarHostState.showSnackbar("Unable to start scanner from this context.") }
            return
        }
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(5)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        val scanner = GmsDocumentScanning.getClient(options)
        scanner.getStartScanIntent(activity)
            .addOnSuccessListener { intentSender ->
                scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener { error ->
                scope.launch {
                    snackbarHostState.showSnackbar(
                        "Document scanner unavailable: ${error.localizedMessage ?: "Requires Google Play services"}"
                    )
                }
            }
    }

    val hasContent = uiState.sections.isNotEmpty() || uiState.isSearchResult || query.isNotEmpty()

    AppScaffold(
        title = "Receipts",
        actions = {
            TextButton(onClick = onManualEntryClick) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add manually")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            // The empty state has its own scan button; two of the same would compete.
            if (hasContent) {
                ExtendedFloatingActionButton(
                    onClick = { if (!isPreparingScan) launchDocumentScanner() },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { ScanIcon(isPreparingScan) },
                    text = { Text(if (isPreparingScan) "Preparing..." else "Scan receipt") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (hasContent) {
                SearchField(
                    query = query,
                    onQueryChange = viewModel::onQueryChange,
                    placeholder = "Search stores, items or categories",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            when {
                uiState.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                uiState.sections.isEmpty() && uiState.isSearchResult -> EmptyState(
                    picture = R.drawable.scene_nothing_found,
                    title = "Nothing found for \"${query.trim()}\"",
                    body = "Search looks at stores, items, categories, addresses and notes."
                )
                uiState.sections.isEmpty() -> EmptyState(
                    picture = R.drawable.scene_receipts,
                    title = "Your receipts will live here",
                    body = "Scan a grocery receipt and the app reads the store, items and prices for you."
                ) {
                    if (!uiState.isExtractionReady) {
                        SetupNotice(uiState.extractionMode, onOpenSettingsClick)
                        Spacer(Modifier.height(16.dp))
                    }
                    Button(onClick = { if (!isPreparingScan) launchDocumentScanner() }) {
                        ScanIcon(isPreparingScan)
                        Spacer(Modifier.width(8.dp))
                        Text(if (isPreparingScan) "Preparing..." else "Scan receipt")
                    }
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!uiState.isExtractionReady && !uiState.isSearchResult) {
                        item(key = "setup") { SetupNotice(uiState.extractionMode, onOpenSettingsClick) }
                    }
                    uiState.sections.forEachIndexed { index, section ->
                        // The latest month gets the highlighted card. Among search results no month is special.
                        if (index == 0 && !uiState.isSearchResult) item(key = "hero") { MonthHero(section) }
                        else item(key = "header-${section.key}", contentType = "header") { MonthHeader(section) }
                        items(section.receipts, key = { it.receipt.id }, contentType = { "receipt" }) { entry ->
                            ReceiptCard(
                                entry = entry,
                                labels = uiState.labels[entry.receipt.id],
                                onClick = { onReceiptClick(entry.receipt.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanIcon(isPreparing: Boolean) {
    if (isPreparing) {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary
        )
    } else {
        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SetupNotice(mode: ExtractionMode, onOpenSettings: () -> Unit) {
    val (title, body) = when (mode) {
        ExtractionMode.ON_DEVICE -> "Scanning needs an AI model" to
            "Download one in Settings to read receipts offline."
        ExtractionMode.CLOUD_GEMINI -> "Scanning needs an API key" to
            "Add your Gemini API key in Settings."
    }
    Notice(kind = NoticeKind.WARNING, title = title, body = body) {
        TextButton(onClick = onOpenSettings) {
            Text("Open Settings", color = MaterialTheme.appColors.warning)
        }
    }
}

@Composable
private fun MonthHero(section: ReceiptMonthSection) {
    HeroCard(contentPadding = PaddingValues(start = 22.dp, end = 10.dp, top = 14.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                Text(section.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                section.totals.forEach { (currency, cents) ->
                    BasicText(
                        text = MoneyUtils.formatCents(cents, currency),
                        style = MaterialTheme.typography.displaySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 36.sp)
                    )
                }
                Spacer(Modifier.height(2.dp))
                // An empty receipt, still to be filled in, is not a purchase.
                val count = section.receipts.count { it.receipt.totalCents != 0L || it.items.isNotEmpty() }
                SupportingText(if (count == 1) "1 receipt" else "$count receipts")
            }
            Scene(R.drawable.scene_receipts, size = 124.dp)
        }
    }
}

@Composable
private fun MonthHeader(section: ReceiptMonthSection) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 10.dp)
            .semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(section.title, style = MaterialTheme.typography.titleMedium)
        Text(
            text = section.totals.joinToString("  +  ") { (currency, cents) -> MoneyUtils.formatCents(cents, currency) },
            style = MaterialTheme.typography.titleSmall.tabular,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ReceiptCard(entry: ReceiptWithItems, labels: ReceiptLabels?, onClick: () -> Unit) {
    val receipt = entry.receipt
    // As in the insights: one name per store, however the receipt spells it.
    val storeName = (labels?.storeName ?: receipt.storeName).ifBlank { "Untitled Store" }
    AppCard(contentPadding = PaddingValues(12.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StoreTile(storeName, size = 54.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = storeName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val itemCount = when (val count = entry.items.size) {
                    0 -> "No items"
                    1 -> "1 item"
                    else -> "$count items"
                }
                SupportingText("${ReceiptDates.formatDayForList(receipt.purchaseDate)} · $itemCount")
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = MoneyUtils.formatCents(receipt.totalCents, receipt.currency),
                style = MaterialTheme.typography.titleMedium.tabular,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
        // Several items can share a picture, which then says nothing new.
        val pictures = remember(labels) { labels?.products.orEmpty().distinctBy { it.picture } }
        if (pictures.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            PictureRow(pictures, itemCount = entry.items.size)
        }
    }
}

/** One line with as many pictures as fit, and how many items are not in it. */
@Composable
private fun PictureRow(products: List<Product>, itemCount: Int) {
    val size = 42.dp
    val gap = 7.dp
    BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        val places = ((maxWidth + gap) / (size + gap)).toInt().coerceAtLeast(1)
        val shown = if (itemCount <= places && products.size == itemCount) products else products.take(places - 1)
        Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
            shown.forEach { ItemPicture(it, size = size) }
            if (itemCount > shown.size) {
                Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                    Text(
                        "+${itemCount - shown.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
