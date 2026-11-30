package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BarcodeCodeParser
import com.example.data.Customer
import com.example.data.LedgerEntry
import com.example.data.LedgerEntryType
import com.example.data.PaymentMethod
import com.example.data.Product
import com.example.data.ProductCategory
import com.example.data.Sale
import com.example.data.ScannedProductPayload
import com.example.data.ShopProfile
import com.example.data.ShopRepository
import com.example.data.UiState
import com.example.ui.components.PosScanFeedback
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ShopViewModel(
    private val repository: ShopRepository,
    private val currentUserId: String,
    defaultOwnerName: String
) : ViewModel() {

    private val _cart = MutableStateFlow<Map<String, Long>>(emptyMap())
    val cart: StateFlow<Map<String, Long>> = _cart.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val shopProfileState: StateFlow<UiState<ShopProfile>> =
        repository.observeShopProfile(currentUserId)
            .map { profile -> profile ?: ShopProfile(userId = currentUserId) }
            .toUiState("Failed to load shop profile")

    val productsState: StateFlow<UiState<List<Product>>> =
        repository.observeProducts(currentUserId)
            .toUiState("Failed to load inventory")

    val customersState: StateFlow<UiState<List<Customer>>> =
        repository.observeCustomers(currentUserId)
            .toUiState("Failed to load customers")

    val salesState: StateFlow<UiState<List<Sale>>> =
        repository.observeSales(currentUserId)
            .toUiState("Failed to load sales")

    val ledgerState: StateFlow<UiState<List<LedgerEntry>>> =
        repository.observeLedgerEntries(currentUserId)
            .toUiState("Failed to load ledger entries")

    init {
        viewModelScope.launch {
            repository.ensureDefaultProfile(currentUserId, defaultOwnerName)
        }
    }

    private fun <T> Flow<T>.toUiState(fallbackMessage: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, fallbackMessage, rootError)
                emit(UiState.Error(rootError.message ?: fallbackMessage))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    // --- POS CART ACTIONS ---

    /**
     * Processes a scanned barcode/QR payload and adds the matching product to the cart.
     * Returns a [PosScanFeedback] describing the outcome so the scanner UI can react.
     */
    fun scanCodeToCart(payload: ScannedProductPayload, products: List<Product>): PosScanFeedback {
        val product = BarcodeCodeParser.findProductByCode(products, payload.rawValue)
            ?: return PosScanFeedback.UnknownCode(payload)
        val existing = _cart.value[product.id] ?: 0L
        return when {
            product.outOfStock() -> PosScanFeedback.OutOfStock(product)
            product.stockQty > 0L && existing >= product.stockQty ->
                PosScanFeedback.StockLimitReached(product)
            else -> {
                _cart.update { it + (product.id to (existing + 1L)) }
                PosScanFeedback.Added(product, existing + 1L)
            }
        }
    }

    fun incrementCart(product: Product) {
        if (product.id.isBlank()) return
        _cart.update { current ->
            val existing = current[product.id] ?: 0L
            if (product.stockQty > 0L && existing >= product.stockQty) {
                _messages.tryEmit("Only ${product.stockQty} ${product.unit} of ${product.name} in stock.")
                current
            } else {
                current + (product.id to (existing + 1L))
            }
        }
    }

    fun decrementCart(productId: String) {
        _cart.update { current ->
            val existing = current[productId] ?: 0L
            if (existing <= 1L) current - productId else current + (productId to (existing - 1L))
        }
    }

    fun clearCart() {
        _cart.value = emptyMap()
    }

    // --- SHOP PROFILE ---

    fun saveShopProfile(
        shopName: String,
        ownerName: String,
        currencySymbol: String,
        shopAddress: String = "",
        shopPhone: String = "",
        taxId: String = "",
        billFooter: String = "Thank you for your business!",
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.saveShopProfile(
                userId = currentUserId,
                shopName = shopName,
                ownerName = ownerName,
                currencySymbol = currencySymbol,
                shopAddress = shopAddress,
                shopPhone = shopPhone,
                taxId = taxId,
                billFooter = billFooter
            )
            _isSubmitting.value = false
            result.onSuccess {
                _messages.tryEmit("Shop profile saved")
                onComplete()
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not save shop profile")
            }
        }
    }

    // --- INVENTORY ---

    fun addProduct(
        name: String,
        sku: String,
        category: ProductCategory,
        unit: String,
        sellingPrice: Double,
        costPrice: Double,
        stockQty: Long,
        lowStockThreshold: Long,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.addProduct(
                userId = currentUserId,
                name = name,
                sku = sku,
                category = category,
                unit = unit,
                sellingPrice = sellingPrice,
                costPrice = costPrice,
                stockQty = stockQty,
                lowStockThreshold = lowStockThreshold
            )
            _isSubmitting.value = false
            result.onSuccess {
                _messages.tryEmit("Added ${name.trim()} to stock")
                onComplete()
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not add product")
            }
        }
    }

    fun updateProduct(
        productId: String,
        name: String,
        sku: String,
        category: ProductCategory,
        unit: String,
        sellingPrice: Double,
        costPrice: Double,
        stockQty: Long,
        lowStockThreshold: Long,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.updateProduct(
                userId = currentUserId,
                productId = productId,
                name = name,
                sku = sku,
                category = category,
                unit = unit,
                sellingPrice = sellingPrice,
                costPrice = costPrice,
                stockQty = stockQty,
                lowStockThreshold = lowStockThreshold
            )
            _isSubmitting.value = false
            result.onSuccess {
                _messages.tryEmit("Updated ${name.trim()}")
                onComplete()
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not update product")
            }
        }
    }

    fun adjustStock(product: Product, delta: Long) {
        val target = (product.stockQty + delta).coerceAtLeast(0L)
        viewModelScope.launch {
            val result = repository.adjustStock(currentUserId, product.id, target)
            result.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not update stock")
            }
        }
    }

    fun deleteProduct(product: Product, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.deleteProduct(currentUserId, product.id)
            _isSubmitting.value = false
            result.onSuccess {
                _cart.update { it - product.id }
                _messages.tryEmit("Removed ${product.name}")
                onComplete()
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not delete product")
            }
        }
    }

    // --- CUSTOMERS & LEDGER ---

    fun addCustomer(
        name: String,
        phone: String,
        notes: String?,
        openingBalance: Double = 0.0,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.addCustomer(currentUserId, name, phone, notes, openingBalance)
            _isSubmitting.value = false
            result.onSuccess {
                _messages.tryEmit("Saved customer ${name.trim()}")
                onComplete()
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not save customer")
            }
        }
    }

    fun updateCustomer(
        customerId: String,
        name: String,
        phone: String,
        notes: String,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.updateCustomer(currentUserId, customerId, name, phone, notes)
            _isSubmitting.value = false
            result.onSuccess {
                _messages.tryEmit("Updated customer")
                onComplete()
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not update customer")
            }
        }
    }

    fun deleteCustomer(customer: Customer, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.deleteCustomer(currentUserId, customer.id)
            _isSubmitting.value = false
            result.onSuccess {
                _messages.tryEmit("Removed ${customer.name}")
                onComplete()
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not delete customer")
            }
        }
    }

    fun recordCustomerLedger(
        customer: Customer,
        entryType: LedgerEntryType,
        amount: Double,
        note: String?,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.recordCustomerLedger(currentUserId, customer, entryType, amount, note)
            _isSubmitting.value = false
            result.onSuccess {
                val verb = if (entryType == LedgerEntryType.PAYMENT) "Payment recorded" else "Credit charge added"
                _messages.tryEmit("$verb for ${customer.name}")
                onComplete()
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not update customer ledger")
            }
        }
    }

    // --- CHECKOUT & SALES ---

    fun completeSale(
        products: List<Product>,
        discount: Double,
        paymentMethod: PaymentMethod,
        customer: Customer?,
        note: String?,
        cashTendered: Double = 0.0,
        onComplete: (Sale) -> Unit = {}
    ) {
        val currentCart = _cart.value
        val productMap = products.associateBy { it.id }
        val resolvedCart = currentCart.mapNotNull { (productId, qty) ->
            val product = productMap[productId]
            if (product != null && qty > 0L) product to qty else null
        }.toMap()

        if (resolvedCart.isEmpty()) {
            _messages.tryEmit("Add at least one item to checkout.")
            return
        }

        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.completeSale(
                userId = currentUserId,
                cartQuantities = resolvedCart,
                discount = discount,
                paymentMethod = paymentMethod,
                customer = customer,
                note = note,
                cashTendered = cashTendered
            )
            _isSubmitting.value = false
            result.onSuccess { sale ->
                _cart.value = emptyMap()
                _messages.tryEmit("Sale ${sale.receiptNumber} completed")
                onComplete(sale)
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Checkout failed")
            }
        }
    }

    fun deleteSale(sale: Sale, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.deleteSale(currentUserId, sale.id)
            _isSubmitting.value = false
            result.onSuccess {
                _messages.tryEmit("Deleted receipt ${sale.receiptNumber}")
                onComplete()
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not delete receipt")
            }
        }
    }

    fun clearAllShopData(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.clearAllShopData(currentUserId)
            _isSubmitting.value = false
            result.onSuccess { deletedCount ->
                _cart.value = emptyMap()
                val summary = if (deletedCount == 0) {
                    "Shop data is already empty"
                } else {
                    "Cleared all shop data ($deletedCount records removed)"
                }
                _messages.tryEmit(summary)
                onComplete()
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not clear shop data")
            }
        }
    }

    private companion object {
        const val TAG = "ShopViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
