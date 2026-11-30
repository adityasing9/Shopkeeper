package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BarcodeCodeParser
import com.example.data.Product
import com.example.data.ProductCategory
import com.example.data.ScannedProductPayload
import com.example.data.UiState
import com.example.ui.components.SingleCodeScannerDialog
import com.example.ui.components.categoryIcon
import com.example.ui.components.formatMoney
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
    currencySymbol: String,
    productsState: UiState<List<Product>>,
    isSubmitting: Boolean,
    onAddProduct: (
        name: String,
        sku: String,
        category: ProductCategory,
        unit: String,
        sellingPrice: Double,
        costPrice: Double,
        stockQty: Long,
        lowStockThreshold: Long,
        onDone: () -> Unit
    ) -> Unit,
    onUpdateProduct: (
        productId: String,
        name: String,
        sku: String,
        category: ProductCategory,
        unit: String,
        sellingPrice: Double,
        costPrice: Double,
        stockQty: Long,
        lowStockThreshold: Long,
        onDone: () -> Unit
    ) -> Unit,
    onAdjustStock: (Product, Long) -> Unit,
    onDeleteProduct: (Product, () -> Unit) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<ProductCategory?>(null) }
    var lowStockOnly by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showScannerForAdd by remember { mutableStateOf(false) }
    var scanPrefill by remember { mutableStateOf<ScannedProductPayload?>(null) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }

    val products = (productsState as? UiState.Success)?.data.orEmpty()
    val totalRetailValue = remember(products) { products.sumOf { it.sellingPrice * it.stockQty } }
    val lowStockCount = remember(products) { products.count { it.hasLowStock() } }

    val filteredProducts = remember(products, searchQuery, selectedCategory, lowStockOnly) {
        val q = searchQuery.trim().lowercase()
        products.filter { p ->
            val matchCat = selectedCategory == null || p.categoryEnum() == selectedCategory
            val matchLow = !lowStockOnly || p.hasLowStock()
            val matchQuery = q.isEmpty() || p.name.lowercase().contains(q) || p.sku.lowercase().contains(q)
            matchCat && matchLow && matchQuery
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
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.stock_title),
                        style = MaterialTheme.typography.headlineLarge
                    )
                    IconButton(
                        onClick = { showScannerForAdd = true },
                        modifier = Modifier.testTag("stock_scan_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = stringResource(R.string.stock_scan_product)
                        )
                    }
                }

                // Inventory Summary Strip
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StockKpiCard(
                        label = stringResource(R.string.stock_total_skus),
                        value = products.size.toString(),
                        highlight = false,
                        modifier = Modifier.weight(0.8f)
                    )
                    StockKpiCard(
                        label = stringResource(R.string.stock_total_value),
                        value = formatMoney(totalRetailValue, currencySymbol),
                        highlight = false,
                        modifier = Modifier.weight(1.4f)
                    )
                    StockKpiCard(
                        label = stringResource(R.string.stock_low_count),
                        value = lowStockCount.toString(),
                        highlight = lowStockCount > 0,
                        modifier = Modifier.weight(0.8f)
                    )
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.pos_search_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stock_search_input")
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = lowStockOnly,
                            onClick = { lowStockOnly = !lowStockOnly },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(stringResource(R.string.stock_low_only)) },
                            modifier = Modifier.testTag("low_stock_filter_chip")
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("All") }
                        )
                    }
                    items(ProductCategory.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = {
                                selectedCategory = if (selectedCategory == cat) null else cat
                            },
                            label = { Text(cat.label) }
                        )
                    }
                }
            }

            when (productsState) {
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
                            text = productsState.message,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                is UiState.Success -> {
                    if (products.isEmpty()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.img_empty_shelf),
                                contentDescription = "Empty shop shelves",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 220.dp, height = 160.dp)
                                    .clip(RoundedCornerShape(20.dp))
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.stock_empty_title),
                                style = MaterialTheme.typography.headlineSmall,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.stock_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else if (filteredProducts.isEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp)
                        ) {
                            Text(
                                text = "No products match your filter.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 92.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredProducts, key = { it.id }) { product ->
                                ProductStockCard(
                                    product = product,
                                    currencySymbol = currencySymbol,
                                    onClick = { editingProduct = product },
                                    onDecrement = { onAdjustStock(product, -1L) },
                                    onIncrement = { onAdjustStock(product, 1L) }
                                )
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showAddSheet = true },
            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
            text = { Text(stringResource(R.string.stock_add_product)) },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_product_fab")
        )
    }

    if (showScannerForAdd) {
        SingleCodeScannerDialog(
            title = stringResource(R.string.stock_scan_product),
            subtitle = "Scan a barcode or QR label to add or update a product.",
            onDismiss = { showScannerForAdd = false },
            onCodeCaptured = { payload ->
                showScannerForAdd = false
                val existing = BarcodeCodeParser.findProductByCode(products, payload.rawValue)
                if (existing != null) {
                    editingProduct = existing
                } else {
                    scanPrefill = payload
                    showAddSheet = true
                }
            }
        )
    }

    if (showAddSheet || editingProduct != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val currentEdit = editingProduct
        ModalBottomSheet(
            onDismissRequest = {
                showAddSheet = false
                scanPrefill = null
                editingProduct = null
            },
            sheetState = sheetState
        ) {
            ProductFormSheetContent(
                initialProduct = currentEdit,
                initialPayload = if (currentEdit == null) scanPrefill else null,
                currencySymbol = currencySymbol,
                isSubmitting = isSubmitting,
                onSave = { name, sku, category, unit, sell, cost, qty, threshold ->
                    if (currentEdit == null) {
                        onAddProduct(name, sku, category, unit, sell, cost, qty, threshold) {
                            showAddSheet = false
                            scanPrefill = null
                        }
                    } else {
                        onUpdateProduct(currentEdit.id, name, sku, category, unit, sell, cost, qty, threshold) {
                            editingProduct = null
                        }
                    }
                },
                onDelete = currentEdit?.let { prod ->
                    {
                        onDeleteProduct(prod) {
                            editingProduct = null
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun StockKpiCard(
    label: String,
    value: String,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (highlight) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (highlight) MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (highlight) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                color = if (highlight) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ProductStockCard(
    product: Product,
    currencySymbol: String,
    onClick: () -> Unit,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    val stockBg = when {
        product.outOfStock() -> MaterialTheme.colorScheme.errorContainer
        product.hasLowStock() -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val stockFg = when {
        product.outOfStock() -> MaterialTheme.colorScheme.onErrorContainer
        product.hasLowStock() -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("inventory_product_${product.id}")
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
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(
                    imageVector = categoryIcon(product.categoryEnum()),
                    contentDescription = product.category,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = product.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(product.category)
                        if (product.sku.isNotBlank()) append(" • ${product.sku}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = formatMoney(product.sellingPrice, currencySymbol),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (product.costPrice > 0.0) {
                        Text(
                            text = "Cost ${formatMoney(product.costPrice, currencySymbol)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Quick Stock Stepper
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(color = stockBg, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = "${product.stockQty} ${product.unit}",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = stockFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onDecrement,
                        enabled = product.stockQty > 0L,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Decrease stock",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onIncrement,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Increase stock",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductFormSheetContent(
    initialProduct: Product?,
    currencySymbol: String,
    isSubmitting: Boolean,
    onSave: (
        name: String,
        sku: String,
        category: ProductCategory,
        unit: String,
        sellingPrice: Double,
        costPrice: Double,
        stockQty: Long,
        lowStockThreshold: Long
    ) -> Unit,
    onDelete: (() -> Unit)? = null,
    initialPayload: ScannedProductPayload? = null
) {
    var name by remember(initialProduct, initialPayload) {
        mutableStateOf(initialProduct?.name ?: initialPayload?.suggestedName ?: "")
    }
    var sku by remember(initialProduct, initialPayload) {
        mutableStateOf(initialProduct?.sku ?: initialPayload?.code ?: "")
    }
    var category by remember(initialProduct, initialPayload) {
        mutableStateOf(
            initialProduct?.categoryEnum()
                ?: initialPayload?.suggestedCategory
                ?: ProductCategory.GROCERIES
        )
    }
    var unit by remember(initialProduct, initialPayload) {
        mutableStateOf(initialProduct?.unit ?: initialPayload?.suggestedUnit ?: "pcs")
    }
    var sellingPriceText by remember(initialProduct, initialPayload) {
        mutableStateOf(
            initialProduct?.sellingPrice?.takeIf { it > 0.0 }?.toString()
                ?: initialPayload?.suggestedSellingPrice?.takeIf { it > 0.0 }?.toString()
                ?: ""
        )
    }
    var costPriceText by remember(initialProduct, initialPayload) {
        mutableStateOf(
            initialProduct?.costPrice?.takeIf { it > 0.0 }?.toString()
                ?: initialPayload?.suggestedCostPrice?.takeIf { it > 0.0 }?.toString()
                ?: ""
        )
    }
    var stockQtyText by remember(initialProduct) {
        mutableStateOf(initialProduct?.stockQty?.toString() ?: "10")
    }
    var thresholdText by remember(initialProduct) {
        mutableStateOf(initialProduct?.lowStockThreshold?.toString() ?: "5")
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var showInlineSkuScanner by remember { mutableStateOf(false) }

    val sellPrice = sellingPriceText.toDoubleOrNull()
    val costPrice = costPriceText.toDoubleOrNull() ?: 0.0
    val stockQty = stockQtyText.toLongOrNull()
    val lowThreshold = thresholdText.toLongOrNull() ?: 5L
    val isValid = name.isNotBlank() &&
        unit.isNotBlank() &&
        sellPrice != null && sellPrice >= 0.0 &&
        costPrice >= 0.0 &&
        stockQty != null && stockQty >= 0L &&
        lowThreshold >= 0L

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Text(
            text = if (initialProduct == null) stringResource(R.string.stock_add_product)
            else stringResource(R.string.stock_edit_product),
            style = MaterialTheme.typography.headlineMedium
        )

        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= 80) name = it },
            label = { Text("Product Name *") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("product_name_input")
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = sku,
                onValueChange = { if (it.length <= 32) sku = it },
                label = { Text("SKU / Code") },
                trailingIcon = {
                    IconButton(onClick = { showInlineSkuScanner = true }) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = stringResource(R.string.stock_scan_product)
                        )
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .weight(1.2f)
                    .testTag("product_sku_input")
            )
            OutlinedTextField(
                value = unit,
                onValueChange = { if (it.length <= 20) unit = it },
                label = { Text("Unit *") },
                placeholder = { Text("pcs, kg, pack") },
                singleLine = true,
                modifier = Modifier
                    .weight(0.8f)
                    .testTag("product_unit_input")
            )
        }

        Text(
            text = "Category",
            style = MaterialTheme.typography.labelLarge
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ProductCategory.entries.forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { category = cat },
                    label = { Text(cat.label) }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = sellingPriceText,
                onValueChange = { if (it.length <= 12) sellingPriceText = it },
                label = { Text("Selling Price ($currencySymbol) *") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("product_sell_price_input")
            )
            OutlinedTextField(
                value = costPriceText,
                onValueChange = { if (it.length <= 12) costPriceText = it },
                label = { Text("Cost Price ($currencySymbol)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("product_cost_price_input")
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = stockQtyText,
                onValueChange = { if (it.length <= 7) stockQtyText = it.filter(Char::isDigit) },
                label = { Text("In Stock *") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("product_stock_qty_input")
            )
            OutlinedTextField(
                value = thresholdText,
                onValueChange = { if (it.length <= 6) thresholdText = it.filter(Char::isDigit) },
                label = { Text("Low Stock Alert") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("product_threshold_input")
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Button(
            onClick = {
                if (sellPrice != null && stockQty != null) {
                    onSave(name, sku, category, unit, sellPrice, costPrice, stockQty, lowThreshold)
                }
            },
            enabled = isValid && !isSubmitting,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("save_product_button")
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Text(
                    text = stringResource(R.string.save),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (onDelete != null) {
            if (!confirmDelete) {
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("delete_product_button")
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Remove from Inventory")
                }
            } else {
                Button(
                    onClick = onDelete,
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("confirm_delete_product_button")
                ) {
                    Text("Confirm Delete Product")
                }
            }
        }
    }

    if (showInlineSkuScanner) {
        SingleCodeScannerDialog(
            title = "Scan Product SKU",
            subtitle = "Point your camera at the product barcode or QR label.",
            onDismiss = { showInlineSkuScanner = false },
            onCodeCaptured = { payload ->
                showInlineSkuScanner = false
                sku = payload.code
                if (name.isBlank() && !payload.suggestedName.isNullOrBlank()) {
                    name = payload.suggestedName
                }
                if (sellingPriceText.isBlank() && payload.suggestedSellingPrice != null && payload.suggestedSellingPrice > 0.0) {
                    sellingPriceText = payload.suggestedSellingPrice.toString()
                }
                if (costPriceText.isBlank() && payload.suggestedCostPrice != null && payload.suggestedCostPrice > 0.0) {
                    costPriceText = payload.suggestedCostPrice.toString()
                }
                if (!payload.suggestedUnit.isNullOrBlank() && unit == "pcs") {
                    unit = payload.suggestedUnit
                }
                if (payload.suggestedCategory != null) {
                    category = payload.suggestedCategory
                }
            }
        )
    }
}
