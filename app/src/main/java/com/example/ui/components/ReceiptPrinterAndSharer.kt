package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import com.example.data.Sale
import java.io.FileOutputStream
import java.io.IOException

/**
 * Formats a [Sale] into a clean plain-text receipt suitable for messaging apps and email.
 */
fun formatReceiptText(
    sale: Sale,
    shopName: String,
    currencySymbol: String
): String = buildString {
    val cleanShop = shopName.trim().ifBlank { "ShopKeep" }
    appendLine(cleanShop)
    appendLine("Receipt: ${sale.receiptNumber}")
    appendLine("Date: ${formatSaleTimestamp(sale.createdAt)}")
    appendLine("Payment: ${sale.paymentMethodEnum().label}")
    if (!sale.customerName.isNullOrBlank()) {
        appendLine("Customer: ${sale.customerName.trim()}")
    }
    appendLine("--------------------------------")
    sale.items.forEach { item ->
        appendLine(item.productName)
        val left = "  ${item.quantity} x ${formatMoney(item.unitPrice, currencySymbol)}"
        val right = formatMoney(item.lineTotal, currencySymbol)
        appendLine("$left  =  $right")
    }
    appendLine("--------------------------------")
    appendLine("Subtotal: ${formatMoney(sale.subtotal, currencySymbol)}")
    if (sale.discount > 0.0) {
        appendLine("Discount: -${formatMoney(sale.discount, currencySymbol)}")
    }
    appendLine("TOTAL: ${formatMoney(sale.totalAmount, currencySymbol)}")
    if (!sale.note.isNullOrBlank()) {
        appendLine()
        appendLine("Note: ${sale.note.trim()}")
    }
    appendLine()
    append("Thank you for shopping with $cleanShop!")
}

/**
 * Opens the Android share sheet with a formatted plain-text copy of the receipt.
 */
fun shareReceiptText(
    context: Context,
    sale: Sale,
    shopName: String,
    currencySymbol: String
) {
    val cleanShop = shopName.trim().ifBlank { "ShopKeep" }
    val body = formatReceiptText(sale, cleanShop, currencySymbol)
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "$cleanShop Receipt ${sale.receiptNumber}")
        putExtra(Intent.EXTRA_TEXT, body)
    }
    val chooser = Intent.createChooser(sendIntent, "Share Receipt ${sale.receiptNumber}")
    context.startActivity(chooser)
}

/**
 * Launches Android's native print / Save-as-PDF dialog for the given [Sale].
 */
fun printReceipt(
    context: Context,
    sale: Sale,
    shopName: String,
    currencySymbol: String
) {
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val jobName = "ShopKeep_${sale.receiptNumber.ifBlank { "Receipt" }}"
    val adapter = ReceiptPrintDocumentAdapter(
        context = context,
        sale = sale,
        shopName = shopName.trim().ifBlank { "ShopKeep" },
        currencySymbol = currencySymbol
    )
    printManager.print(jobName, adapter, PrintAttributes.Builder().build())
}

private class ReceiptPrintDocumentAdapter(
    private val context: Context,
    private val sale: Sale,
    private val shopName: String,
    private val currencySymbol: String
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
            val renderedPages = renderReceiptPages(doc)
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

    private fun renderReceiptPages(doc: PrintedPdfDocument): Int {
        val margin = 36f
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 11f
            textAlign = Paint.Align.CENTER
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 11.5f
        }
        val boldLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 10.5f
        }
        val rightMonoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
        val totalMonoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 13.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.LTGRAY
            strokeWidth = 1f
        }

        var pageNumber = 0
        var page: PdfDocument.Page = doc.startPage(pageNumber)
        var canvas: Canvas = page.canvas
        var pageWidth = canvas.width.toFloat()
        var pageHeight = canvas.height.toFloat()
        var y = margin + 16f

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > pageHeight - margin) {
                doc.finishPage(page)
                pageNumber++
                page = doc.startPage(pageNumber)
                canvas = page.canvas
                pageWidth = canvas.width.toFloat()
                pageHeight = canvas.height.toFloat()
                y = margin + 16f
            }
        }

        fun drawDivider() {
            ensureSpace(14f)
            canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
            y += 14f
        }

        // Header
        val centerX = pageWidth / 2f
        canvas.drawText(shopName, centerX, y, titlePaint)
        y += 18f
        canvas.drawText("${sale.receiptNumber}  •  ${formatSaleTimestamp(sale.createdAt)}", centerX, y, subtitlePaint)
        y += 18f

        drawDivider()

        // Metadata
        ensureSpace(22f)
        canvas.drawText("Payment: ${sale.paymentMethodEnum().label}", margin, y, labelPaint)
        if (!sale.customerName.isNullOrBlank()) {
            val custPaint = Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT }
            canvas.drawText("Customer: ${sale.customerName}", pageWidth - margin, y, custPaint)
        }
        y += 18f

        drawDivider()

        // Line items
        sale.items.forEach { item ->
            ensureSpace(34f)
            val maxNameWidth = pageWidth - margin * 2 - 90f
            val clippedName = clipTextToWidth(item.productName, boldLabelPaint, maxNameWidth)
            canvas.drawText(clippedName, margin, y, boldLabelPaint)
            canvas.drawText(formatMoney(item.lineTotal, currencySymbol), pageWidth - margin, y, rightMonoPaint)
            y += 14f
            canvas.drawText(
                "${item.quantity} × ${formatMoney(item.unitPrice, currencySymbol)}",
                margin + 8f,
                y,
                mutedPaint
            )
            y += 16f
        }

        drawDivider()

        // Totals
        ensureSpace(64f)
        canvas.drawText("Subtotal", margin, y, labelPaint)
        canvas.drawText(formatMoney(sale.subtotal, currencySymbol), pageWidth - margin, y, rightMonoPaint)
        y += 18f

        if (sale.discount > 0.0) {
            canvas.drawText("Discount", margin, y, labelPaint)
            canvas.drawText("-${formatMoney(sale.discount, currencySymbol)}", pageWidth - margin, y, rightMonoPaint)
            y += 18f
        }

        val totalTitlePaint = Paint(boldLabelPaint).apply { textSize = 13.5f }
        canvas.drawText("Total Paid", margin, y, totalTitlePaint)
        canvas.drawText(formatMoney(sale.totalAmount, currencySymbol), pageWidth - margin, y, totalMonoPaint)
        y += 22f

        if (!sale.note.isNullOrBlank()) {
            ensureSpace(24f)
            canvas.drawText("Note: ${sale.note}", margin, y, mutedPaint)
            y += 20f
        }

        drawDivider()
        ensureSpace(20f)
        canvas.drawText("Thank you for your business!", centerX, y, subtitlePaint)

        doc.finishPage(page)
        return pageNumber + 1
    }

    private fun clipTextToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
            end--
        }
        return text.substring(0, end) + ellipsis
    }
}
