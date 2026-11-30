package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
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
 * Formats a [Sale] into an official plain-text shop bill suitable for messaging apps and email.
 */
fun formatReceiptText(
    sale: Sale,
    profile: ShopProfile
): String = buildString {
    val cleanShop = profile.shopName.trim().ifBlank { "ShopKeep" }
    val currency = profile.currencySymbol.ifBlank { "$" }
    val status = if (sale.paymentMethodEnum() == PaymentMethod.CREDIT) "CREDIT DUE" else "PAID"

    appendLine("========================================")
    appendLine("         OFFICIAL BILL / INVOICE        ")
    appendLine("========================================")
    appendLine(cleanShop.uppercase())
    if (profile.shopAddress.isNotBlank()) appendLine(profile.shopAddress.trim())
    if (profile.shopPhone.isNotBlank()) appendLine("Tel: ${profile.shopPhone.trim()}")
    if (profile.taxId.isNotBlank()) appendLine("Tax ID / GSTIN: ${profile.taxId.trim()}")
    appendLine("----------------------------------------")
    appendLine("Bill No. : ${sale.receiptNumber}")
    appendLine("Date     : ${formatSaleTimestamp(sale.createdAt)}")
    appendLine("Payment  : ${sale.paymentMethodEnum().label} ($status)")
    appendLine("Billed To: ${sale.customerName?.trim()?.takeIf { it.isNotEmpty() } ?: "Walk-in Customer"}")
    if (profile.ownerName.isNotBlank()) appendLine("Cashier  : ${profile.ownerName.trim()}")
    appendLine("----------------------------------------")
    sale.items.forEachIndexed { index, item ->
        appendLine("${index + 1}. ${item.productName}")
        val qtyRate = "   ${item.quantity} x ${formatMoney(item.unitPrice, currency)}"
        val total = formatMoney(item.lineTotal, currency)
        appendLine("$qtyRate  =  $total")
    }
    appendLine("----------------------------------------")
    appendLine("Total Items: ${sale.itemCount.takeIf { it > 0 } ?: sale.items.sumOf { it.quantity }}")
    appendLine("Subtotal   : ${formatMoney(sale.subtotal, currency)}")
    if (sale.discount > 0.0) {
        appendLine("Discount   : -${formatMoney(sale.discount, currency)}")
    }
    appendLine("GRAND TOTAL: ${formatMoney(sale.totalAmount, currency)}")
    if (!sale.note.isNullOrBlank()) {
        appendLine("----------------------------------------")
        appendLine("Note: ${sale.note.trim()}")
    }
    appendLine("========================================")
    append(profile.billFooter.trim().ifBlank { "Thank you for your business!" })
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
 * Opens the Android share sheet with a formatted official bill copy.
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
        putExtra(Intent.EXTRA_SUBJECT, "$cleanShop Bill ${sale.receiptNumber}")
        putExtra(Intent.EXTRA_TEXT, body)
    }
    context.startActivity(Intent.createChooser(sendIntent, "Share Bill ${sale.receiptNumber}"))
}

/**
 * Launches Android's native print / Save-as-PDF dialog with an official shop invoice layout.
 */
fun printReceipt(
    context: Context,
    sale: Sale,
    profile: ShopProfile
) {
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val jobName = "ShopKeep_Bill_${sale.receiptNumber.ifBlank { "Invoice" }}"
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

        val info = PrintDocumentInfo.Builder("Bill_${sale.receiptNumber}.pdf")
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
            val renderedPages = renderInvoicePages(doc)
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }
            FileOutputStream(destination.fileDescriptor).use { out ->
                doc.writeTo(out)
            }
            callback.onWriteFinished(arrayOf(PageRange(0, (renderedPages - 1).coerceAtLeast(0))))
        } catch (e: IOException) {
            callback.onWriteFailed(e.message ?: "Failed to write bill PDF")
        } finally {
            doc.close()
            pdfDocument = null
        }
    }

    private fun renderInvoicePages(doc: PrintedPdfDocument): Int {
        val shopName = profile.shopName.trim().ifBlank { "ShopKeep" }
        val currency = profile.currencySymbol.ifBlank { "$" }
        val isCredit = sale.paymentMethodEnum() == PaymentMethod.CREDIT
        val statusText = if (isCredit) "CREDIT DUE" else "PAID"

        val outerMargin = 28f
        val innerPad = 14f

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(180, 188, 198)
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val boxFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 247, 250)
            style = Paint.Style.FILL
        }
        val headerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(232, 236, 242)
            style = Paint.Style.FILL
        }
        val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 55, 72)
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 55, 72)
            textSize = 9f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
        }
        val shopTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(17, 24, 39)
            textSize = 19f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val centerMutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(75, 85, 99)
            textSize = 10f
            textAlign = Paint.Align.CENTER
        }
        val metaLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(75, 85, 99)
            textSize = 10f
        }
        val metaValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(17, 24, 39)
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(31, 41, 55)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val tableHeaderRightPaint = Paint(tableHeaderPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val itemTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(17, 24, 39)
            textSize = 10.5f
        }
        val monoRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(17, 24, 39)
            textSize = 10f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
        val grandTotalLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(17, 24, 39)
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val grandTotalValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(17, 24, 39)
            textSize = 12.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val rowDividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(220, 225, 232)
            strokeWidth = 0.75f
        }

        var pageNumber = 0
        var page: PdfDocument.Page = doc.startPage(pageNumber)
        var canvas: Canvas = page.canvas
        var pageWidth = canvas.width.toFloat()
        var pageHeight = canvas.height.toFloat()

        var contentLeft = outerMargin + innerPad
        var contentRight = pageWidth - outerMargin - innerPad
        var contentWidth = contentRight - contentLeft
        var y = outerMargin + innerPad + 8f

        fun drawPageFrame() {
            canvas.drawRect(
                outerMargin,
                outerMargin,
                pageWidth - outerMargin,
                pageHeight - outerMargin,
                borderPaint
            )
        }

        fun drawTableHeader() {
            val colIdxX = contentLeft + 6f
            val colNameX = contentLeft + 26f
            val colQtyX = contentRight - 148f
            val colRateX = contentRight - 80f
            val colAmtX = contentRight - 6f

            canvas.drawRect(contentLeft, y, contentRight, y + 20f, headerFillPaint)
            canvas.drawRect(contentLeft, y, contentRight, y + 20f, borderPaint)
            val textY = y + 13.5f
            canvas.drawText("#", colIdxX, textY, tableHeaderPaint)
            canvas.drawText("ITEM DESCRIPTION", colNameX, textY, tableHeaderPaint)
            canvas.drawText("QTY", colQtyX, textY, tableHeaderRightPaint)
            canvas.drawText("RATE", colRateX, textY, tableHeaderRightPaint)
            canvas.drawText("AMOUNT", colAmtX, textY, tableHeaderRightPaint)
            y += 20f
        }

        fun startNextPage(withTableHeader: Boolean) {
            doc.finishPage(page)
            pageNumber++
            page = doc.startPage(pageNumber)
            canvas = page.canvas
            pageWidth = canvas.width.toFloat()
            pageHeight = canvas.height.toFloat()
            contentLeft = outerMargin + innerPad
            contentRight = pageWidth - outerMargin - innerPad
            contentWidth = contentRight - contentLeft
            drawPageFrame()
            y = outerMargin + innerPad + 12f
            canvas.drawText(
                "$shopName  •  Bill ${sale.receiptNumber} (cont.)",
                contentLeft,
                y,
                metaLabelPaint
            )
            y += 14f
            if (withTableHeader) {
                drawTableHeader()
            }
        }

        fun ensureSpace(neededHeight: Float, withTableHeaderOnBreak: Boolean = false) {
            if (y + neededHeight > pageHeight - outerMargin - innerPad) {
                startNextPage(withTableHeaderOnBreak)
            }
        }

        drawPageFrame()

        // 1. Official Bill Badge + Shop Header
        val centerX = pageWidth / 2f
        val badgeRect = RectF(centerX - 72f, y - 6f, centerX + 72f, y + 12f)
        canvas.drawRoundRect(badgeRect, 4f, 4f, boxFillPaint)
        canvas.drawRoundRect(badgeRect, 4f, 4f, badgeStrokePaint)
        canvas.drawText("OFFICIAL BILL", centerX, y + 6.5f, badgeTextPaint)
        y += 30f

        canvas.drawText(shopName, centerX, y, shopTitlePaint)
        y += 15f

        if (profile.shopAddress.isNotBlank()) {
            canvas.drawText(profile.shopAddress.trim(), centerX, y, centerMutedPaint)
            y += 13f
        }
        val contactParts = buildList {
            if (profile.shopPhone.isNotBlank()) add("Tel: ${profile.shopPhone.trim()}")
            if (profile.taxId.isNotBlank()) add("Tax ID: ${profile.taxId.trim()}")
        }
        if (contactParts.isNotEmpty()) {
            canvas.drawText(contactParts.joinToString("   |   "), centerX, y, centerMutedPaint)
            y += 13f
        }
        y += 6f

        // 2. Two-column Invoice Metadata Box
        val metaBoxHeight = if (profile.ownerName.isNotBlank()) 56f else 42f
        canvas.drawRect(contentLeft, y, contentRight, y + metaBoxHeight, boxFillPaint)
        canvas.drawRect(contentLeft, y, contentRight, y + metaBoxHeight, borderPaint)

        val midX = contentLeft + contentWidth * 0.52f
        val leftPad = contentLeft + 8f
        val rightColX = midX + 8f
        var metaY = y + 14f

        canvas.drawText("Bill No.: ", leftPad, metaY, metaLabelPaint)
        canvas.drawText(sale.receiptNumber, leftPad + 48f, metaY, metaValuePaint)
        canvas.drawText("Billed To: ", rightColX, metaY, metaLabelPaint)
        canvas.drawText(
            clipTextToWidth(
                sale.customerName?.trim()?.takeIf { it.isNotEmpty() } ?: "Walk-in Customer",
                metaValuePaint,
                contentRight - rightColX - 58f
            ),
            rightColX + 52f,
            metaY,
            metaValuePaint
        )

        metaY += 15f
        canvas.drawText("Date: ", leftPad, metaY, metaLabelPaint)
        canvas.drawText(formatSaleTimestamp(sale.createdAt), leftPad + 48f, metaY, metaValuePaint)
        canvas.drawText("Payment: ", rightColX, metaY, metaLabelPaint)
        canvas.drawText("${sale.paymentMethodEnum().label} ($statusText)", rightColX + 52f, metaY, metaValuePaint)

        if (profile.ownerName.isNotBlank()) {
            metaY += 15f
            canvas.drawText("Cashier: ", leftPad, metaY, metaLabelPaint)
            canvas.drawText(profile.ownerName.trim(), leftPad + 48f, metaY, metaValuePaint)
        }
        y += metaBoxHeight + 12f

        // 3. Itemized Table
        drawTableHeader()
        val colIdxX = contentLeft + 6f
        val colNameX = contentLeft + 26f
        val colQtyX = contentRight - 148f
        val colRateX = contentRight - 80f
        val colAmtX = contentRight - 6f
        val maxNameWidth = (colQtyX - 30f) - colNameX

        sale.items.forEachIndexed { index, item ->
            val rowHeight = 22f
            ensureSpace(rowHeight, withTableHeaderOnBreak = true)
            val rowTextY = y + 14.5f
            canvas.drawText("${index + 1}", colIdxX, rowTextY, itemTextPaint)
            canvas.drawText(
                clipTextToWidth(item.productName, itemTextPaint, maxNameWidth),
                colNameX,
                rowTextY,
                itemTextPaint
            )
            canvas.drawText(item.quantity.toString(), colQtyX, rowTextY, monoRightPaint)
            canvas.drawText(formatMoney(item.unitPrice, currency), colRateX, rowTextY, monoRightPaint)
            canvas.drawText(formatMoney(item.lineTotal, currency), colAmtX, rowTextY, monoRightPaint)

            y += rowHeight
            canvas.drawLine(contentLeft, y, contentRight, y, rowDividerPaint)
        }

        y += 10f

        // 4. Summary & Totals Box (right-aligned)
        val summaryHeight = if (sale.discount > 0.0) 80f else 62f
        ensureSpace(summaryHeight + 64f, withTableHeaderOnBreak = false)

        val summaryLeft = contentRight - 210f
        val summaryValX = contentRight - 8f
        val summaryLabelX = summaryLeft + 8f

        val totalQty = sale.itemCount.takeIf { it > 0L } ?: sale.items.sumOf { it.quantity }
        canvas.drawText("Total Qty: $totalQty", contentLeft, y + 14f, metaLabelPaint)

        canvas.drawText("Subtotal", summaryLabelX, y + 14f, metaLabelPaint)
        canvas.drawText(formatMoney(sale.subtotal, currency), summaryValX, y + 14f, monoRightPaint)
        y += 18f

        if (sale.discount > 0.0) {
            canvas.drawText("Discount", summaryLabelX, y + 14f, metaLabelPaint)
            canvas.drawText("-${formatMoney(sale.discount, currency)}", summaryValX, y + 14f, monoRightPaint)
            y += 18f
        }

        // Grand Total highlight bar
        canvas.drawRect(summaryLeft, y + 2f, contentRight, y + 28f, headerFillPaint)
        canvas.drawRect(summaryLeft, y + 2f, contentRight, y + 28f, borderPaint)
        canvas.drawText("GRAND TOTAL", summaryLabelX, y + 19f, grandTotalLabelPaint)
        canvas.drawText(formatMoney(sale.totalAmount, currency), summaryValX, y + 19f, grandTotalValuePaint)
        y += 40f

        // 5. Note & Official Footer
        if (!sale.note.isNullOrBlank()) {
            ensureSpace(26f)
            canvas.drawText("Note: ${sale.note.trim()}", contentLeft, y, metaLabelPaint)
            y += 18f
        }

        ensureSpace(50f)
        canvas.drawLine(contentLeft, y, contentRight, y, rowDividerPaint)
        y += 22f

        val sigLineStart = contentRight - 140f
        canvas.drawLine(sigLineStart, y, contentRight, y, borderPaint)
        canvas.drawText("Authorized Signatory", sigLineStart + 22f, y + 12f, metaLabelPaint)

        val footerText = profile.billFooter.trim().ifBlank { "Thank you for your business!" }
        canvas.drawText(footerText, contentLeft, y, metaValuePaint)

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
