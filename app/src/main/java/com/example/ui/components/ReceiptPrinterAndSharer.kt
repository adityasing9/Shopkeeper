package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
import androidx.core.content.FileProvider
import com.example.data.PaymentMethod
import com.example.data.Sale
import com.example.data.ShopProfile
import java.io.File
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
 * Renders the thermal POS receipt as a crisp PNG image (matching the printed & on-screen receipt)
 * and opens the Android share sheet so customers see the exact visual receipt in WhatsApp/SMS/email.
 */
fun shareReceiptImage(
    context: Context,
    sale: Sale,
    profile: ShopProfile
) {
    val cleanShop = profile.shopName.trim().ifBlank { "ShopKeep" }
    val safeCode = sale.receiptNumber.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "Receipt" }
    try {
        val bitmap = renderThermalReceiptBitmap(sale, profile)
        val receiptsDir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val outFile = File(receiptsDir, "Receipt_$safeCode.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bitmap.recycle()

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "$cleanShop Receipt ${sale.receiptNumber}")
            putExtra(
                Intent.EXTRA_TEXT,
                "$cleanShop • Receipt ${sale.receiptNumber} (${formatMoney(sale.totalAmount, profile.currencySymbol.ifBlank { "$" })})"
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share Receipt ${sale.receiptNumber}"))
    } catch (_: Exception) {
        shareReceiptText(context, sale, profile)
    }
}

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

/**
 * Renders the thermal receipt to a high-DPI [Bitmap] sized cleanly to the receipt's content.
 */
private fun renderThermalReceiptBitmap(
    sale: Sale,
    profile: ShopProfile
): Bitmap {
    val scale = 3f
    val logicalWidth = 320f
    val logicalPaperWidth = 280f
    val logicalPaperTop = 20f
    val logicalHeight = measureThermalReceiptHeight(sale, profile) + logicalPaperTop * 2f

    val bitmap = Bitmap.createBitmap(
        (logicalWidth * scale).toInt(),
        (logicalHeight * scale).toInt(),
        Bitmap.Config.ARGB_8888
    )
    val canvas = Canvas(bitmap)
    canvas.scale(scale, scale)

    // Soft neutral backdrop behind the receipt paper
    canvas.drawColor(Color.rgb(222, 226, 232))

    val paperLeft = (logicalWidth - logicalPaperWidth) / 2f
    val paperRight = paperLeft + logicalPaperWidth
    val paperBottom = logicalHeight - logicalPaperTop

    // Subtle paper drop shadow
    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(30, 0, 0, 0)
        style = Paint.Style.FILL
    }
    val shadowPath = buildSerratedPaperPath(paperLeft + 2f, logicalPaperTop + 3f, paperRight + 2f, paperBottom + 3f)
    canvas.drawPath(shadowPath, shadowPaint)

    drawThermalPaperAndContent(
        canvas = canvas,
        paperLeft = paperLeft,
        paperTop = logicalPaperTop,
        paperRight = paperRight,
        paperBottom = paperBottom,
        sale = sale,
        profile = profile
    )
    return bitmap
}

private fun measureThermalReceiptHeight(sale: Sale, profile: ShopProfile): Float {
    var h = 18f // top padding
    h += 26f + 14f + 18f // double dashed + RECEIPT + double dashed
    h += 12f // shop name
    if (profile.shopAddress.isNotBlank()) h += 11f
    if (profile.shopPhone.isNotBlank() || profile.taxId.isNotBlank()) h += 11f
    h += 10f // receipt number & date
    if (!sale.customerName.isNullOrBlank()) h += 11f
    h += 16f // dashed + spacing
    h += sale.items.size * 16f
    h += 2f + 16f // dashed + spacing
    if (sale.discount > 0.0) h += 29f
    h += 10f + 16f // TOTAL AMOUNT + dashed
    h += if (sale.paymentMethodEnum() == PaymentMethod.CASH && sale.cashTendered > 0.0) 24f else 10f
    if (!sale.note.isNullOrBlank()) h += 14f
    h += 24f // dashed + spacing
    h += 14f + 14f // THANK YOU + dashed
    h += 32f + 11f // barcode + receipt number
    h += 22f // bottom padding + serrated edge
    return h
}

private fun buildSerratedPaperPath(
    paperLeft: Float,
    paperTop: Float,
    paperRight: Float,
    bottomY: Float
): Path = Path().apply {
    moveTo(paperLeft, paperTop)
    lineTo(paperRight, paperTop)
    lineTo(paperRight, bottomY)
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
    close()
}

private class ReceiptPaints {
    val paperBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(252, 252, 253)
        style = Paint.Style.FILL
    }
    val paperBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(210, 214, 220)
        style = Paint.Style.STROKE
        strokeWidth = 0.8f
    }
    val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(110, 118, 129)
        style = Paint.Style.STROKE
        strokeWidth = 1f
        pathEffect = DashPathEffect(floatArrayOf(4f, 3.5f), 0f)
    }
    val heading = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(31, 35, 40)
        textSize = 18f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.08f
    }
    val shopName = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(31, 35, 40)
        textSize = 11.5f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val centerMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(95, 103, 113)
        textSize = 9f
        textAlign = Paint.Align.CENTER
    }
    val item = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(55, 62, 71)
        textSize = 10.5f
    }
    val monoRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(55, 62, 71)
        textSize = 10.5f
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.RIGHT
    }
    val boldLeft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(24, 28, 32)
        textSize = 11f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val boldRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(24, 28, 32)
        textSize = 11.5f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.RIGHT
    }
    val mutedLeft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(95, 103, 113)
        textSize = 10f
    }
    val mutedRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(95, 103, 113)
        textSize = 10f
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.RIGHT
    }
    val thankYou = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(31, 35, 40)
        textSize = 15f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.06f
    }
    val barcode = Paint().apply {
        color = Color.rgb(31, 35, 40)
        style = Paint.Style.FILL
        isAntiAlias = false
    }
}

private fun drawThermalPaperAndContent(
    canvas: Canvas,
    paperLeft: Float,
    paperTop: Float,
    paperRight: Float,
    paperBottom: Float,
    sale: Sale,
    profile: ShopProfile
) {
    val paints = ReceiptPaints()
    val paperPath = buildSerratedPaperPath(paperLeft, paperTop, paperRight, paperBottom)
    canvas.drawPath(paperPath, paints.paperBg)
    canvas.drawPath(paperPath, paints.paperBorder)

    val shopName = profile.shopName.trim().ifBlank { "ShopKeep" }
    val currency = profile.currencySymbol.ifBlank { "$" }
    val contentLeft = paperLeft + 18f
    val contentRight = paperRight - 18f
    val centerX = (paperLeft + paperRight) / 2f
    var y = paperTop + 18f

    fun drawDoubleDashed(yPos: Float) {
        canvas.drawLine(contentLeft, yPos, contentRight, yPos, paints.dashed)
        canvas.drawLine(contentLeft, yPos + 5f, contentRight, yPos + 5f, paints.dashed)
    }

    fun drawSingleDashed(yPos: Float) {
        canvas.drawLine(contentLeft, yPos, contentRight, yPos, paints.dashed)
    }

    drawDoubleDashed(y)
    y += 26f
    canvas.drawText("RECEIPT", centerX, y, paints.heading)
    y += 14f
    drawDoubleDashed(y)
    y += 18f

    canvas.drawText(shopName, centerX, y, paints.shopName)
    y += 12f
    if (profile.shopAddress.isNotBlank()) {
        canvas.drawText(profile.shopAddress.trim(), centerX, y, paints.centerMuted)
        y += 11f
    }
    val contact = listOfNotNull(
        profile.shopPhone.trim().takeIf { it.isNotEmpty() },
        profile.taxId.trim().takeIf { it.isNotEmpty() }?.let { "Tax ID: $it" }
    ).joinToString(" • ")
    if (contact.isNotEmpty()) {
        canvas.drawText(contact, centerX, y, paints.centerMuted)
        y += 11f
    }
    canvas.drawText("${sale.receiptNumber}  •  ${formatSaleTimestamp(sale.createdAt)}", centerX, y, paints.centerMuted)
    y += 10f
    if (!sale.customerName.isNullOrBlank()) {
        canvas.drawText("Customer: ${sale.customerName.trim()}", centerX, y, paints.centerMuted)
        y += 11f
    }
    drawSingleDashed(y)
    y += 16f

    val maxItemWidth = (contentRight - contentLeft) - 72f
    sale.items.forEach { item ->
        val label = "${item.quantity}x ${item.productName}"
        canvas.drawText(clipTextToWidth(label, paints.item, maxItemWidth), contentLeft, y, paints.item)
        canvas.drawText(formatMoney(item.lineTotal, currency), contentRight, y, paints.monoRight)
        y += 16f
    }

    y += 2f
    drawSingleDashed(y)
    y += 16f

    if (sale.discount > 0.0) {
        canvas.drawText("SUBTOTAL", contentLeft, y, paints.mutedLeft)
        canvas.drawText(formatMoney(sale.subtotal, currency), contentRight, y, paints.mutedRight)
        y += 14f
        canvas.drawText("DISCOUNT", contentLeft, y, paints.mutedLeft)
        canvas.drawText("-${formatMoney(sale.discount, currency)}", contentRight, y, paints.mutedRight)
        y += 15f
    }

    canvas.drawText("TOTAL AMOUNT", contentLeft, y, paints.boldLeft)
    canvas.drawText(formatMoney(sale.totalAmount, currency), contentRight, y, paints.boldRight)
    y += 10f
    drawSingleDashed(y)
    y += 16f

    if (sale.paymentMethodEnum() == PaymentMethod.CASH && sale.cashTendered > 0.0) {
        canvas.drawText("CASH", contentLeft, y, paints.mutedLeft)
        canvas.drawText(formatMoney(sale.cashTendered, currency), contentRight, y, paints.mutedRight)
        y += 14f
        canvas.drawText("CHANGE", contentLeft, y, paints.mutedLeft)
        canvas.drawText(formatMoney(sale.changeAmount, currency), contentRight, y, paints.mutedRight)
        y += 10f
    } else {
        canvas.drawText("PAYMENT", contentLeft, y, paints.mutedLeft)
        canvas.drawText(sale.paymentMethodEnum().label.uppercase(), contentRight, y, paints.mutedRight)
        y += 10f
    }

    if (!sale.note.isNullOrBlank()) {
        y += 4f
        canvas.drawText(
            clipTextToWidth("Note: ${sale.note.trim()}", paints.mutedLeft, contentRight - contentLeft),
            contentLeft,
            y,
            paints.mutedLeft
        )
        y += 10f
    }

    drawSingleDashed(y)
    y += 24f

    val footerHeading = profile.billFooter.trim()
        .takeIf { it.isNotEmpty() && !it.equals("Thank you for your business!", ignoreCase = true) }
        ?: "THANK YOU"
    canvas.drawText(footerHeading.uppercase(), centerX, y, paints.thankYou)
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
        paint = paints.barcode
    )
    y += barcodeHeight + 11f
    canvas.drawText(sale.receiptNumber, centerX, y, paints.centerMuted)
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
        val paints = ReceiptPaints()
        val shopName = profile.shopName.trim().ifBlank { "ShopKeep" }
        val currency = profile.currencySymbol.ifBlank { "$" }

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
        val maxContentBottom = pageHeight - 34f
        var y = paperTop + 18f

        fun drawPaper(bottomY: Float) {
            val path = buildSerratedPaperPath(paperLeft, paperTop, paperRight, bottomY)
            canvas.drawPath(path, paints.paperBg)
            canvas.drawPath(path, paints.paperBorder)
        }

        // If the entire receipt fits on a single page, use the exact shared single-page renderer!
        val totalNeededHeight = measureThermalReceiptHeight(sale, profile)
        if (paperTop + totalNeededHeight <= maxContentBottom) {
            drawThermalPaperAndContent(
                canvas = canvas,
                paperLeft = paperLeft,
                paperTop = paperTop,
                paperRight = paperRight,
                paperBottom = (paperTop + totalNeededHeight).coerceAtMost(maxContentBottom),
                sale = sale,
                profile = profile
            )
            doc.finishPage(page)
            return 1
        }

        // Multi-page fallback for very long receipts
        drawPaper(maxContentBottom)

        fun drawDoubleDashed(yPos: Float) {
            canvas.drawLine(contentLeft, yPos, contentRight, yPos, paints.dashed)
            canvas.drawLine(contentLeft, yPos + 5f, contentRight, yPos + 5f, paints.dashed)
        }

        fun drawSingleDashed(yPos: Float) {
            canvas.drawLine(contentLeft, yPos, contentRight, yPos, paints.dashed)
        }

        fun startNextPage() {
            doc.finishPage(page)
            pageNumber++
            page = doc.startPage(pageNumber)
            canvas = page.canvas
            pageWidth = canvas.width.toFloat()
            pageHeight = canvas.height.toFloat()
            drawPaper(pageHeight - 34f)
            y = paperTop + 20f
            canvas.drawText("$shopName • ${sale.receiptNumber} (cont.)", centerX, y, paints.centerMuted)
            y += 16f
            drawSingleDashed(y)
            y += 14f
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > maxContentBottom - 14f) {
                startNextPage()
            }
        }

        drawDoubleDashed(y)
        y += 26f
        canvas.drawText("RECEIPT", centerX, y, paints.heading)
        y += 14f
        drawDoubleDashed(y)
        y += 18f

        canvas.drawText(shopName, centerX, y, paints.shopName)
        y += 12f
        if (profile.shopAddress.isNotBlank()) {
            canvas.drawText(profile.shopAddress.trim(), centerX, y, paints.centerMuted)
            y += 11f
        }
        val contact = listOfNotNull(
            profile.shopPhone.trim().takeIf { it.isNotEmpty() },
            profile.taxId.trim().takeIf { it.isNotEmpty() }?.let { "Tax ID: $it" }
        ).joinToString(" • ")
        if (contact.isNotEmpty()) {
            canvas.drawText(contact, centerX, y, paints.centerMuted)
            y += 11f
        }
        canvas.drawText("${sale.receiptNumber}  •  ${formatSaleTimestamp(sale.createdAt)}", centerX, y, paints.centerMuted)
        y += 10f
        if (!sale.customerName.isNullOrBlank()) {
            canvas.drawText("Customer: ${sale.customerName.trim()}", centerX, y, paints.centerMuted)
            y += 11f
        }
        drawSingleDashed(y)
        y += 16f

        val maxItemWidth = (contentRight - contentLeft) - 72f
        sale.items.forEach { item ->
            ensureSpace(18f)
            val label = "${item.quantity}x ${item.productName}"
            canvas.drawText(clipTextToWidth(label, paints.item, maxItemWidth), contentLeft, y, paints.item)
            canvas.drawText(formatMoney(item.lineTotal, currency), contentRight, y, paints.monoRight)
            y += 16f
        }

        y += 2f
        ensureSpace(90f)
        drawSingleDashed(y)
        y += 16f

        if (sale.discount > 0.0) {
            canvas.drawText("SUBTOTAL", contentLeft, y, paints.mutedLeft)
            canvas.drawText(formatMoney(sale.subtotal, currency), contentRight, y, paints.mutedRight)
            y += 14f
            canvas.drawText("DISCOUNT", contentLeft, y, paints.mutedLeft)
            canvas.drawText("-${formatMoney(sale.discount, currency)}", contentRight, y, paints.mutedRight)
            y += 15f
        }

        canvas.drawText("TOTAL AMOUNT", contentLeft, y, paints.boldLeft)
        canvas.drawText(formatMoney(sale.totalAmount, currency), contentRight, y, paints.boldRight)
        y += 10f
        drawSingleDashed(y)
        y += 16f

        if (sale.paymentMethodEnum() == PaymentMethod.CASH && sale.cashTendered > 0.0) {
            canvas.drawText("CASH", contentLeft, y, paints.mutedLeft)
            canvas.drawText(formatMoney(sale.cashTendered, currency), contentRight, y, paints.mutedRight)
            y += 14f
            canvas.drawText("CHANGE", contentLeft, y, paints.mutedLeft)
            canvas.drawText(formatMoney(sale.changeAmount, currency), contentRight, y, paints.mutedRight)
            y += 10f
        } else {
            canvas.drawText("PAYMENT", contentLeft, y, paints.mutedLeft)
            canvas.drawText(sale.paymentMethodEnum().label.uppercase(), contentRight, y, paints.mutedRight)
            y += 10f
        }

        if (!sale.note.isNullOrBlank()) {
            y += 4f
            canvas.drawText(
                clipTextToWidth("Note: ${sale.note.trim()}", paints.mutedLeft, contentRight - contentLeft),
                contentLeft,
                y,
                paints.mutedLeft
            )
            y += 10f
        }

        drawSingleDashed(y)
        y += 24f

        ensureSpace(88f)
        val footerHeading = profile.billFooter.trim()
            .takeIf { it.isNotEmpty() && !it.equals("Thank you for your business!", ignoreCase = true) }
            ?: "THANK YOU"
        canvas.drawText(footerHeading.uppercase(), centerX, y, paints.thankYou)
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
            paint = paints.barcode
        )
        y += barcodeHeight + 11f
        canvas.drawText(sale.receiptNumber, centerX, y, paints.centerMuted)

        doc.finishPage(page)
        return pageNumber + 1
    }
}
