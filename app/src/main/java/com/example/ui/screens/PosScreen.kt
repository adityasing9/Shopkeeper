package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.Customer
import com.example.data.PaymentMethod
import com.example.data.Product
import com.example.data.ProductCategory
import com.example.data.Sale
import com.example.data.ScannedProductPayload
import com.example.data.UiState
import com.example.ui.components.ContinuousPosScannerDialog
import com.example.ui.components.PosScanFeedback
import com.example.ui.components.categoryIcon
import com.example.ui.components.formatMoney
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosScreen(
    currencySymbol: String,
    productsState: UiState<List<Product>>,
    customers: List<Customer>,
    cart: Map<String, Long>,
    isSubmitting: Boolean,
    onIncrementCart: (Product) -> Unit,
    onDecrementCart: (String) -> Unit,
    onClearCart: () -> Unit,
    onCompleteSale: (
        products: List<Product>,
        discount: Double,
        paymentMethod: PaymentMethod,
        customer: Customer?,
        note: String?,
        cashTendered: Double,
        onDone: (Sale) -> Unit
    ) -> Unit,
    onScanCodeToCart: (ScannedProductPayload, List<Product>) -> PosScanFeedback,
    onGoToAddProduct: (ScannedProductPayload?) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<ProductCategory?>(null) }
    var showCheckoutSheet by remember { mutableStateOf(false) }
    var showScannerDialog by remember { mutableStateOf(false) }

    val products = (productsState as? UiState.Success)?.data.orEmpty()
    val productById = remember(products) { products.associateBy { it.id } }

    val filteredProducts = remember(products, searchQuery, selectedCategory) {
        val query = searchQuery.trim().lowercase()
        products.filter { product ->
            val matchesCategory = selectedCategory == null || product.categoryEnum() == selectedCategory
            val matchesQuery = query.isEmpty() ||
                product.name.lowercase().contains(query) ||
                product.sku.lowercase().contains(query)
            matchesCategory && matchesQuery
        }
    }

    val cartItemCount = remember(cart) { cart.values.sum() }
    val cartSubtotal = remember(cart, productById) {
        cart.entries.sumOf { (id, qty) -> (productById[id]?.sellingPrice ?: 0.0) * qty }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header + Search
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
                        text = stringResource(R.string.pos_title),
                        style = MaterialTheme.typography.headlineLarge
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(onClick = { showScannerDialog = true }) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = stringResource(R.string.pos_scan)
                            )
                        }
                        if (cartItemCount > 0L) {
                            TextButton(
                                onClick = onClearCart,
                                modifier = Modifier.testTag("pos_clear_cart_button")
                            ) {
                                Text(stringResource(R.string.pos_clear_cart))
                            }
                        }
                    }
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
                        .testTag("pos_search_input")
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

            // Product Grid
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
                                text = stringResource(R.string.pos_empty_title),
                                style = MaterialTheme.typography.headlineSmall,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.pos_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = { onGoToAddProduct(null) },
                                modifier = Modifier.testTag("pos_empty_add_product_button")
                            ) {
                                Text(stringResource(R.string.stock_add_product))
                            }
                        }
                    } else if (filteredProducts.isEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp)
                        ) {
                            Text(
                                text = "No matching items in this category.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        BoxWithConstraints(modifier = Modifier.weight(1f)) {
                            val columns = if (maxWidth > 620.dp) 3 else 2
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 4.dp,
                                    bottom = if (cartItemCount > 0L) 104.dp else 20.dp
                                ),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(filteredProducts, key = { it.id }) { product ->
                                    val qtyInCart = cart[product.id] ?: 0L
                                    PosProductTile(
                                        product = product,
                                        qtyInCart = qtyInCart,
                                        currencySymbol = currencySymbol,
                                        onAdd = { onIncrementCart(product) },
                                        onRemove = { onDecrementCart(product.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sticky Floating Cart Bar
        AnimatedVisibility(
            visible = cartItemCount > 0L,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(20.dp),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showCheckoutSheet = true }
                    .testTag("pos_checkout_bar")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ShoppingBag,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "$cartItemCount item${if (cartItemCount == 1L) "" else "s"} in cart",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            )
                            Text(
                                text = formatMoney(cartSubtotal, currencySymbol),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                )
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.pos_checkout),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Open checkout"
                        )
                    }
                }
            }
        }
    }

    if (showScannerDialog) {
        ContinuousPosScannerDialog(
            products = products,
            cart = cart,
            currencySymbol = currencySymbol,
            onDismiss = { showScannerDialog = false },
            onScanCodeToCart = { payload -> onScanCodeToCart(payload, products) },
            onIncrementProduct = onIncrementCart,
            onDecrementProduct = onDecrementCart,
            onCreateProductFromScan = { payload ->
                showScannerDialog = false
                onGoToAddProduct(payload)
            },
            onProceedToCheckout = {
                showScannerDialog = false
                if (cartItemCount > 0L) {
                    showCheckoutSheet = true
                }
            }
        )
    }

    if (showCheckoutSheet && cartItemCount > 0L) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCheckoutSheet = false },
            sheetState = sheetState
        ) {
            CheckoutSheetContent(
                products = products,
                customers = customers,
                cart = cart,
                currencySymbol = currencySymbol,
                isSubmitting = isSubmitting,
                onIncrement = onIncrementCart,
                onDecrement = onDecrementCart,
                onComplete = { discount, method, customer, note, cashTendered ->
                    onCompleteSale(products, discount, method, customer, note, cashTendered) {
                        showCheckoutSheet = false
                    }
                }
            )
        }
    }
}

@Composable
private fun PosProductTile(
    product: Product,
    qtyInCart: Long,
    currencySymbol: String,
    onAdd: () -> Unit,
    onRemove: () -> Unit
) {
    val isSelected = qtyInCart > 0L
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !product.outOfStock()) { onAdd() }
            .testTag("pos_product_${product.id}")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(
                        imageVector = categoryIcon(product.categoryEnum()),
                        contentDescription = product.category,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (qtyInCart > 0L) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape
                    ) {
                        Text(
                            text = qtyInCart.toString(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                } else {
                    Text(
                        text = if (product.outOfStock()) "Out" else "${product.stockQty} ${product.unit}",
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            product.outOfStock() -> MaterialTheme.colorScheme.error
                            product.hasLowStock() -> MaterialTheme.colorScheme.secondary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            Text(
                text = product.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.height(44.dp)
            )

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = formatMoney(product.sellingPrice, currencySymbol),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = MaterialTheme.colorScheme.primary
                )

                if (qtyInCart > 0L) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Remove,
                                contentDescription = "Decrease quantity",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onAdd,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Increase quantity",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckoutSheetContent(
    products: List<Product>,
    customers: List<Customer>,
    cart: Map<String, Long>,
    currencySymbol: String,
    isSubmitting: Boolean,
    onIncrement: (Product) -> Unit,
    onDecrement: (String) -> Unit,
    onComplete: (discount: Double, paymentMethod: PaymentMethod, customer: Customer?, note: String?, cashTendered: Double) -> Unit
) {
    val productMap = remember(products) { products.associateBy { it.id } }
    val cartItems = remember(cart, productMap) {
        cart.mapNotNull { (id, qty) ->
            productMap[id]?.takeIf { qty > 0L }?.let { it to qty }
        }
    }
    val subtotal = cartItems.sumOf { (p, q) -> p.sellingPrice * q }

    var discountText by remember { mutableStateOf("") }
    var cashTenderedText by remember { mutableStateOf("") }
    var selectedMethod by remember { mutableStateOf(PaymentMethod.CASH) }
    var selectedCustomerId by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }

    val parsedDiscount = (discountText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, subtotal)
    val grandTotal = (subtotal - parsedDiscount).coerceAtLeast(0.0)
    val parsedCashTendered = if (selectedMethod == PaymentMethod.CASH) {
        (cashTenderedText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    } else {
        0.0
    }
    val changeDue = if (parsedCashTendered >= grandTotal && parsedCashTendered > 0.0) {
        parsedCashTendered - grandTotal
    } else {
        0.0
    }
    val selectedCustomer = customers.firstOrNull { it.id == selectedCustomerId }
    val canComplete = cartItems.isNotEmpty() &&
        !isSubmitting &&
        (selectedMethod != PaymentMethod.CREDIT || selectedCustomer != null)

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Text(
            text = "Counter Checkout",
            style = MaterialTheme.typography.headlineMedium
        )

        // Line items
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(14.dp)
            ) {
                cartItems.forEach { (product, qty) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = product.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatMoney(product.sellingPrice, currencySymbol)} / ${product.unit}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onDecrement(product.id) }) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Remove one")
                            }
                            Text(
                                text = qty.toString(),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                )
                            )
                            IconButton(onClick = { onIncrement(product) }) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add one")
                            }
                        }
                        Text(
                            text = formatMoney(product.sellingPrice * qty, currencySymbol),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            modifier = Modifier.width(76.dp),
                            textAlign = TextAlign.End
                        )
                    }
                }
            }
        }

        // Payment Method
        Text(
            text = "Payment Method",
            style = MaterialTheme.typography.labelLarge
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PaymentMethod.entries.forEach { method ->
                FilterChip(
                    selected = selectedMethod == method,
                    onClick = { selectedMethod = method },
                    label = { Text(method.label) },
                    modifier = Modifier.testTag("payment_method_${method.wireValue.lowercase()}")
                )
            }
        }

        // Customer selector (required for CREDIT, optional otherwise)
        if (customers.isNotEmpty() || selectedMethod == PaymentMethod.CREDIT) {
            Text(
                text = if (selectedMethod == PaymentMethod.CREDIT) "Customer (Required for Credit Tab)"
                else "Customer (Optional)",
                style = MaterialTheme.typography.labelLarge
            )
            if (customers.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Add a customer in the Ledger tab first to record Credit Tab sales.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selectedMethod != PaymentMethod.CREDIT) {
                        item {
                            FilterChip(
                                selected = selectedCustomerId == null,
                                onClick = { selectedCustomerId = null },
                                label = { Text("Walk-in") }
                            )
                        }
                    }
                    items(customers, key = { it.id }) { customer ->
                        FilterChip(
                            selected = selectedCustomerId == customer.id,
                            onClick = { selectedCustomerId = customer.id },
                            label = { Text(customer.name) }
                        )
                    }
                }
                if (selectedMethod == PaymentMethod.CREDIT && selectedCustomer == null) {
                    Text(
                        text = stringResource(R.string.pos_credit_customer_required),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }

        // Discount, Cash Received & Note
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = discountText,
                onValueChange = { if (it.length <= 10) discountText = it },
                label = { Text("${stringResource(R.string.pos_discount_label)} ($currencySymbol)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("checkout_discount_input")
            )
            if (selectedMethod == PaymentMethod.CASH) {
                OutlinedTextField(
                    value = cashTenderedText,
                    onValueChange = { if (it.length <= 10) cashTenderedText = it },
                    label = { Text("Cash Received ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("checkout_cash_received_input")
                )
            } else {
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 200) note = it },
                    label = { Text(stringResource(R.string.pos_note_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("checkout_note_input")
                )
            }
        }

        if (selectedMethod == PaymentMethod.CASH) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 200) note = it },
                    label = { Text(stringResource(R.string.pos_note_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("checkout_note_input")
                )
                if (parsedCashTendered > 0.0) {
                    Surface(
                        color = if (parsedCashTendered >= grandTotal) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = if (parsedCashTendered >= grandTotal) "Change" else "Short",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (parsedCashTendered >= grandTotal) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                }
                            )
                            Text(
                                text = formatMoney(
                                    if (parsedCashTendered >= grandTotal) changeDue else grandTotal - parsedCashTendered,
                                    currencySymbol
                                ),
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = if (parsedCashTendered >= grandTotal) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                }
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text(
                    text = "Total Due",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatMoney(grandTotal, currencySymbol),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Button(
                onClick = {
                    onComplete(
                        parsedDiscount,
                        selectedMethod,
                        selectedCustomer,
                        note,
                        parsedCashTendered
                    )
                },
                enabled = canComplete,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .height(54.dp)
                    .testTag("complete_sale_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        text = stringResource(R.string.pos_complete_sale),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}
