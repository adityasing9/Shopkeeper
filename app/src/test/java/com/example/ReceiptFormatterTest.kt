package com.example

import com.example.data.PaymentMethod
import com.example.data.Sale
import com.example.data.SaleItem
import com.example.data.ShopProfile
import com.example.ui.components.Code128Encoder
import com.example.ui.components.formatReceiptText
import com.google.firebase.Timestamp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class ReceiptFormatterTest {

    @Test
    fun formatReceiptText_withCashAndChange_matchesThermalReceiptStyle() {
        val profile = ShopProfile(
            shopName = "Corner Mart",
            ownerName = "Aadi",
            currencySymbol = "$",
            shopAddress = "12 Market Street, Pune",
            shopPhone = "+91 98765 43210",
            taxId = "27AABCU9603R1ZM",
            billFooter = "THANK YOU"
        )
        val sale = Sale(
            id = "sale-1",
            receiptNumber = "SK-000123",
            items = listOf(
                SaleItem(
                    productId = "p1",
                    productName = "Chicken Soup",
                    unitPrice = 45.0,
                    quantity = 1,
                    lineTotal = 45.0
                ),
                SaleItem(
                    productId = "p2",
                    productName = "Tomato Soup",
                    unitPrice = 7.5,
                    quantity = 2,
                    lineTotal = 15.0
                )
            ),
            itemCount = 3,
            subtotal = 60.0,
            discount = 0.0,
            totalAmount = 60.0,
            cashTendered = 100.0,
            changeAmount = 40.0,
            paymentMethod = PaymentMethod.CASH.wireValue,
            customerName = "Rahul",
            createdAt = Timestamp(Date(1_700_000_000_000L))
        )

        val text = formatReceiptText(sale, profile)

        assertTrue(text.contains("RECEIPT"))
        assertTrue(text.contains("Corner Mart"))
        assertTrue(text.contains("1x Chicken Soup   $45.00"))
        assertTrue(text.contains("2x Tomato Soup   $15.00"))
        assertTrue(text.contains("TOTAL AMOUNT: $60.00"))
        assertTrue(text.contains("CASH:   $100.00"))
        assertTrue(text.contains("CHANGE: $40.00"))
        assertTrue(text.contains("THANK YOU"))
    }

    @Test
    fun formatReceiptText_withoutCashTendered_showsPaymentMethod() {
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
        assertTrue(text.contains("1x Water Bottle   ₹2.00"))
        assertTrue(text.contains("TOTAL AMOUNT: ₹2.00"))
        assertTrue(text.contains("PAYMENT: DIGITAL"))
        assertFalse(text.contains("CHANGE:"))
        assertFalse(text.contains("DISCOUNT:"))
    }

    @Test
    fun code128Encoder_producesValidStartAndStopModules() {
        val modules = Code128Encoder.encode("SK-000123")
        // Start B (11) + 9 chars (9*11) + checksum (11) + stop (13) = 134 modules
        assertTrue(modules.size == 134)
        // Starts with bar (true) and ends with bar (true)
        assertTrue(modules.first())
        assertTrue(modules.last())
    }
}
