package com.receipttracker.app.ui.screens.review

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.ReceiptDates
import com.receipttracker.app.data.model.ReconciliationReport
import com.receipttracker.app.ui.components.AppCard
import com.receipttracker.app.ui.components.AppScaffold
import com.receipttracker.app.ui.components.PictureTile
import com.receipttracker.app.ui.components.pictureOf
import com.receipttracker.app.data.model.ProductKind
import com.receipttracker.app.ui.components.KeepScreenOn
import com.receipttracker.app.ui.components.Notice
import com.receipttracker.app.ui.components.NoticeKind
import com.receipttracker.app.ui.components.ReceiptImageStrip
import com.receipttracker.app.ui.components.SectionTitle
import com.receipttracker.app.ui.components.SupportingText
import com.receipttracker.app.ui.components.ZoomableImageDialog
import com.receipttracker.app.ui.theme.appColors
import com.receipttracker.app.ui.theme.tabular
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

private const val NEW_ITEM = "new"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewReceiptScreen(
    viewModel: ReviewReceiptViewModel,
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    onOpenSettings: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val form = state.form
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var zoomedImagePath by rememberSaveable { mutableStateOf<String?>(null) }
    var editingItemId by rememberSaveable { mutableStateOf<String?>(null) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }
    var showRescanConfirm by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.savedReceiptId) { state.savedReceiptId?.let(onSaved) }

    KeepScreenOn(state.isExtracting)

    // Otherwise the last text field takes focus back, and the keyboard with it, when these close.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(editingItemId, showDatePicker) {
        if (editingItemId != null || showDatePicker) focusManager.clearFocus()
    }

    val leave = {
        viewModel.discard()
        onBack()
    }
    val requestLeave = { if (state.hasUnsavedChanges) showDiscardConfirm = true else leave() }
    BackHandler(onBack = requestLeave)

    AppScaffold(
        title = if (state.isNewReceipt) "New receipt" else "Edit receipt",
        onBack = requestLeave,
        actions = {
            if (state.imagePaths.isNotEmpty() && !state.isExtracting) {
                IconButton(
                    onClick = { if (form.isBlank) viewModel.retryExtraction() else showRescanConfirm = true }
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Read the scan again")
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (!state.isExtracting && !state.isLoadingExisting) {
                SaveBar(
                    form = form,
                    isSaving = state.isSaving,
                    error = state.saveError,
                    onSave = viewModel::saveReceipt,
                    modifier = Modifier.imePadding()
                )
            }
        }
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        when {
            state.isLoadingExisting -> Box(contentModifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.isExtracting -> ExtractionProgress(
                imagePaths = state.imagePaths,
                status = state.extractionStatusText,
                onImageClick = { zoomedImagePath = it },
                onCancel = viewModel::cancelExtraction,
                modifier = contentModifier
            )
            else -> LazyColumn(
                modifier = contentModifier,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                state.extractionError?.let { message ->
                    item(key = "extraction-error") {
                        Notice(NoticeKind.ERROR, "The receipt could not be read", body = message) {
                            val color = MaterialTheme.colorScheme.onErrorContainer
                            if (state.extractionNeedsSetup) {
                                TextButton(onClick = onOpenSettings) { Text("Open Settings", color = color) }
                            }
                            TextButton(onClick = viewModel::retryExtraction) { Text("Retry", color = color) }
                            TextButton(onClick = viewModel::dismissExtractionError) { Text("Dismiss", color = color) }
                        }
                    }
                }
                noticeItems(state.extractionNotices)
                if (state.imagePaths.isNotEmpty()) {
                    item(key = "images") {
                        ReceiptImageStrip(
                            imagePaths = state.imagePaths,
                            onImageClick = { zoomedImagePath = it },
                            contentPadding = PaddingValues(0.dp)
                        )
                    }
                }
                item(key = "store") {
                    StoreCard(form, viewModel, onPickDate = { showDatePicker = true })
                }
                item(key = "items") {
                    ItemsCard(form, onEdit = { editingItemId = it }, onAdd = { editingItemId = NEW_ITEM })
                }
                item(key = "totals") { TotalsCard(form, viewModel) }
                item(key = "extras") {
                    AppCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = form.storeAddress,
                            onValueChange = viewModel::updateStoreAddress,
                            label = { Text("Store address (optional)") },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = form.notes,
                            onValueChange = viewModel::updateNotes,
                            label = { Text("Notes (optional)") },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    zoomedImagePath?.let { path ->
        ZoomableImageDialog(imagePath = path, onDismiss = { zoomedImagePath = null })
    }

    editingItemId?.let { id ->
        val index = form.items.indexOfFirst { it.localId == id }
        val existing = form.items.getOrNull(index)
        if (existing == null && id != NEW_ITEM) return@let
        LineItemEditorSheet(
            existing = existing,
            currency = form.currency,
            onDismiss = { editingItemId = null },
            onSave = {
                viewModel.addOrUpdateItem(it)
                editingItemId = null
            },
            onDelete = {
                editingItemId = null
                if (existing != null) {
                    viewModel.removeItem(existing.localId)
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = "Removed ${existing.name.ifBlank { "item" }}",
                            actionLabel = "Undo"
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.restoreItem(existing, index)
                    }
                }
            }
        )
    }

    if (showDatePicker) {
        PurchaseDateDialog(
            initial = ReceiptDates.parseIso(form.purchaseDate),
            onPick = viewModel::updatePurchaseDate,
            onDismiss = { showDatePicker = false }
        )
    }

    if (showDiscardConfirm) {
        ConfirmDialog(
            title = if (state.isNewReceipt) "Discard this receipt?" else "Discard your changes?",
            text = if (state.isNewReceipt && state.imagePaths.isNotEmpty()) {
                "The scanned images and everything entered here will be deleted."
            } else {
                "What you entered here has not been saved."
            },
            confirmLabel = "Discard",
            dismissLabel = "Keep editing",
            onConfirm = {
                showDiscardConfirm = false
                leave()
            },
            onDismiss = { showDiscardConfirm = false }
        )
    }

    if (showRescanConfirm) {
        ConfirmDialog(
            title = "Read the scan again?",
            text = "This replaces the store, items and totals below, including your corrections.",
            confirmLabel = "Read again",
            dismissLabel = "Cancel",
            onConfirm = {
                showRescanConfirm = false
                viewModel.retryExtraction()
            },
            onDismiss = { showRescanConfirm = false }
        )
    }
}

private fun LazyListScope.noticeItems(notices: List<String>) {
    itemsIndexed(notices, key = { index, _ -> "notice-$index" }) { _, text -> Notice(NoticeKind.WARNING, text) }
}

@Composable
private fun ExtractionProgress(
    imagePaths: List<String>,
    status: String,
    onImageClick: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        ReceiptImageStrip(imagePaths, onImageClick, horizontalAlignment = Alignment.CenterHorizontally)
        Spacer(Modifier.height(32.dp))
        LinearProgressIndicator(Modifier.width(200.dp))
        Spacer(Modifier.height(20.dp))
        Text(
            text = status,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        Spacer(Modifier.height(4.dp))
        SupportingText("You can check and correct everything afterwards.")
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = onCancel) { Text("Stop and enter manually") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StoreCard(form: ReceiptForm, viewModel: ReviewReceiptViewModel, onPickDate: () -> Unit) {
    AppCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = form.storeName,
            onValueChange = viewModel::updateStoreName,
            label = { Text("Store") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val dateInteraction = remember { MutableInteractionSource() }
            LaunchedEffect(dateInteraction) {
                dateInteraction.interactions.collect { if (it is PressInteraction.Release) onPickDate() }
            }
            OutlinedTextField(
                value = ReceiptDates.formatForDisplay(form.purchaseDate),
                onValueChange = {},
                readOnly = true,
                label = { Text("Date") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = onPickDate) {
                        Icon(Icons.Outlined.CalendarToday, contentDescription = "Pick date")
                    }
                },
                interactionSource = dateInteraction,
                modifier = Modifier.weight(1.5f)
            )
            CurrencyField(form.currency, viewModel::updateCurrency, Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrencyField(currency: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = currency,
            onValueChange = {},
            readOnly = true,
            label = { Text("Currency") },
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf(currency) + MoneyUtils.commonCurrencies).distinct().forEach { code ->
                DropdownMenuItem(
                    text = { Text(code) },
                    onClick = {
                        onSelect(code)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun ItemsCard(form: ReceiptForm, onEdit: (String) -> Unit, onAdd: () -> Unit) {
    AppCard(contentPadding = PaddingValues(vertical = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionTitle(
                text = if (form.items.isEmpty()) "Items" else "Items (${form.items.size})",
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onAdd) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add item")
            }
        }
        if (form.items.isEmpty()) {
            SupportingText(
                "Items are optional, but they show you where the money goes.",
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            )
        }
        form.items.forEachIndexed { index, item ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 64.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }
            EditableItemRow(item, form.currency, onClick = { onEdit(item.localId) })
        }
    }
}

/** By name, as the item is not part of a saved receipt yet. */
private fun pictureOf(item: EditableLineItem): Int =
    pictureOf(item.name, ProductKind.classify(item.name, listOf(item.category)).kind?.takeIf { it.category == item.category }, item.category)

@Composable
private fun EditableItemRow(item: EditableLineItem, currency: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Edit item", onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PictureTile(remember(item.name, item.category) { pictureOf(item) }, item.category)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.name.ifBlank { item.rawText.ifBlank { "Unnamed item" } },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val quantity = "${item.quantityText.ifBlank { "1" }} ${item.unit.ifBlank { "pcs" }}"
                .takeUnless { it == "1 pcs" }
            SupportingText(listOfNotNull(item.category.displayName, quantity).joinToString(" · "))
            // The model can misread abbreviations, so the original stays in sight while reviewing.
            if (item.rawText.isNotBlank() && !item.rawText.equals(item.name, ignoreCase = true)) {
                SupportingText("Printed: ${item.rawText}")
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = MoneyUtils.formatCents(item.totalPriceCents(), currency),
            style = MaterialTheme.typography.bodyLarge.tabular
        )
    }
}

@Composable
private fun TotalsCard(form: ReceiptForm, viewModel: ReviewReceiptViewModel) {
    val report = form.reconciliation
    AppCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Totals")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AmountField("Discounts", form.discountsText, viewModel::updateDiscountsText, Modifier.weight(1f))
            AmountField("Tax", form.taxText, viewModel::updateTaxText, Modifier.weight(1f))
        }
        AmountField(
            label = "Total",
            value = form.totalText,
            onValueChange = viewModel::updateTotalText,
            placeholder = MoneyUtils.centsToPlainString(report.expectedTotalCents.coerceAtLeast(0L)),
            supportingText = if (form.totalText.isBlank() && form.items.isNotEmpty()) {
                "Leave empty to use the sum of the items."
            } else {
                null
            }
        )
        if (form.items.isNotEmpty() && form.totalText.isNotBlank()) BalanceNotice(report, form.currency, viewModel::useCalculatedTotal)
    }
}

@Composable
private fun BalanceNotice(report: ReconciliationReport, currency: String, onUseCalculatedTotal: () -> Unit) {
    if (report.isBalanced) {
        Notice(
            kind = NoticeKind.SUCCESS,
            title = if (report.isTaxIncluded) "Items match the total, tax included" else "Items match the total"
        )
        return
    }
    val calculated = MoneyUtils.formatCents(report.expectedTotalCents, currency)
    Notice(
        kind = NoticeKind.WARNING,
        title = "Items add up to $calculated",
        body = report.warnings.first(),
        actions = if (report.expectedTotalCents < 0L) null else {
            {
                TextButton(onClick = onUseCalculatedTotal) {
                    Text("Use $calculated as total", color = MaterialTheme.appColors.warning)
                }
            }
        }
    )
}

@Composable
internal fun AmountField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "0.00",
    supportingText: String? = null,
    imeAction: ImeAction = ImeAction.Next
) {
    val isValid = MoneyUtils.isAcceptableAmount(value)
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        isError = !isValid,
        supportingText = when {
            !isValid -> { { Text("Not a valid amount") } }
            supportingText != null -> { { Text(supportingText) } }
            else -> null
        },
        textStyle = MaterialTheme.typography.bodyLarge.tabular,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun SaveBar(
    form: ReceiptForm,
    isSaving: Boolean,
    error: String?,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val report = form.reconciliation
    Surface(color = MaterialTheme.appColors.card) {
        Column(
            modifier = modifier
                .navigationBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Next to the button, because the form above may be scrolled anywhere.
            error?.let { Notice(NoticeKind.ERROR, it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val isOff = form.items.isNotEmpty() && !report.isBalanced
                    Text(
                        text = if (isOff) "Off by ${MoneyUtils.formatCents(abs(report.deltaCents), form.currency)}" else "Total",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isOff) MaterialTheme.appColors.warning else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = MoneyUtils.formatCents(report.receiptTotalCents, form.currency),
                        style = MaterialTheme.typography.titleLarge.tabular
                    )
                }
                Button(
                    onClick = onSave,
                    enabled = !isSaving,
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp)
                ) {
                    Text(if (isSaving) "Saving..." else "Save receipt")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PurchaseDateDialog(initial: LocalDate?, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    // The picker works in UTC midnights, whatever the phone's time zone is.
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedDateMillis?.let {
                        onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    onDismiss()
                }
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) {
        DatePicker(state = pickerState)
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissLabel) } }
    )
}
