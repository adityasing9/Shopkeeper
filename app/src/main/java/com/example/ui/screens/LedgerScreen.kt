package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Customer
import com.example.data.LedgerEntry
import com.example.data.LedgerEntryType
import com.example.data.PaymentMethod
import com.example.data.Sale
import com.example.data.UiState
import com.example.ui.components.PaymentBadge
import com.example.ui.components.formatMoney
import com.example.ui.components.formatSaleTimestamp
import com.example.ui.components.isSameDay
import com.example.ui.components.isWithinLastDays
import com.example.ui.theme.JetBrainsMonoFontFamily

private enum class SalesPeriodFilter(val label: String) {
    ALL("All Time"),
    TODAY("Today"),
    WEEK("Last 7 Days")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerScreen(
    currencySymbol: String,
    customersState: UiState<List<Customer>>,
    salesState: UiState<List<Sale>>,
    ledgerState: UiState<List<LedgerEntry>>,
    isSubmitting: Boolean,
    onAddCustomer: (name: String, phone: String, notes: String?, openingBalance: Double, onDone: () -> Unit) -> Unit,
    onUpdateCustomer: (customerId: String, name: String, phone: String, notes: String, onDone: () -> Unit) -> Unit,
    onDeleteCustomer: (Customer, () -> Unit) -> Unit,
    onRecordLedger: (Customer, LedgerEntryType, Double, String?, () -> Unit) -> Unit,
    onSaleClick: (Sale) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Customers, 1 = Sales History
    var showAddCustomerDialog by remember { mutableStateOf(false) }
    var activeCustomerId by remember { mutableStateOf<String?>(null) }

    var periodFilter by remember { mutableStateOf(SalesPeriodFilter.ALL) }
    var paymentFilter by remember { mutableStateOf<PaymentMethod?>(null) }

    val customers = (customersState as? UiState.Success)?.data.orEmpty()
    val sales = (salesState as? UiState.Success)?.data.orEmpty()
    val ledgerEntries = (ledgerState as? UiState.Success)?.data.orEmpty()

    val totalReceivable = remember(customers) { customers.sumOf { it.balanceDue } }
    val activeCustomer = remember(customers, activeCustomerId) {
        customers.firstOrNull { it.id == activeCustomerId }
    }

    val filteredSales = remember(sales, periodFilter, paymentFilter) {
        sales.filter { sale ->
            val matchPeriod = when (periodFilter) {
                SalesPeriodFilter.ALL -> true
                SalesPeriodFilter.TODAY -> isSameDay(sale.createdAt)
                SalesPeriodFilter.WEEK -> isWithinLastDays(sale.createdAt, 7)
            }
            val matchPayment = paymentFilter == null || sale.paymentMethodEnum() == paymentFilter
            matchPeriod && matchPayment
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = stringResource(R.string.ledger_title),
                    style = MaterialTheme.typography.headlineLarge
                )

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("ledger_customers_tab")
                    ) {
                        Text(stringResource(R.string.ledger_tab_customers))
                    }
                    SegmentedButton(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("ledger_sales_tab")
                    ) {
                        Text(stringResource(R.string.ledger_tab_sales))
                    }
                }
            }

            if (selectedTab == 0) {
                when (customersState) {
                    UiState.Loading -> {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp)
                        ) {
                            Text(
                                text = customersState.message,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    is UiState.Success -> {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.padding(18.dp)
                                    ) {
                                        Column {
                                            Text(
                                                text = stringResource(R.string.ledger_total_receivable),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                            )
                                            Text(
                                                text = formatMoney(totalReceivable, currencySymbol),
                                                style = MaterialTheme.typography.headlineLarge.copy(
                                                    fontFamily = JetBrainsMonoFontFamily
                                                ),
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                text = "${customers.size} saved",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (customers.isEmpty()) {
                                item {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(18.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = stringResource(R.string.ledger_no_customers),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(20.dp)
                                        )
                                    }
                                }
                            } else {
                                items(customers, key = { it.id }) { customer ->
                                    CustomerCard(
                                        customer = customer,
                                        currencySymbol = currencySymbol,
                                        onClick = { activeCustomerId = customer.id }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Sales History Tab
                Column(modifier = Modifier.fillMaxSize()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        items(SalesPeriodFilter.entries) { period ->
                            FilterChip(
                                selected = periodFilter == period,
                                onClick = { periodFilter = period },
                                label = { Text(period.label) }
                            )
                        }
                        items(PaymentMethod.entries) { method ->
                            FilterChip(
                                selected = paymentFilter == method,
                                onClick = {
                                    paymentFilter = if (paymentFilter == method) null else method
                                },
                                label = { Text(method.label) }
                            )
                        }
                    }

                    when (salesState) {
                        UiState.Loading -> {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                CircularProgressIndicator()
                            }
                        }
                        is UiState.Error -> {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp)
                            ) {
                                Text(
                                    text = salesState.message,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        is UiState.Success -> {
                            if (filteredSales.isEmpty()) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.ledger_no_sales),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                val filteredSum = filteredSales.sumOf { it.totalAmount }
                                LazyColumn(
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    item {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                            ) {
                                                Text(
                                                    text = "${filteredSales.size} receipt${if (filteredSales.size == 1) "" else "s"}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                Text(
                                                    text = formatMoney(filteredSum, currencySymbol),
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontFamily = JetBrainsMonoFontFamily
                                                    ),
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }

                                    items(filteredSales, key = { it.id }) { sale ->
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onSaleClick(sale) }
                                                .testTag("history_sale_${sale.id}")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(14.dp)
                                            ) {
                                                Column(
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Text(
                                                            text = sale.receiptNumber,
                                                            style = MaterialTheme.typography.titleSmall.copy(
                                                                fontFamily = JetBrainsMonoFontFamily
                                                            )
                                                        )
                                                        PaymentBadge(method = sale.paymentMethodEnum())
                                                    }
                                                    Text(
                                                        text = buildString {
                                                            append("${sale.itemCount} items")
                                                            if (!sale.customerName.isNullOrBlank()) {
                                                                append(" • ${sale.customerName}")
                                                            }
                                                            append(" • ${formatSaleTimestamp(sale.createdAt)}")
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = formatMoney(sale.totalAmount, currencySymbol),
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontFamily = JetBrainsMonoFontFamily
                                                    ),
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                    item { Spacer(modifier = Modifier.height(16.dp)) }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedTab == 0) {
            ExtendedFloatingActionButton(
                onClick = { showAddCustomerDialog = true },
                icon = { Icon(Icons.Rounded.PersonAdd, contentDescription = null) },
                text = { Text(stringResource(R.string.ledger_add_customer)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("add_customer_fab")
            )
        }
    }

    if (showAddCustomerDialog) {
        CustomerFormDialog(
            initialCustomer = null,
            currencySymbol = currencySymbol,
            isSubmitting = isSubmitting,
            onDismiss = { showAddCustomerDialog = false },
            onSave = { name, phone, notes, openingBalance ->
                onAddCustomer(name, phone, notes, openingBalance) {
                    showAddCustomerDialog = false
                }
            }
        )
    }

    if (activeCustomer != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val customerEntries = remember(ledgerEntries, activeCustomer.id) {
            ledgerEntries.filter { it.customerId == activeCustomer.id }
        }
        ModalBottomSheet(
            onDismissRequest = { activeCustomerId = null },
            sheetState = sheetState
        ) {
            CustomerDetailSheetContent(
                customer = activeCustomer,
                entries = customerEntries,
                currencySymbol = currencySymbol,
                isSubmitting = isSubmitting,
                onRecordLedger = { type, amount, note, onDone ->
                    onRecordLedger(activeCustomer, type, amount, note, onDone)
                },
                onUpdateCustomer = { name, phone, notes, onDone ->
                    onUpdateCustomer(activeCustomer.id, name, phone, notes, onDone)
                },
                onDeleteCustomer = {
                    onDeleteCustomer(activeCustomer) {
                        activeCustomerId = null
                    }
                }
            )
        }
    }
}

@Composable
private fun CustomerCard(
    customer: Customer,
    currencySymbol: String,
    onClick: () -> Unit
) {
    val initials = customer.name
        .trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifBlank { "?" }

    val hasBalance = customer.balanceDue > 0.0
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("customer_card_${customer.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (hasBalance) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.primaryContainer
                    )
            ) {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (hasBalance) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = customer.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = customer.phone.ifBlank { "No phone number" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatMoney(customer.balanceDue, currencySymbol),
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = if (hasBalance) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (hasBalance) "Due" else "Settled",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CustomerDetailSheetContent(
    customer: Customer,
    entries: List<LedgerEntry>,
    currencySymbol: String,
    isSubmitting: Boolean,
    onRecordLedger: (LedgerEntryType, Double, String?, () -> Unit) -> Unit,
    onUpdateCustomer: (String, String, String, () -> Unit) -> Unit,
    onDeleteCustomer: () -> Unit
) {
    var pendingEntryType by remember { mutableStateOf<LedgerEntryType?>(null) }
    var amountText by remember { mutableStateOf("") }
    var entryNote by remember { mutableStateOf("") }
    var showEditDialog by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = customer.name, style = MaterialTheme.typography.headlineMedium)
                if (customer.phone.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Phone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = customer.phone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            TextButton(onClick = { showEditDialog = true }) {
                Text("Edit")
            }
        }

        if (!customer.notes.isNullOrBlank()) {
            Text(
                text = customer.notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Balance banner
        Surface(
            color = if (customer.balanceDue > 0.0) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Current Credit Balance",
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    text = formatMoney(customer.balanceDue, currencySymbol),
                    style = MaterialTheme.typography.headlineLarge.copy(fontFamily = JetBrainsMonoFontFamily)
                )
            }
        }

        // Payment / Charge Action Buttons
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    pendingEntryType = LedgerEntryType.PAYMENT
                    amountText = if (customer.balanceDue > 0.0) customer.balanceDue.toString() else ""
                    entryNote = ""
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("record_payment_button")
            ) {
                Text(stringResource(R.string.ledger_record_payment))
            }
            FilledTonalButton(
                onClick = {
                    pendingEntryType = LedgerEntryType.CHARGE
                    amountText = ""
                    entryNote = ""
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("add_charge_button")
            ) {
                Text(stringResource(R.string.ledger_add_charge))
            }
        }

        // Inline Ledger Entry Form
        if (pendingEntryType != null) {
            val type = pendingEntryType!!
            val parsedAmount = amountText.toDoubleOrNull()
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(
                        text = type.label,
                        style = MaterialTheme.typography.titleMedium
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { if (it.length <= 12) amountText = it },
                        label = { Text("Amount ($currencySymbol) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ledger_amount_input")
                    )
                    OutlinedTextField(
                        value = entryNote,
                        onValueChange = { if (it.length <= 200) entryNote = it },
                        label = { Text("Note (Optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ledger_note_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (parsedAmount != null && parsedAmount > 0.0) {
                                    onRecordLedger(type, parsedAmount, entryNote) {
                                        pendingEntryType = null
                                        amountText = ""
                                        entryNote = ""
                                    }
                                }
                            },
                            enabled = !isSubmitting && parsedAmount != null && parsedAmount > 0.0,
                            modifier = Modifier.testTag("confirm_ledger_entry_button")
                        ) {
                            Text(stringResource(R.string.save))
                        }
                        TextButton(onClick = { pendingEntryType = null }) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(text = "Tab History", style = MaterialTheme.typography.titleMedium)

        if (entries.isEmpty()) {
            Text(
                text = "No payments or credit charges logged yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            entries.take(15).forEach { entry ->
                val isPayment = entry.entryTypeEnum() == LedgerEntryType.PAYMENT
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isPayment) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.secondaryContainer
                                )
                        ) {
                            Icon(
                                imageVector = if (isPayment) Icons.Rounded.ArrowDownward
                                else Icons.Rounded.ArrowUpward,
                                contentDescription = entry.entryTypeEnum().label,
                                tint = if (isPayment) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column {
                            Text(
                                text = entry.note?.takeIf { it.isNotBlank() } ?: entry.entryTypeEnum().label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatSaleTimestamp(entry.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = (if (isPayment) "-" else "+") + formatMoney(entry.amount, currencySymbol),
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = if (isPayment) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        if (!confirmDelete) {
            OutlinedButton(
                onClick = { confirmDelete = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("delete_customer_button")
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Remove Customer")
            }
        } else {
            Button(
                onClick = onDeleteCustomer,
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("confirm_delete_customer_button")
            ) {
                Text("Confirm Delete Customer")
            }
        }
    }

    if (showEditDialog) {
        CustomerFormDialog(
            initialCustomer = customer,
            currencySymbol = currencySymbol,
            isSubmitting = isSubmitting,
            onDismiss = { showEditDialog = false },
            onSave = { name, phone, notes, _ ->
                onUpdateCustomer(name, phone, notes ?: "") {
                    showEditDialog = false
                }
            }
        )
    }
}

@Composable
fun CustomerFormDialog(
    initialCustomer: Customer?,
    currencySymbol: String,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String, notes: String?, openingBalance: Double) -> Unit
) {
    var name by remember(initialCustomer) { mutableStateOf(initialCustomer?.name ?: "") }
    var phone by remember(initialCustomer) { mutableStateOf(initialCustomer?.phone ?: "") }
    var notes by remember(initialCustomer) { mutableStateOf(initialCustomer?.notes ?: "") }
    var openingBalanceText by remember(initialCustomer) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialCustomer == null) stringResource(R.string.ledger_add_customer) else "Edit Customer",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    label = { Text("Customer Name *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { if (it.length <= 25) phone = it },
                    label = { Text("Phone Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_phone_input")
                )
                if (initialCustomer == null) {
                    OutlinedTextField(
                        value = openingBalanceText,
                        onValueChange = { if (it.length <= 12) openingBalanceText = it },
                        label = { Text("Opening Credit Due ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_opening_balance_input")
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= 250) notes = it },
                    label = { Text("Notes (Optional)") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_notes_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val balance = openingBalanceText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    onSave(name, phone, notes, balance)
                },
                enabled = !isSubmitting && name.isNotBlank(),
                modifier = Modifier.testTag("save_customer_button")
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
