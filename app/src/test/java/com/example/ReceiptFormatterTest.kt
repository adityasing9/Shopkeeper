package com.example

import com.example.data.PaymentMethod
import com.example.data.Sale
import com.example.data.SaleItem
import com.example.ui.components.formatReceiptText
import com.google.firebase.Timestamp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class ReceiptFormatterTest {

    @Test
    fun formatReceiptText_includesItemsTotalsAndOptionalFields() {
        val sale = Sale(
            id = "sale-1",
            receiptNumber = "SK-000123",
            items = listOf(
                SaleItem(
                    productId = "p1",
                    productName = "Organic Milk",
                    unitPrice = 4.5,
                    quantity = 2,
                    lineTotal = 9.0
                ),
                SaleItem(
                    productId = "p2",
                    productName = "Sourdough Bread",
                    unitPrice = 3.0,
                    quantity = 1,
                    lineTotal = 3.0
                )
            ),
            itemCount = 3,
            subtotal = 12.0,
            discount = 1.5,
            totalAmount = 10.5,
            paymentMethod = PaymentMethod.CASH.wireValue,
            customerName = "Rahul",
            note = "Leave at counter",
            createdAt = Timestamp(Date(1_700_000_000_000L))
        )

        val text = formatReceiptText(sale, shopName = "Corner Mart", currencySymbol = "$")

        assertTrue(text.contains("Corner Mart"))
        assertTrue(text.contains("Receipt: SK-000123"))
        assertTrue(text.contains("Payment: Cash"))
        assertTrue(text.contains("Customer: Rahul"))
        assertTrue(text.contains("Organic Milk"))
        assertTrue(text.contains("2 x $4.50  =  $9.00"))
        assertTrue(text.contains("Subtotal: $12.00"))
        assertTrue(text.contains("Discount: -$1.50"))
        assertTrue(text.contains("TOTAL: $10.50"))
        assertTrue(text.contains("Note: Leave at counter"))
        assertTrue(text.contains("Thank you for shopping with Corner Mart!"))
    }

    @Test
    fun formatReceiptText_omitsDiscountCustomerAndNoteWhenAbsent() {
        val sale = Sale(
            receiptNumber = "SK-000124",
            items = listOf(
                SaleItem(
                    productName = "Water Bottle",
                    unitPrice = 2.0,
                    quantity = 1,
                    lineTotal = 2.0
                )
            ),
            subtotal = 2.0,
            discount = 0.0,
            totalAmount = 2.0,
            paymentMethod = PaymentMethod.DIGITAL.wireValue,
            createdAt = Timestamp(Date(1_700_000_000_000L))
        )

        val text = formatReceiptText(sale, shopName = "", currencySymbol = "₹")

        assertTrue(text.contains("ShopKeep"))
        assertTrue(text.contains("Payment: Digital"))
        assertTrue(text.contains("TOTAL: ₹2.00"))
        assertFalse(text.contains("Discount:"))
        assertFalse(text.contains("Customer:"))
        assertFalse(text.contains("Note:"))
    }
}
