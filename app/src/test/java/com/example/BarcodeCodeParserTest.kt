package com.example

import com.example.data.BarcodeCodeParser
import com.example.data.Product
import com.example.data.ProductCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeCodeParserTest {

    @Test
    fun parsePlainBarcode_returnsTrimmedCode() {
        val result = BarcodeCodeParser.parse("  8901234567890  ")
        assertNotNull(result)
        assertEquals("8901234567890", result?.code)
        assertEquals("8901234567890", result?.rawValue)
    }

    @Test
    fun parseBlankInput_returnsNull() {
        assertNull(BarcodeCodeParser.parse("   "))
        assertNull(BarcodeCodeParser.parse(""))
    }

    @Test
    fun parseJsonQr_extractsProductFields() {
        val json = """{"sku":"MILK-01","name":"Fresh Milk","price":4.5,"cost":3.0,"unit":"ltr","category":"Beverages"}"""
        val result = BarcodeCodeParser.parse(json)
        assertNotNull(result)
        assertEquals("MILK-01", result?.code)
        assertEquals("Fresh Milk", result?.suggestedName)
        assertEquals(4.5, result?.suggestedSellingPrice ?: 0.0, 0.001)
        assertEquals(3.0, result?.suggestedCostPrice ?: 0.0, 0.001)
        assertEquals("ltr", result?.suggestedUnit)
        assertEquals(ProductCategory.BEVERAGES, result?.suggestedCategory)
    }

    @Test
    fun parseUriQr_extractsQueryParams() {
        val uri = "shopkeep://item?sku=TEA-01&name=Green+Tea&price=3.5&unit=box"
        val result = BarcodeCodeParser.parse(uri)
        assertNotNull(result)
        assertEquals("TEA-01", result?.code)
        assertEquals("Green Tea", result?.suggestedName)
        assertEquals(3.5, result?.suggestedSellingPrice ?: 0.0, 0.001)
        assertEquals("box", result?.suggestedUnit)
    }

    @Test
    fun parsePrefixedCode_stripsPrefix() {
        val result = BarcodeCodeParser.parse("SKU: MILK-001")
        assertNotNull(result)
        assertEquals("MILK-001", result?.code)
    }

    @Test
    fun parseOverlongCode_truncatesToMaxLength() {
        val longCode = "A".repeat(45)
        val result = BarcodeCodeParser.parse(longCode)
        assertNotNull(result)
        assertEquals(32, result?.code?.length)
        assertTrue(result?.wasTruncated == true)
    }

    @Test
    fun findProductByCode_matchesExactCaseInsensitiveAndUpcEanZeroEquivalence() {
        val products = listOf(
            Product(id = "doc-1", name = "Milk", sku = "MILK-01"),
            Product(id = "doc-2", name = "Soda", sku = "012345678905")
        )

        val exact = BarcodeCodeParser.findProductByCode(products, "milk-01")
        assertEquals("doc-1", exact?.id)

        val ean13Equiv = BarcodeCodeParser.findProductByCode(products, "0012345678905")
        assertEquals("doc-2", ean13Equiv?.id)

        val docFallback = BarcodeCodeParser.findProductByCode(products, "doc-1")
        assertEquals("doc-1", docFallback?.id)

        val missing = BarcodeCodeParser.findProductByCode(products, "UNKNOWN-999")
        assertNull(missing)
    }
}
