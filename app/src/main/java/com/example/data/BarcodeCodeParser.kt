package com.example.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets

const val MAX_SKU_LENGTH = 32

data class ScannedProductPayload(
    val code: String,
    val rawValue: String,
    val wasTruncated: Boolean = false,
    val suggestedName: String? = null,
    val suggestedSellingPrice: Double? = null,
    val suggestedCostPrice: Double? = null,
    val suggestedUnit: String? = null,
    val suggestedCategory: ProductCategory? = null
)

object BarcodeCodeParser {

    private val prefixRegex = Regex("^(sku|barcode|code|ean|upc)\\s*[:=]\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val jsonStringFieldRegex = Regex("\"([a-zA-Z0-9_]+)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
    private val jsonNumberFieldRegex = Regex("\"([a-zA-Z0-9_]+)\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")

    fun parse(rawInput: String): ScannedProductPayload? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        // 1. JSON QR payload (e.g. {"sku":"MILK-01","name":"Milk","price":4.5})
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            parseJsonPayload(trimmed)?.let { return it }
        }

        // 2. URI / Deep-link QR payload (e.g. shopkeep://item?sku=TEA-01&name=Green+Tea&price=3.5)
        if (trimmed.contains("://") && trimmed.indexOf("://") in 1..16) {
            parseUriPayload(trimmed)?.let { return it }
        }

        // 3. Explicit prefix (e.g. "SKU:MILK-001" or "BARCODE:8901234567890")
        prefixRegex.matchEntire(trimmed)?.let { match ->
            val extracted = match.groupValues[2].trim()
            if (extracted.isNotEmpty()) {
                return buildSimplePayload(extracted, trimmed)
            }
        }

        // 4. Plain barcode or plain-text QR string
        return buildSimplePayload(trimmed, trimmed)
    }

    fun findProductByCode(products: List<Product>, rawInput: String): Product? {
        val parsed = parse(rawInput) ?: return null
        val target = parsed.code.trim()
        if (target.isEmpty()) return null

        // Exact SKU match (case-insensitive)
        products.firstOrNull { product ->
            product.sku.isNotBlank() && product.sku.trim().equals(target, ignoreCase = true)
        }?.let { return it }

        // Numeric EAN-13 / UPC-A leading-zero equivalence (e.g. 012345678905 == 0012345678905)
        if (target.length >= 6 && target.all(Char::isDigit)) {
            val strippedTarget = target.trimStart('0')
            if (strippedTarget.isNotEmpty()) {
                products.firstOrNull { product ->
                    val sku = product.sku.trim()
                    sku.length >= 6 && sku.all(Char::isDigit) && sku.trimStart('0') == strippedTarget
                }?.let { return it }
            }
        }

        // Fallback: match Firestore document ID if QR code encodes product.id
        return products.firstOrNull { product ->
            product.id.isNotBlank() && product.id == parsed.rawValue.trim()
        }
    }

    private fun buildSimplePayload(candidateCode: String, rawInput: String): ScannedProductPayload {
        val clean = candidateCode.trim()
        val truncated = clean.length > MAX_SKU_LENGTH
        return ScannedProductPayload(
            code = clean.take(MAX_SKU_LENGTH),
            rawValue = rawInput,
            wasTruncated = truncated
        )
    }

    private fun parseJsonPayload(json: String): ScannedProductPayload? {
        val strings = mutableMapOf<String, String>()
        for (match in jsonStringFieldRegex.findAll(json)) {
            val key = match.groupValues[1].lowercase()
            val value = match.groupValues[2]
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .trim()
            if (value.isNotEmpty()) strings[key] = value
        }

        val numbers = mutableMapOf<String, Double>()
        for (match in jsonNumberFieldRegex.findAll(json)) {
            val key = match.groupValues[1].lowercase()
            match.groupValues[2].toDoubleOrNull()?.let { numbers[key] = it }
        }

        val rawCode = strings["sku"] ?: strings["barcode"] ?: strings["code"] ?: strings["id"]
            ?: return null
        val truncated = rawCode.length > MAX_SKU_LENGTH

        return ScannedProductPayload(
            code = rawCode.take(MAX_SKU_LENGTH),
            rawValue = json,
            wasTruncated = truncated,
            suggestedName = strings["name"] ?: strings["title"],
            suggestedSellingPrice = numbers["price"] ?: numbers["sellingprice"] ?: numbers["selling_price"],
            suggestedCostPrice = numbers["cost"] ?: numbers["costprice"] ?: numbers["cost_price"],
            suggestedUnit = strings["unit"],
            suggestedCategory = strings["category"]?.let { ProductCategory.fromRaw(it) }
        )
    }

    private fun parseUriPayload(uri: String): ScannedProductPayload? {
        val queryStart = uri.indexOf('?')
        val queryParams = mutableMapOf<String, String>()
        if (queryStart >= 0 && queryStart + 1 < uri.length) {
            val query = uri.substring(queryStart + 1).substringBefore('#')
            query.split('&').forEach { pair ->
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val k = decodeQueryComponent(pair.substring(0, eq)).lowercase()
                    val v = decodeQueryComponent(pair.substring(eq + 1)).trim()
                    if (v.isNotEmpty()) queryParams[k] = v
                }
            }
        }

        val pathPart = (if (queryStart >= 0) uri.substring(0, queryStart) else uri)
            .substringAfter("://")
            .substringAfter('/', missingDelimiterValue = "")
            .trimEnd('/')
        val lastSegment = pathPart.substringAfterLast('/', missingDelimiterValue = "").trim()

        val rawCode = queryParams["sku"]
            ?: queryParams["barcode"]
            ?: queryParams["code"]
            ?: lastSegment.takeIf { it.isNotEmpty() && !it.contains('.') }
            ?: return null

        val truncated = rawCode.length > MAX_SKU_LENGTH
        return ScannedProductPayload(
            code = rawCode.take(MAX_SKU_LENGTH),
            rawValue = uri,
            wasTruncated = truncated,
            suggestedName = queryParams["name"] ?: queryParams["title"],
            suggestedSellingPrice = (queryParams["price"] ?: queryParams["sellingprice"])?.toDoubleOrNull(),
            suggestedCostPrice = (queryParams["cost"] ?: queryParams["costprice"])?.toDoubleOrNull(),
            suggestedUnit = queryParams["unit"],
            suggestedCategory = queryParams["category"]?.let { ProductCategory.fromRaw(it) }
        )
    }

    private fun decodeQueryComponent(value: String): String = try {
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
    } catch (_: Exception) {
        value
    }
}
