package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutUser
import com.example.data.Sale
import com.example.data.ScannedProductPayload
import com.example.data.ShopProfile
import com.example.data.ShopRepository
import com.example.data.UiState
import com.example.ui.ShopViewModel
import com.example.ui.components.ReceiptDetailDialog
import com.example.ui.components.ShopProfileDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CustomerFormDialog
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.LedgerScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.PosScreen
import com.example.ui.screens.ProductFormSheetContent
import com.example.ui.theme.ShopKeepTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class ShopTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    OVERVIEW(R.string.nav_overview, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard, "nav_tab_overview"),
    POS(R.string.nav_pos, Icons.Rounded.PointOfSale, Icons.Outlined.PointOfSale, "nav_tab_pos"),
    STOCK(R.string.nav_stock, Icons.Rounded.Inventory2, Icons.Outlined.Inventory2, "nav_tab_stock"),
    LEDGER(R.string.nav_ledger, Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "nav_tab_ledger")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ShopKeepTheme {
                AppContent()
            }
        }
    }
}

@Composable
private fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            ShopKeepShell(
                currentUserId = user.uid,
                defaultOwnerName = user.displayName ?: user.email?.substringBefore("@") ?: "Shopkeeper"
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShopKeepShell(
    currentUserId: String,
    defaultOwnerName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: ShopViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                ShopViewModel(
                    repository = ShopRepository(db),
                    currentUserId = currentUserId,
                    defaultOwnerName = defaultOwnerName
                )
            }
        }
    )

    val profileState by viewModel.shopProfileState.collectAsStateWithLifecycle()
    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val customersState by viewModel.customersState.collectAsStateWithLifecycle()
    val salesState by viewModel.salesState.collectAsStateWithLifecycle()
    val ledgerState by viewModel.ledgerState.collectAsStateWithLifecycle()
    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
        ?: ShopProfile(userId = currentUserId, ownerName = defaultOwnerName)
    val customers = (customersState as? UiState.Success)?.data.orEmpty()
    val cartCount = cart.values.sum()

    var currentTab by rememberSaveable { mutableStateOf(ShopTab.OVERVIEW) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showQuickAddProduct by remember { mutableStateOf(false) }
    var quickAddPrefill by remember { mutableStateOf<ScannedProductPayload?>(null) }
    var showQuickAddCustomer by remember { mutableStateOf(false) }
    var selectedReceipt by remember { mutableStateOf<Sale?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Navigate back to Overview when pressing Back on secondary tabs
    BackHandler(enabled = currentTab != ShopTab.OVERVIEW) {
        currentTab = ShopTab.OVERVIEW
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        ShopTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        cartCount = cartCount
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        ShopTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        cartCount = cartCount
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        ShopTab.OVERVIEW -> OverviewScreen(
                            profile = profile,
                            productsState = productsState,
                            customersState = customersState,
                            salesState = salesState,
                            onOpenSettings = { showSettingsDialog = true },
                            onSignOut = {
                                signOutUser(credentialManager = credentialManager, scope = scope)
                            },
                            onGoToPos = { currentTab = ShopTab.POS },
                            onQuickAddProduct = { showQuickAddProduct = true },
                            onQuickAddCustomer = { showQuickAddCustomer = true },
                            onRestockProduct = { product -> viewModel.adjustStock(product, 10L) },
                            onSaleClick = { sale -> selectedReceipt = sale }
                        )

                        ShopTab.POS -> PosScreen(
                            currencySymbol = profile.currencySymbol,
                            productsState = productsState,
                            customers = customers,
                            cart = cart,
                            isSubmitting = isSubmitting,
                            onIncrementCart = viewModel::incrementCart,
                            onDecrementCart = viewModel::decrementCart,
                            onClearCart = viewModel::clearCart,
                            onCompleteSale = { products, discount, method, customer, note, cashTendered, onDone ->
                                viewModel.completeSale(
                                    products = products,
                                    discount = discount,
                                    paymentMethod = method,
                                    customer = customer,
                                    note = note,
                                    cashTendered = cashTendered,
                                    onComplete = { completedSale ->
                                        onDone(completedSale)
                                        selectedReceipt = completedSale
                                    }
                                )
                            },
                            onScanCodeToCart = { payload, products ->
                                viewModel.scanCodeToCart(payload, products)
                            },
                            onGoToAddProduct = { payload ->
                                quickAddPrefill = payload
                                showQuickAddProduct = true
                            }
                        )

                        ShopTab.STOCK -> InventoryScreen(
                            currencySymbol = profile.currencySymbol,
                            productsState = productsState,
                            isSubmitting = isSubmitting,
                            onAddProduct = { name, sku, cat, unit, sell, cost, qty, thresh, onDone ->
                                viewModel.addProduct(name, sku, cat, unit, sell, cost, qty, thresh, onDone)
                            },
                            onUpdateProduct = { id, name, sku, cat, unit, sell, cost, qty, thresh, onDone ->
                                viewModel.updateProduct(id, name, sku, cat, unit, sell, cost, qty, thresh, onDone)
                            },
                            onAdjustStock = viewModel::adjustStock,
                            onDeleteProduct = { prod, onDone -> viewModel.deleteProduct(prod, onDone) }
                        )

                        ShopTab.LEDGER -> LedgerScreen(
                            currencySymbol = profile.currencySymbol,
                            customersState = customersState,
                            salesState = salesState,
                            ledgerState = ledgerState,
                            isSubmitting = isSubmitting,
                            onAddCustomer = { name, phone, notes, bal, onDone ->
                                viewModel.addCustomer(name, phone, notes, bal, onDone)
                            },
                            onUpdateCustomer = { id, name, phone, notes, onDone ->
                                viewModel.updateCustomer(id, name, phone, notes, onDone)
                            },
                            onDeleteCustomer = { cust, onDone -> viewModel.deleteCustomer(cust, onDone) },
                            onRecordLedger = { cust, type, amount, note, onDone ->
                                viewModel.recordCustomerLedger(cust, type, amount, note, onDone)
                            },
                            onSaleClick = { sale -> selectedReceipt = sale }
                        )
                    }
                }
            }
        }
    }

    if (showSettingsDialog) {
        ShopProfileDialog(
            profile = profile,
            isSubmitting = isSubmitting,
            onDismiss = { showSettingsDialog = false },
            onSave = { shopName, ownerName, currencySymbol, shopAddress, shopPhone, taxId, billFooter ->
                viewModel.saveShopProfile(
                    shopName = shopName,
                    ownerName = ownerName,
                    currencySymbol = currencySymbol,
                    shopAddress = shopAddress,
                    shopPhone = shopPhone,
                    taxId = taxId,
                    billFooter = billFooter
                ) {
                    showSettingsDialog = false
                }
            },
            onClearAllData = {
                viewModel.clearAllShopData {
                    selectedReceipt = null
                    showSettingsDialog = false
                }
            }
        )
    }

    if (showQuickAddProduct) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                showQuickAddProduct = false
                quickAddPrefill = null
            },
            sheetState = sheetState
        ) {
            ProductFormSheetContent(
                initialProduct = null,
                initialPayload = quickAddPrefill,
                currencySymbol = profile.currencySymbol,
                isSubmitting = isSubmitting,
                onSave = { name, sku, cat, unit, sell, cost, qty, thresh ->
                    viewModel.addProduct(name, sku, cat, unit, sell, cost, qty, thresh) {
                        showQuickAddProduct = false
                        quickAddPrefill = null
                    }
                }
            )
        }
    }

    if (showQuickAddCustomer) {
        CustomerFormDialog(
            initialCustomer = null,
            currencySymbol = profile.currencySymbol,
            isSubmitting = isSubmitting,
            onDismiss = { showQuickAddCustomer = false },
            onSave = { name, phone, notes, bal ->
                viewModel.addCustomer(name, phone, notes, bal) {
                    showQuickAddCustomer = false
                }
            }
        )
    }

    selectedReceipt?.let { sale ->
        ReceiptDetailDialog(
            sale = sale,
            profile = profile,
            onDismiss = { selectedReceipt = null },
            onDelete = { toDelete ->
                viewModel.deleteSale(toDelete) {
                    selectedReceipt = null
                }
            }
        )
    }
}

@Composable
private fun TabIconWithBadge(tab: ShopTab, selected: Boolean, cartCount: Long) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == ShopTab.POS && cartCount > 0L) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ) {
                    Text(if (cartCount > 99L) "99+" else cartCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = stringResource(tab.labelRes))
        }
    } else {
        Icon(imageVector = icon, contentDescription = stringResource(tab.labelRes))
    }
}
