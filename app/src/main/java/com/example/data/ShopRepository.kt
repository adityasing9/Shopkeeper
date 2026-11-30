package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToLong

class ShopRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireAuthenticatedUser(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user operation." }
        return uid
    }

    private fun roundCurrency(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun productsCol(uid: String) = userDoc(uid).collection("products")
    private fun customersCol(uid: String) = userDoc(uid).collection("customers")
    private fun salesCol(uid: String) = userDoc(uid).collection("sales")
    private fun ledgerCol(uid: String) = userDoc(uid).collection("ledgerEntries")

    // --- REALTIME STREAMS ---

    fun observeShopProfile(userId: String): Flow<ShopProfile?> = flow {
        val uid = requireAuthenticatedUser(userId)
        val path = "users/$uid"
        emitAll(
            userDoc(uid).snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            ShopProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    logStreamErrorIfStillSignedIn(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeProducts(userId: String): Flow<List<Product>> = flow {
        val uid = requireAuthenticatedUser(userId)
        val path = "users/$uid/products"
        emitAll(
            productsCol(uid).snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Product::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.name.lowercase() }
                }
                .catch { error ->
                    logStreamErrorIfStillSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeCustomers(userId: String): Flow<List<Customer>> = flow {
        val uid = requireAuthenticatedUser(userId)
        val path = "users/$uid/customers"
        emitAll(
            customersCol(uid).snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Customer::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<Customer> { it.balanceDue }.thenBy { it.name.lowercase() }
                    )
                }
                .catch { error ->
                    logStreamErrorIfStillSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeSales(userId: String): Flow<List<Sale>> = flow {
        val uid = requireAuthenticatedUser(userId)
        val path = "users/$uid/sales"
        emitAll(
            salesCol(uid).snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Sale::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    logStreamErrorIfStillSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeLedgerEntries(userId: String): Flow<List<LedgerEntry>> = flow {
        val uid = requireAuthenticatedUser(userId)
        val path = "users/$uid/ledgerEntries"
        emitAll(
            ledgerCol(uid).snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        LedgerEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    logStreamErrorIfStillSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    private fun logStreamErrorIfStillSignedIn(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    // --- SHOP PROFILE MUTATIONS ---

    suspend fun ensureDefaultProfile(
        userId: String,
        defaultOwnerName: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            val docRef = userDoc(uid)
            val existingSnap = docRef.get().await()
            if (!existingSnap.exists()) {
                val safeOwner = defaultOwnerName.trim().ifBlank { "Shopkeeper" }.take(60)
                val payload = mapOf(
                    "userId" to uid,
                    "shopName" to "My Shop",
                    "ownerName" to safeOwner,
                    "currencySymbol" to "$",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveShopProfile(
        userId: String,
        shopName: String,
        ownerName: String,
        currencySymbol: String,
        shopAddress: String = "",
        shopPhone: String = "",
        taxId: String = "",
        billFooter: String = "Thank you for your business!"
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            val cleanShop = shopName.trim()
            val cleanOwner = ownerName.trim()
            val cleanCurrency = currencySymbol.trim()
            val cleanAddress = shopAddress.trim().take(160)
            val cleanPhone = shopPhone.trim().take(32)
            val cleanTaxId = taxId.trim().take(40)
            val cleanFooter = billFooter.trim().take(120).ifBlank { "Thank you for your business!" }
            require(cleanShop.length in 1..60) { "Shop name must be between 1 and 60 characters." }
            require(cleanOwner.length in 1..60) { "Owner name must be between 1 and 60 characters." }
            require(cleanCurrency.length in 1..5) { "Currency symbol must be 1 to 5 characters." }

            val docRef = userDoc(uid)
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "shopName" to cleanShop,
                    "ownerName" to cleanOwner,
                    "currencySymbol" to cleanCurrency,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanAddress.isNotEmpty() || existingSnap.contains("shopAddress")) {
                    updates["shopAddress"] = cleanAddress
                }
                if (cleanPhone.isNotEmpty() || existingSnap.contains("shopPhone")) {
                    updates["shopPhone"] = cleanPhone
                }
                if (cleanTaxId.isNotEmpty() || existingSnap.contains("taxId")) {
                    updates["taxId"] = cleanTaxId
                }
                if (cleanFooter != "Thank you for your business!" || existingSnap.contains("billFooter")) {
                    updates["billFooter"] = cleanFooter
                }
                docRef.update(updates).await()
            } else {
                val initial = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "shopName" to cleanShop,
                    "ownerName" to cleanOwner,
                    "currencySymbol" to cleanCurrency,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanAddress.isNotEmpty()) initial["shopAddress"] = cleanAddress
                if (cleanPhone.isNotEmpty()) initial["shopPhone"] = cleanPhone
                if (cleanTaxId.isNotEmpty()) initial["taxId"] = cleanTaxId
                if (cleanFooter != "Thank you for your business!") initial["billFooter"] = cleanFooter
                docRef.set(initial).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- PRODUCT MUTATIONS ---

    suspend fun addProduct(
        userId: String,
        name: String,
        sku: String,
        category: ProductCategory,
        unit: String,
        sellingPrice: Double,
        costPrice: Double,
        stockQty: Long,
        lowStockThreshold: Long
    ): Result<Unit> {
        var path = "users/$userId/products"
        return try {
            val uid = requireAuthenticatedUser(userId)
            val cleanName = name.trim()
            val cleanSku = sku.trim().take(32)
            val cleanUnit = unit.trim().ifBlank { "pcs" }
            val cleanSell = roundCurrency(sellingPrice)
            val cleanCost = roundCurrency(costPrice)
            require(cleanName.length in 1..80) { "Product name must be 1 to 80 characters." }
            require(cleanUnit.length in 1..20) { "Unit must be 1 to 20 characters." }
            require(cleanSell in 0.0..10_000_000.0) { "Selling price must be 0 or higher." }
            require(cleanCost in 0.0..10_000_000.0) { "Cost price must be 0 or higher." }
            require(stockQty in 0L..1_000_000L) { "Stock quantity must be 0 or higher." }
            require(lowStockThreshold in 0L..100_000L) { "Low stock alert must be 0 or higher." }

            val docRef = productsCol(uid).document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "sku" to cleanSku,
                "category" to category.label,
                "unit" to cleanUnit,
                "sellingPrice" to cleanSell,
                "costPrice" to cleanCost,
                "stockQty" to stockQty,
                "lowStockThreshold" to lowStockThreshold,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProduct(
        userId: String,
        productId: String,
        name: String,
        sku: String,
        category: ProductCategory,
        unit: String,
        sellingPrice: Double,
        costPrice: Double,
        stockQty: Long,
        lowStockThreshold: Long
    ): Result<Unit> {
        val path = "users/$userId/products/$productId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(productId.isNotBlank()) { "Product ID is required." }
            val cleanName = name.trim()
            val cleanSku = sku.trim().take(32)
            val cleanUnit = unit.trim().ifBlank { "pcs" }
            val cleanSell = roundCurrency(sellingPrice)
            val cleanCost = roundCurrency(costPrice)
            require(cleanName.length in 1..80) { "Product name must be 1 to 80 characters." }
            require(cleanUnit.length in 1..20) { "Unit must be 1 to 20 characters." }
            require(cleanSell in 0.0..10_000_000.0) { "Selling price must be 0 or higher." }
            require(cleanCost in 0.0..10_000_000.0) { "Cost price must be 0 or higher." }
            require(stockQty in 0L..1_000_000L) { "Stock quantity must be 0 or higher." }
            require(lowStockThreshold in 0L..100_000L) { "Low stock alert must be 0 or higher." }

            productsCol(uid).document(productId).update(
                mapOf(
                    "name" to cleanName,
                    "sku" to cleanSku,
                    "category" to category.label,
                    "unit" to cleanUnit,
                    "sellingPrice" to cleanSell,
                    "costPrice" to cleanCost,
                    "stockQty" to stockQty,
                    "lowStockThreshold" to lowStockThreshold,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adjustStock(
        userId: String,
        productId: String,
        newStockQty: Long
    ): Result<Unit> {
        val path = "users/$userId/products/$productId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(productId.isNotBlank()) { "Product ID is required." }
            val clamped = newStockQty.coerceIn(0L, 1_000_000L)
            productsCol(uid).document(productId).update(
                mapOf(
                    "stockQty" to clamped,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProduct(userId: String, productId: String): Result<Unit> {
        val path = "users/$userId/products/$productId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(productId.isNotBlank()) { "Product ID is required." }
            productsCol(uid).document(productId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- CUSTOMER & LEDGER MUTATIONS ---

    suspend fun addCustomer(
        userId: String,
        name: String,
        phone: String,
        notes: String?,
        openingBalance: Double = 0.0
    ): Result<Unit> {
        var path = "users/$userId/customers"
        return try {
            val uid = requireAuthenticatedUser(userId)
            val cleanName = name.trim()
            val cleanPhone = phone.trim().take(25)
            val cleanNotes = notes?.trim()?.takeIf { it.isNotEmpty() }?.take(250)
            val cleanBalance = roundCurrency(openingBalance.coerceIn(0.0, 100_000_000.0))
            require(cleanName.length in 1..80) { "Customer name must be 1 to 80 characters." }

            val docRef = customersCol(uid).document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "phone" to cleanPhone,
                "notes" to cleanNotes,
                "balanceDue" to cleanBalance,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCustomer(
        userId: String,
        customerId: String,
        name: String,
        phone: String,
        notes: String
    ): Result<Unit> {
        val path = "users/$userId/customers/$customerId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(customerId.isNotBlank()) { "Customer ID is required." }
            val cleanName = name.trim()
            val cleanPhone = phone.trim().take(25)
            val cleanNotes = notes.trim().take(250)
            require(cleanName.length in 1..80) { "Customer name must be 1 to 80 characters." }

            customersCol(uid).document(customerId).update(
                mapOf(
                    "name" to cleanName,
                    "phone" to cleanPhone,
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCustomer(userId: String, customerId: String): Result<Unit> {
        val path = "users/$userId/customers/$customerId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(customerId.isNotBlank()) { "Customer ID is required." }
            customersCol(uid).document(customerId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun recordCustomerLedger(
        userId: String,
        customer: Customer,
        entryType: LedgerEntryType,
        amount: Double,
        note: String?
    ): Result<Unit> {
        val path = "users/$userId/ledgerEntries"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(customer.id.isNotBlank()) { "Customer ID is required." }
            val cleanAmount = roundCurrency(amount)
            require(cleanAmount > 0.0 && cleanAmount <= 100_000_000.0) { "Amount must be greater than zero." }
            val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(200)

            val newBalance = when (entryType) {
                LedgerEntryType.CHARGE -> roundCurrency((customer.balanceDue + cleanAmount).coerceAtMost(100_000_000.0))
                LedgerEntryType.PAYMENT -> roundCurrency((customer.balanceDue - cleanAmount).coerceAtLeast(0.0))
            }

            val batch = db.batch()
            val customerRef = customersCol(uid).document(customer.id)
            val entryRef = ledgerCol(uid).document()

            batch.update(
                customerRef,
                mapOf(
                    "balanceDue" to newBalance,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val entryPayload = mapOf(
                "userId" to uid,
                "customerId" to customer.id,
                "customerName" to customer.name.take(80),
                "entryType" to entryType.wireValue,
                "amount" to cleanAmount,
                "note" to cleanNote,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            batch.set(entryRef, entryPayload)

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- ATOMIC COUNTER CHECKOUT ---

    suspend fun completeSale(
        userId: String,
        cartQuantities: Map<Product, Long>,
        discount: Double,
        paymentMethod: PaymentMethod,
        customer: Customer?,
        note: String?,
        cashTendered: Double = 0.0
    ): Result<Sale> {
        val path = "users/$userId/sales"
        return try {
            val uid = requireAuthenticatedUser(userId)
            val validEntries = cartQuantities.filterValues { it > 0L }
            require(validEntries.isNotEmpty()) { "Cart cannot be empty." }
            require(validEntries.size <= 50) { "Maximum 50 distinct line items per receipt." }
            if (paymentMethod == PaymentMethod.CREDIT) {
                require(customer != null && customer.id.isNotBlank()) {
                    "Select a customer to record a Credit Tab sale."
                }
            }

            val saleItems = validEntries.map { (product, qty) ->
                val lineTotal = roundCurrency(product.sellingPrice * qty)
                SaleItem(
                    productId = product.id,
                    productName = product.name.take(80),
                    unitPrice = roundCurrency(product.sellingPrice),
                    costPrice = roundCurrency(product.costPrice),
                    quantity = qty,
                    lineTotal = lineTotal
                )
            }
            val saleItemMaps = saleItems.map { item ->
                mapOf(
                    "productId" to item.productId,
                    "productName" to item.productName,
                    "unitPrice" to item.unitPrice,
                    "costPrice" to item.costPrice,
                    "quantity" to item.quantity,
                    "lineTotal" to item.lineTotal
                )
            }
            val itemCount = validEntries.values.sum().coerceIn(1L, 10_000L)
            val subtotal = roundCurrency(validEntries.entries.sumOf { (p, q) -> p.sellingPrice * q })
            val clampedDiscount = roundCurrency(discount.coerceIn(0.0, subtotal))
            val totalAmount = roundCurrency((subtotal - clampedDiscount).coerceAtLeast(0.0))
            val cleanCashTendered = if (paymentMethod == PaymentMethod.CASH && cashTendered > 0.0) {
                roundCurrency(cashTendered.coerceAtLeast(totalAmount))
            } else {
                0.0
            }
            val changeAmount = if (cleanCashTendered > 0.0) {
                roundCurrency((cleanCashTendered - totalAmount).coerceAtLeast(0.0))
            } else {
                0.0
            }
            val totalCost = roundCurrency(validEntries.entries.sumOf { (p, q) -> p.costPrice * q })
            val estimatedProfit = roundCurrency(totalAmount - totalCost)
            val receiptNumber = "SK-${(System.currentTimeMillis() % 1_000_000L).toString().padStart(6, '0')}"
            val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(200)

            val batch = db.batch()
            val saleRef = salesCol(uid).document()

            val salePayload = mapOf(
                "userId" to uid,
                "receiptNumber" to receiptNumber,
                "items" to saleItemMaps,
                "itemCount" to itemCount,
                "subtotal" to subtotal,
                "discount" to clampedDiscount,
                "totalAmount" to totalAmount,
                "cashTendered" to cleanCashTendered.takeIf { it > 0.0 },
                "changeAmount" to changeAmount.takeIf { cleanCashTendered > 0.0 },
                "estimatedProfit" to estimatedProfit,
                "paymentMethod" to paymentMethod.wireValue,
                "customerId" to customer?.id?.takeIf { it.isNotBlank() },
                "customerName" to customer?.name?.take(80)?.takeIf { it.isNotBlank() },
                "note" to cleanNote,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            batch.set(saleRef, salePayload)

            // Decrement inventory stock for each product sold
            validEntries.forEach { (product, qty) ->
                if (product.id.isNotBlank()) {
                    val newStock = (product.stockQty - qty).coerceAtLeast(0L)
                    batch.update(
                        productsCol(uid).document(product.id),
                        mapOf(
                            "stockQty" to newStock,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            // If credit sale with non-zero total, update customer's tab and log ledger entry
            if (paymentMethod == PaymentMethod.CREDIT && customer != null && totalAmount > 0.0) {
                val newBalance = roundCurrency((customer.balanceDue + totalAmount).coerceAtMost(100_000_000.0))
                batch.update(
                    customersCol(uid).document(customer.id),
                    mapOf(
                        "balanceDue" to newBalance,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                val ledgerRef = ledgerCol(uid).document()
                val ledgerPayload = mapOf(
                    "userId" to uid,
                    "customerId" to customer.id,
                    "customerName" to customer.name.take(80),
                    "entryType" to LedgerEntryType.CHARGE.wireValue,
                    "amount" to totalAmount,
                    "note" to "Credit sale $receiptNumber",
                    "saleId" to saleRef.id,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(ledgerRef, ledgerPayload)
            }

            batch.commit().await()
            val completedSale = Sale(
                id = saleRef.id,
                userId = uid,
                receiptNumber = receiptNumber,
                items = saleItems,
                itemCount = itemCount,
                subtotal = subtotal,
                discount = clampedDiscount,
                totalAmount = totalAmount,
                cashTendered = cleanCashTendered,
                changeAmount = changeAmount,
                estimatedProfit = estimatedProfit,
                paymentMethod = paymentMethod.wireValue,
                customerId = customer?.id?.takeIf { it.isNotBlank() },
                customerName = customer?.name?.take(80)?.takeIf { it.isNotBlank() },
                note = cleanNote,
                createdAt = com.google.firebase.Timestamp.now(),
                updatedAt = com.google.firebase.Timestamp.now()
            )
            Result.success(completedSale)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSale(userId: String, saleId: String): Result<Unit> {
        val path = "users/$userId/sales/$saleId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(saleId.isNotBlank()) { "Sale ID is required." }
            salesCol(uid).document(saleId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes all products, customers, sales receipts, and ledger entries for [userId].
     * Keeps the user's shop profile document intact.
     */
    suspend fun clearAllShopData(userId: String): Result<Int> {
        val path = "users/$userId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            val collections = listOf(
                productsCol(uid),
                customersCol(uid),
                salesCol(uid),
                ledgerCol(uid)
            )
            val refsToDelete = buildList {
                collections.forEach { col ->
                    val snapshot = col.get().await()
                    snapshot.documents.forEach { doc -> add(doc.reference) }
                }
            }
            refsToDelete.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { ref -> batch.delete(ref) }
                batch.commit().await()
            }
            Result.success(refsToDelete.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
