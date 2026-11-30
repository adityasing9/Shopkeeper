package com.example

import com.example.data.PaymentMethod
import com.example.data.Sale
import com.example.data.SaleItem
import com.example.data.ShopProfile
import com.example.ui.components.formatReceiptText
import com.google.firebase.Timestamp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class ReceiptFormatterTest {

    @Test
    fun formatReceiptText_withOfficialProfile_includesBusinessHeaderAndTotals() {
        val profile = ShopProfile(
            shopName = "Corner Mart",
            ownerName = "Aadi",
            currencySymbol = "$",
            shopAddress = "12 Market Street, Pune",
            shopPhone = "+91 98765 43210",
            taxId = "27AABCU9603R1ZM",
            billFooter = "Goods once sold cannot be returned."
        )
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

        val text = formatReceiptText(sale, profile)

        assertTrue(text.contains("OFFICIAL BILL / INVOICE"))
        assertTrue(text.contains("CORNER MART"))
        assertTrue(text.contains("12 Market Street, Pune"))
        assertTrue(text.contains("Tel: +91 98765 43210"))
        assertTrue(text.contains("Tax ID / GSTIN: 27AABCU9603R1ZM"))
        assertTrue(text.contains("Bill No. : SK-000123"))
        assertTrue(text.contains("Payment  : Cash (PAID)"))
        assertTrue(text.contains("Billed To: Rahul"))
        assertTrue(text.contains("Cashier  : Aadi"))
        assertTrue(text.contains("1. Organic Milk"))
        assertTrue(text.contains("2 x $4.50  =  $9.00"))
        assertTrue(text.contains("Subtotal   : $12.00"))
        assertTrue(text.contains("Discount   : -$1.50"))
        assertTrue(text.contains("GRAND TOTAL: $10.50"))
        assertTrue(text.contains("Note: Leave at counter"))
        assertTrue(text.contains("Goods once sold cannot be returned."))
    }

    @Test
    fun formatReceiptText_omitsOptionalFieldsWhenAbsent() {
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
            paymentMethod = PaymentMethod.CREDIT.wireValue,
            createdAt = Timestamp(Date(1_700_000_000_000L))
        )

        val text = formatReceiptText(sale, shopName = "", currencySymbol = "₹")

        assertTrue(text.contains("SHOPKEEP"))
        assertTrue(text.contains("Payment  : Credit Tab (CREDIT DUE)"))
        assertTrue(text.contains("Billed To: Walk-in Customer"))
        assertTrue(text.contains("GRAND TOTAL: ₹2.00"))
        assertFalse(text.contains("Discount"))
        assertFalse(text.contains("Tax ID"))
        assertFalse(text.contains("Note:"))
    }
}
