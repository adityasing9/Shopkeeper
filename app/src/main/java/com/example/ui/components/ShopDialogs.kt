package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.BakeryDining
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalGroceryStore
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.PaymentMethod
import com.example.data.ProductCategory
import com.example.data.Sale
import com.example.data.ShopProfile
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.google.firebase.Timestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun formatMoney(amount: Double, currencySymbol: String): String {
    val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    return if (amount < 0) "-$currencySymbol${formatter.format(-amount)}"
    else "$currencySymbol${formatter.format(amount)}"
}

fun formatSaleTimestamp(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: Date()
    val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
    return fmt.format(date)
}

fun isSameDay(timestamp: Timestamp?): Boolean {
    val date = timestamp?.toDate() ?: return false
    val calA = Calendar.getInstance().apply { time = date }
    val calB = Calendar.getInstance()
    return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
        calA.get(Calendar.DAY_OF_YEAR) == calB.get(Calendar.DAY_OF_YEAR)
}

fun isWithinLastDays(timestamp: Timestamp?, days: Int): Boolean {
    val date = timestamp?.toDate() ?: return false
    val cutoff = System.currentTimeMillis() - days.toLong() * 24L * 60L * 60L * 1000L
    return date.time >= cutoff
}

fun categoryIcon(category: ProductCategory): ImageVector = when (category) {
    ProductCategory.GROCERIES -> Icons.Rounded.LocalGroceryStore
    ProductCategory.BEVERAGES -> Icons.Rounded.LocalCafe
    ProductCategory.SNACKS -> Icons.Rounded.Cookie
    ProductCategory.BAKERY -> Icons.Rounded.BakeryDining
    ProductCategory.HOUSEHOLD -> Icons.Rounded.CleaningServices
    ProductCategory.PERSONAL_CARE -> Icons.Rounded.Spa
    ProductCategory.STATIONERY -> Icons.Rounded.EditNote
    ProductCategory.OTHER -> Icons.Rounded.Category
}

@Composable
fun PaymentBadge(method: PaymentMethod, modifier: Modifier = Modifier) {
    val (bg, fg) = when (method) {
        PaymentMethod.CASH -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        PaymentMethod.CARD -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        PaymentMethod.DIGITAL -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        PaymentMethod.CREDIT -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text = method.label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShopProfileDialog(
    profile: ShopProfile,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        shopName: String,
        ownerName: String,
        currencySymbol: String,
        shopAddress: String,
        shopPhone: String,
        taxId: String,
        billFooter: String
    ) -> Unit,
    onClearAllData: (() -> Unit)? = null
) {
    var shopName by remember(profile) { mutableStateOf(profile.shopName) }
    var ownerName by remember(profile) { mutableStateOf(profile.ownerName) }
    var currencySymbol by remember(profile) { mutableStateOf(profile.currencySymbol) }
    var shopAddress by remember(profile) { mutableStateOf(profile.shopAddress) }
    var shopPhone by remember(profile) { mutableStateOf(profile.shopPhone) }
    var taxId by remember(profile) { mutableStateOf(profile.taxId) }
    var billFooter by remember(profile) { mutableStateOf(profile.billFooter) }
    var confirmClearData by remember { mutableStateOf(false) }
    val currencyPresets = listOf("$", "₹", "€", "£", "¥", "₦")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.shop_settings),
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = shopName,
                    onValueChange = { if (it.length <= 60) shopName = it },
                    label = { Text("Shop Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shop_name_input")
                )
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = { if (it.length <= 60) ownerName = it },
                    label = { Text("Owner / Cashier Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("owner_name_input")
                )
                Text(
                    text = "Currency Symbol",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    currencyPresets.forEach { preset ->
                        FilterChip(
                            selected = currencySymbol == preset,
                            onClick = { currencySymbol = preset },
                            label = { Text(preset, fontFamily = JetBrainsMonoFontFamily) }
                        )
                    }
                }
                OutlinedTextField(
                    value = currencySymbol,
                    onValueChange = { if (it.length <= 5) currencySymbol = it },
                    label = { Text("Custom Currency Symbol") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("currency_symbol_input")
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "Official Bill Header & Footer (Optional)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = shopAddress,
                    onValueChange = { if (it.length <= 160) shopAddress = it },
                    label = { Text("Shop Address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = shopPhone,
                    onValueChange = { if (it.length <= 32) shopPhone = it },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = taxId,
                    onValueChange = { if (it.length <= 40) taxId = it },
                    label = { Text("Tax ID / GSTIN") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = billFooter,
                    onValueChange = { if (it.length <= 120) billFooter = it },
                    label = { Text("Bill Footer Message") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (onClearAllData != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (!confirmClearData) {
                        OutlinedButton(
                            onClick = { confirmClearData = true },
                            enabled = !isSubmitting,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clear_all_data_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear All Shop Data")
                        }
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    text = "Permanently delete all products, sales receipts, customers, and credit ledger entries? Your shop profile stays intact.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onClearAllData,
                                        enabled = !isSubmitting,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error
                                        ),
                                        modifier = Modifier.testTag("confirm_clear_all_data_button")
                                    ) {
                                        Text("Confirm Clear")
                                    }
                                    OutlinedButton(
                                        onClick = { confirmClearData = false },
                                        enabled = !isSubmitting
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        shopName,
                        ownerName,
                        currencySymbol,
                        shopAddress,
                        shopPhone,
                        taxId,
                        billFooter
                    )
                },
                enabled = !isSubmitting && shopName.isNotBlank() && ownerName.isNotBlank() && currencySymbol.isNotBlank(),
                modifier = Modifier.testTag("save_shop_profile_button")
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun ReceiptDetailDialog(
    sale: Sale,
    profile: ShopProfile,
    onDismiss: () -> Unit,
    onDelete: (Sale) -> Unit
) {
    val context = LocalContext.current
    val shopName = profile.shopName.ifBlank { "ShopKeep" }
    val currencySymbol = profile.currencySymbol.ifBlank { "$" }
    var confirmDelete by remember { mutableStateOf(false) }

    val paperInk = Color(0xFF1F2328)
    val paperMuted = Color(0xFF5F6771)

    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Classic Thermal POS Paper Receipt Card
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFFCFCFD))
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        ReceiptDashedLine(doubleLine = true)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "RECEIPT",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                            color = paperInk
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        ReceiptDashedLine(doubleLine = true)
                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = shopName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = paperInk,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (profile.shopAddress.isNotBlank()) {
                            Text(
                                text = profile.shopAddress.trim(),
                                style = MaterialTheme.typography.labelSmall,
                                color = paperMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                        val contactLine = listOfNotNull(
                            profile.shopPhone.trim().takeIf { it.isNotEmpty() },
                            profile.taxId.trim().takeIf { it.isNotEmpty() }?.let { "Tax ID: $it" }
                        ).joinToString(" • ")
                        if (contactLine.isNotEmpty()) {
                            Text(
                                text = contactLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = paperMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                        Text(
                            text = "${sale.receiptNumber} • ${formatSaleTimestamp(sale.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = paperMuted,
                            textAlign = TextAlign.Center
                        )
                        if (!sale.customerName.isNullOrBlank()) {
                            Text(
                                text = "Customer: ${sale.customerName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = paperMuted,
                                textAlign = TextAlign.Center
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        ReceiptDashedLine(doubleLine = false)
                        Spacer(modifier = Modifier.height(10.dp))

                        // Item rows: "1x Item Name      $45.00"
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            sale.items.forEach { item ->
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${item.quantity}x ${item.productName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = paperInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = formatMoney(item.lineTotal, currencySymbol),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = paperInk
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        ReceiptDashedLine(doubleLine = false)
                        Spacer(modifier = Modifier.height(10.dp))

                        if (sale.discount > 0.0) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("SUBTOTAL", style = MaterialTheme.typography.labelMedium, color = paperMuted)
                                Text(
                                    formatMoney(sale.subtotal, currencySymbol),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = paperMuted
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("DISCOUNT", style = MaterialTheme.typography.labelMedium, color = paperMuted)
                                Text(
                                    "-${formatMoney(sale.discount, currencySymbol)}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = paperMuted
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "TOTAL AMOUNT",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = paperInk
                            )
                            Text(
                                text = formatMoney(sale.totalAmount, currencySymbol),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = paperInk
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        ReceiptDashedLine(doubleLine = false)
                        Spacer(modifier = Modifier.height(8.dp))

                        if (sale.paymentMethodEnum() == com.example.data.PaymentMethod.CASH && sale.cashTendered > 0.0) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("CASH", style = MaterialTheme.typography.labelMedium, color = paperMuted)
                                Text(
                                    formatMoney(sale.cashTendered, currencySymbol),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = paperMuted
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("CHANGE", style = MaterialTheme.typography.labelMedium, color = paperMuted)
                                Text(
                                    formatMoney(sale.changeAmount, currencySymbol),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = paperMuted
                                )
                            }
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("PAYMENT", style = MaterialTheme.typography.labelMedium, color = paperMuted)
                                Text(
                                    sale.paymentMethodEnum().label.uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = paperInk
                                )
                            }
                        }

                        if (!sale.note.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Note: ${sale.note}",
                                style = MaterialTheme.typography.labelSmall,
                                color = paperMuted,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        ReceiptDashedLine(doubleLine = false)
                        Spacer(modifier = Modifier.height(12.dp))

                        val thankYouText = profile.billFooter.trim()
                            .takeIf { it.isNotEmpty() && !it.equals("Thank you for your business!", ignoreCase = true) }
                            ?: "THANK YOU"
                        Text(
                            text = thankYouText.uppercase(),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp,
                            color = paperInk,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        ReceiptDashedLine(doubleLine = false)
                        Spacer(modifier = Modifier.height(12.dp))

                        ReceiptBarcodeView(
                            code = sale.receiptNumber.ifBlank { "SK-000000" },
                            modifier = Modifier
                                .fillMaxWidth(0.86f)
                                .height(38.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = sale.receiptNumber,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = paperMuted
                        )
                    }

                    // Serrated paper bottom edge
                    ReceiptSerratedEdge(
                        paperColor = Color(0xFFFCFCFD),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                }

                if (!confirmDelete) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = { printReceipt(context, sale, profile) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("print_receipt_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Print,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.print_bill))
                        }
                        OutlinedButton(
                            onClick = { shareReceiptImage(context, sale, profile) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_receipt_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.share_receipt))
                        }
                    }
                }

                if (confirmDelete) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(
                                text = "Delete this receipt from history? Stock and customer balances are not automatically reversed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onDelete(sale) },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.testTag("confirm_delete_receipt_button")
                                ) {
                                    Text("Confirm Delete")
                                }
                                OutlinedButton(onClick = { confirmDelete = false }) {
                                    Text("Keep")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, modifier = Modifier.testTag("close_receipt_button")) {
                Text(stringResource(R.string.close))
            }
        },
        dismissButton = {
            if (!confirmDelete) {
                TextButton(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("delete_receipt_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete receipt",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.void_receipt))
                }
            }
        }
    )
}

@Composable
private fun ReceiptDashedLine(doubleLine: Boolean) {
    val lineColor = Color(0xFF7B848E)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (doubleLine) 6.dp else 2.dp)
    ) {
        val effect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
        drawLine(
            color = lineColor,
            start = Offset(0f, 1f),
            end = Offset(size.width, 1f),
            strokeWidth = 2f,
            pathEffect = effect
        )
        if (doubleLine) {
            drawLine(
                color = lineColor,
                start = Offset(0f, size.height - 1f),
                end = Offset(size.width, size.height - 1f),
                strokeWidth = 2f,
                pathEffect = effect
            )
        }
    }
}

@Composable
private fun ReceiptSerratedEdge(
    paperColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val toothCount = 18
        val toothWidth = size.width / toothCount
        val path = Path().apply {
            moveTo(0f, 0f)
            for (i in 0 until toothCount) {
                val startX = i * toothWidth
                lineTo(startX + toothWidth / 2f, size.height)
                lineTo(startX + toothWidth, 0f)
            }
            close()
        }
        drawPath(path = path, color = paperColor)
    }
}
