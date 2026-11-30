package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ProductCategory(val label: String) {
    GROCERIES("Groceries"),
    BEVERAGES("Beverages"),
    SNACKS("Snacks"),
    BAKERY("Bakery"),
    HOUSEHOLD("Household"),
    PERSONAL_CARE("Personal Care"),
    STATIONERY("Stationery"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): ProductCategory =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

enum class PaymentMethod(val wireValue: String, val label: String) {
    CASH("CASH", "Cash"),
    CARD("CARD", "Card"),
    DIGITAL("DIGITAL", "Digital"),
    CREDIT("CREDIT", "Credit Tab");

    companion object {
        fun fromRaw(raw: String?): PaymentMethod =
            entries.firstOrNull { it.wireValue == raw } ?: CASH
    }
}

enum class LedgerEntryType(val wireValue: String, val label: String) {
    CHARGE("CHARGE", "Credit Charge"),
    PAYMENT("PAYMENT", "Payment Received");

    companion object {
        fun fromRaw(raw: String?): LedgerEntryType =
            entries.firstOrNull { it.wireValue == raw } ?: CHARGE
    }
}

@Keep
@IgnoreExtraProperties
data class ShopProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val shopName: String = "My Neighborhood Shop",
    val ownerName: String = "Shopkeeper",
    val currencySymbol: String = "$",
    val shopAddress: String = "",
    val shopPhone: String = "",
    val taxId: String = "",
    val billFooter: String = "Thank you for your business!",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val sku: String = "",
    val category: String = ProductCategory.GROCERIES.label,
    val unit: String = "pcs",
    val sellingPrice: Double = 0.0,
    val costPrice: Double = 0.0,
    val stockQty: Long = 0L,
    val lowStockThreshold: Long = 5L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun categoryEnum(): ProductCategory = ProductCategory.fromRaw(category)
    fun hasLowStock(): Boolean = stockQty <= lowStockThreshold
    fun outOfStock(): Boolean = stockQty <= 0L
}

@Keep
@IgnoreExtraProperties
data class Customer(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val phone: String = "",
    val notes: String? = null,
    val balanceDue: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SaleItem(
    val productId: String = "",
    val productName: String = "",
    val unitPrice: Double = 0.0,
    val costPrice: Double = 0.0,
    val quantity: Long = 0L,
    val lineTotal: Double = 0.0
)

@Keep
@IgnoreExtraProperties
data class Sale(
    @DocumentId val id: String = "",
    val userId: String = "",
    val receiptNumber: String = "",
    val items: List<SaleItem> = emptyList(),
    val itemCount: Long = 0L,
    val subtotal: Double = 0.0,
    val discount: Double = 0.0,
    val totalAmount: Double = 0.0,
    val cashTendered: Double = 0.0,
    val changeAmount: Double = 0.0,
    val estimatedProfit: Double = 0.0,
    val paymentMethod: String = PaymentMethod.CASH.wireValue,
    val customerId: String? = null,
    val customerName: String? = null,
    val note: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun paymentMethodEnum(): PaymentMethod = PaymentMethod.fromRaw(paymentMethod)
}

@Keep
@IgnoreExtraProperties
data class LedgerEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val entryType: String = LedgerEntryType.CHARGE.wireValue,
    val amount: Double = 0.0,
    val note: String? = null,
    val saleId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun entryTypeEnum(): LedgerEntryType = LedgerEntryType.fromRaw(entryType)
}
