package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import com.example.data.PaymentMethod
import com.example.data.Sale
import com.example.data.ShopProfile
import java.io.FileOutputStream
import java.io.IOException

/**
 * Formats a [Sale] into a classic thermal-style plain-text receipt for messaging apps and email.
 */
fun formatReceiptText(
    sale: Sale,
    profile: ShopProfile
): String = buildString {
    val cleanShop = profile.shopName.trim().ifBlank { "ShopKeep" }
    val currency = profile.currencySymbol.ifBlank { "$" }

    appendLine("--------------------------------")
    appendLine("            RECEIPT             ")
    appendLine("--------------------------------")
    appendLine(cleanShop)
    if (profile.shopAddress.isNotBlank()) appendLine(profile.shopAddress.trim())
    if (profile.shopPhone.isNotBlank()) appendLine("Tel: ${profile.shopPhone.trim()}")
    if (profile.taxId.isNotBlank()) appendLine("Tax ID: ${profile.taxId.trim()}")
    appendLine("${sale.receiptNumber} • ${formatSaleTimestamp(sale.createdAt)}")
    if (!sale.customerName.isNullOrBlank()) {
        appendLine("Customer: ${sale.customerName.trim()}")
    }
    appendLine("--------------------------------")
    sale.items.forEach { item ->
        appendLine("${item.quantity}x ${item.productName}   ${formatMoney(item.lineTotal, currency)}")
    }
    appendLine("--------------------------------")
    if (sale.discount > 0.0) {
        appendLine("SUBTOTAL: ${formatMoney(sale.subtotal, currency)}")
        appendLine("DISCOUNT: -${formatMoney(sale.discount, currency)}")
    }
    appendLine("TOTAL AMOUNT: ${formatMoney(sale.totalAmount, currency)}")
    appendLine("--------------------------------")
    if (sale.paymentMethodEnum() == PaymentMethod.CASH && sale.cashTendered > 0.0) {
        appendLine("CASH:   ${formatMoney(sale.cashTendered, currency)}")
        appendLine("CHANGE: ${formatMoney(sale.changeAmount, currency)}")
    } else {
        appendLine("PAYMENT: ${sale.paymentMethodEnum().label.uppercase()}")
    }
    if (!sale.note.isNullOrBlank()) {
        appendLine("Note: ${sale.note.trim()}")
    }
    appendLine("--------------------------------")
    append(profile.billFooter.trim().ifBlank { "THANK YOU" })
}

/**
 * Convenience overload for callers that only have shop name and currency symbol.
 */
fun formatReceiptText(
    sale: Sale,
    shopName: String,
    currencySymbol: String
): String = formatReceiptText(
    sale = sale,
    profile = ShopProfile(
        shopName = shopName,
        ownerName = "",
        currencySymbol = currencySymbol
    )
)

/**
 * Opens the Android share sheet with a formatted plain-text receipt.
 */
fun shareReceiptText(
    context: Context,
    sale: Sale,
    profile: ShopProfile
) {
    val cleanShop = profile.shopName.trim().ifBlank { "ShopKeep" }
    val body = formatReceiptText(sale, profile)
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "$cleanShop Receipt ${sale.receiptNumber}")
        putExtra(Intent.EXTRA_TEXT, body)
    }
    context.startActivity(Intent.createChooser(sendIntent, "Share Receipt ${sale.receiptNumber}"))
}

/**
 * Launches Android's native print / Save-as-PDF dialog with a classic thermal POS receipt layout.
 */
fun printReceipt(
    context: Context,
    sale: Sale,
    profile: ShopProfile
) {
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val jobName = "ShopKeep_Receipt_${sale.receiptNumber.ifBlank { "Bill" }}"
    val adapter = ReceiptPrintDocumentAdapter(
        context = context,
        sale = sale,
        profile = profile
    )
    printManager.print(jobName, adapter, PrintAttributes.Builder().build())
}

private class ReceiptPrintDocumentAdapter(
    private val context: Context,
    private val sale: Sale,
    private val profile: ShopProfile
) : PrintDocumentAdapter() {

    private var pdfDocument: PrintedPdfDocument? = null
    private var printAttributes: PrintAttributes? = null

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        printAttributes = newAttributes
        pdfDocument = PrintedPdfDocument(context, newAttributes)

        val info = PrintDocumentInfo.Builder("Receipt_${sale.receiptNumber}.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        val doc = pdfDocument ?: PrintedPdfDocument(context, printAttributes ?: PrintAttributes.Builder().build())
        try {
            val renderedPages = renderThermalReceiptPages(doc)
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }
            FileOutputStream(destination.fileDescriptor).use { out ->
                doc.writeTo(out)
            }
            callback.onWriteFinished(arrayOf(PageRange(0, (renderedPages - 1).coerceAtLeast(0))))
        } catch (e: IOException) {
            callback.onWriteFailed(e.message ?: "Failed to write receipt PDF")
        } finally {
            doc.close()
            pdfDocument = null
        }
    }

    private fun renderThermalReceiptPages(doc: PrintedPdfDocument): Int {
        val shopName = profile.shopName.trim().ifBlank { "ShopKeep" }
        val currency = profile.currencySymbol.ifBlank { "$" }

        val paperBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(252, 252, 253)
            style = Paint.Style.FILL
        }
        val paperBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(210, 214, 220)
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 118, 129)
            style = Paint.Style.STROKE
            strokeWidth = 1f
            pathEffect = DashPathEffect(floatArrayOf(4f, 3.5f), 0f)
        }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(31, 35, 40)
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
        }
        val shopNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(31, 35, 40)
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val centerMutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(95, 103, 113)
            textSize = 9f
            textAlign = Paint.Align.CENTER
        }
        val itemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(55, 62, 71)
            textSize = 10.5f
        }
        val monoRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(55, 62, 71)
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
        val boldLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 28, 32)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 28, 32)
            textSize = 11.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val mutedLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(95, 103, 113)
            textSize = 10f
        }
        val mutedRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(95, 103, 113)
            textSize = 10f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
        val thankYouPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(31, 35, 40)
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.06f
        }
        val barcodePaint = Paint().apply {
            color = Color.rgb(31, 35, 40)
            style = Paint.Style.FILL
            isAntiAlias = false
        }

        var pageNumber = 0
        var page: PdfDocument.Page = doc.startPage(pageNumber)
        var canvas: Canvas = page.canvas
        var pageWidth = canvas.width.toFloat()
        var pageHeight = canvas.height.toFloat()

        val receiptWidth = minOf(280f, pageWidth - 32f)
        val paperLeft = (pageWidth - receiptWidth) / 2f
        val paperRight = paperLeft + receiptWidth
        val paperTop = 28f
        val contentLeft = paperLeft + 18f
        val contentRight = paperRight - 18f
        val centerX = pageWidth / 2f
        var y = paperTop + 18f

        fun drawPaperBackground(bottomY: Float, serrated: Boolean) {
            val path = Path().apply {
                moveTo(paperLeft, paperTop)
                lineTo(paperRight, paperTop)
                lineTo(paperRight, bottomY)
                if (serrated) {
                    val toothWidth = 10f
                    val toothHeight = 5f
                    var x = paperRight
                    while (x > paperLeft + 1f) {
                        val nextX = (x - toothWidth).coerceAtLeast(paperLeft)
                        val midX = (x + nextX) / 2f
                        lineTo(midX, bottomY - toothHeight)
                        lineTo(nextX, bottomY)
                        x = nextX
                    }
                } else {
                    lineTo(paperLeft, bottomY)
                }
                close()
            }
            canvas.drawPath(path, paperBgPaint)
            canvas.drawPath(path, paperBorderPaint)
        }

        // First pass on single/current page: compute if we need multi-page
        fun drawDoubleDashed(yPos: Float) {
            canvas.drawLine(contentLeft, yPos, contentRight, yPos, dashedPaint)
            canvas.drawLine(contentLeft, yPos + 5f, contentRight, yPos + 5f, dashedPaint)
        }

        fun drawSingleDashed(yPos: Float) {
            canvas.drawLine(contentLeft, yPos, contentRight, yPos, dashedPaint)
        }

        // Draw tall paper background for full page first, then clip/finish cleanly
        // Wait: drawing the receipt content on a clean white background box after measuring or per-page
        // For clean rendering without two passes, draw a full-page thermal strip per page:
        val maxContentBottom = pageHeight - 34f
        drawPaperBackground(maxContentBottom, serrated = true)

        fun startNextPage() {
            doc.finishPage(page)
            pageNumber++
            page = doc.startPage(pageNumber)
            canvas = page.canvas
            pageWidth = canvas.width.toFloat()
            pageHeight = canvas.height.toFloat()
            drawPaperBackground(pageHeight - 34f, serrated = true)
            y = paperTop + 20f
            canvas.drawText("$shopName • ${sale.receiptNumber} (cont.)", centerX, y, centerMutedPaint)
            y += 16f
            drawSingleDashed(y)
            y += 14f
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > maxContentBottom - 14f) {
                startNextPage()
            }
        }

        // 1. Top double dashed line + RECEIPT title + double dashed line
        drawDoubleDashed(y)
        y += 26f
        canvas.drawText("RECEIPT", centerX, y, headingPaint)
        y += 14f
        drawDoubleDashed(y)
        y += 18f

        // Shop name & optional details
        canvas.drawText(shopName, centerX, y, shopNamePaint)
        y += 12f
        if (profile.shopAddress.isNotBlank()) {
            canvas.drawText(profile.shopAddress.trim(), centerX, y, centerMutedPaint)
            y += 11f
        }
        val contact = listOfNotNull(
            profile.shopPhone.trim().takeIf { it.isNotEmpty() },
            profile.taxId.trim().takeIf { it.isNotEmpty() }?.let { "Tax ID: $it" }
        ).joinToString(" • ")
        if (contact.isNotEmpty()) {
            canvas.drawText(contact, centerX, y, centerMutedPaint)
            y += 11f
        }
        canvas.drawText("${sale.receiptNumber}  •  ${formatSaleTimestamp(sale.createdAt)}", centerX, y, centerMutedPaint)
        y += 10f
        if (!sale.customerName.isNullOrBlank()) {
            canvas.drawText("Customer: ${sale.customerName.trim()}", centerX, y, centerMutedPaint)
            y += 11f
        }
        drawSingleDashed(y)
        y += 16f

        // 2. Item rows: "1x Chicken Soup       $ 45.00"
        val maxItemWidth = (contentRight - contentLeft) - 72f
        sale.items.forEach { item ->
            ensureSpace(18f)
            val label = "${item.quantity}x ${item.productName}"
            canvas.drawText(clipTextToWidth(label, itemPaint, maxItemWidth), contentLeft, y, itemPaint)
            canvas.drawText(formatMoney(item.lineTotal, currency), contentRight, y, monoRightPaint)
            y += 16f
        }

        y += 2f
        ensureSpace(90f)
        drawSingleDashed(y)
        y += 16f

        // 3. Subtotal / Discount / TOTAL AMOUNT
        if (sale.discount > 0.0) {
            canvas.drawText("SUBTOTAL", contentLeft, y, mutedLeftPaint)
            canvas.drawText(formatMoney(sale.subtotal, currency), contentRight, y, mutedRightPaint)
            y += 14f
            canvas.drawText("DISCOUNT", contentLeft, y, mutedLeftPaint)
            canvas.drawText("-${formatMoney(sale.discount, currency)}", contentRight, y, mutedRightPaint)
            y += 15f
        }

        canvas.drawText("TOTAL AMOUNT", contentLeft, y, boldLeftPaint)
        canvas.drawText(formatMoney(sale.totalAmount, currency), contentRight, y, boldRightPaint)
        y += 10f
        drawSingleDashed(y)
        y += 16f

        // 4. CASH / CHANGE or Payment Method
        if (sale.paymentMethodEnum() == PaymentMethod.CASH && sale.cashTendered > 0.0) {
            canvas.drawText("CASH", contentLeft, y, mutedLeftPaint)
            canvas.drawText(formatMoney(sale.cashTendered, currency), contentRight, y, mutedRightPaint)
            y += 14f
            canvas.drawText("CHANGE", contentLeft, y, mutedLeftPaint)
            canvas.drawText(formatMoney(sale.changeAmount, currency), contentRight, y, mutedRightPaint)
            y += 10f
        } else {
            canvas.drawText("PAYMENT", contentLeft, y, mutedLeftPaint)
            canvas.drawText(sale.paymentMethodEnum().label.uppercase(), contentRight, y, mutedRightPaint)
            y += 10f
        }

        if (!sale.note.isNullOrBlank()) {
            y += 4f
            canvas.drawText(
                clipTextToWidth("Note: ${sale.note.trim()}", mutedLeftPaint, contentRight - contentLeft),
                contentLeft,
                y,
                mutedLeftPaint
            )
            y += 10f
        }

        drawSingleDashed(y)
        y += 24f

        // 5. THANK YOU + Barcode
        ensureSpace(88f)
        val footerHeading = profile.billFooter.trim()
            .takeIf { it.isNotEmpty() && !it.equals("Thank you for your business!", ignoreCase = true) }
            ?: "THANK YOU"
        canvas.drawText(footerHeading.uppercase(), centerX, y, thankYouPaint)
        y += 14f
        drawSingleDashed(y)
        y += 14f

        val barcodeWidth = (contentRight - contentLeft) * 0.86f
        val barcodeLeft = centerX - barcodeWidth / 2f
        val barcodeHeight = 32f
        drawReceiptBarcodeOnPdfCanvas(
            canvas = canvas,
            code = sale.receiptNumber.ifBlank { "SK-000000" },
            left = barcodeLeft,
            top = y,
            width = barcodeWidth,
            height = barcodeHeight,
            paint = barcodePaint
        )
        y += barcodeHeight + 11f
        canvas.drawText(sale.receiptNumber, centerX, y, centerMutedPaint)

        doc.finishPage(page)
        return pageNumber + 1
    }

    private fun clipTextToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 10f || paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
            end--
        }
        return text.substring(0, end) + ellipsis
    }
}
