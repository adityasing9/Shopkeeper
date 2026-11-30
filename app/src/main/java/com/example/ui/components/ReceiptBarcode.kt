package com.example.ui.components

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color

/**
 * Pure-Kotlin Code 128B barcode encoder.
 * Encodes printable ASCII strings (e.g. receipt numbers like "SK-000123") into a sequence of
 * black/white module booleans (`true` = dark bar, `false` = space).
 */
object Code128Encoder {

    private const val START_CODE_B = 104
    private const val STOP_CODE = 106

    // Standard Code 128 bar/space width patterns for values 0..106.
    // Values 0..105 have 6 alternating bar/space widths summing to 11; 106 (STOP) has 7 widths summing to 13.
    private val PATTERNS = arrayOf(
        "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213",
        "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132",
        "221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211",
        "212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
        "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331",
        "231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111",
        "314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
        "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
        "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
        "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141",
        "114131", "311141", "411131", "211412", "211214", "211232", "2331112"
    )

    fun encode(input: String): BooleanArray {
        val sanitized = input.trim()
            .map { ch -> if (ch.code in 32..126) ch else '-' }
            .joinToString("")
            .ifEmpty { "SK-000000" }

        val codes = mutableListOf(START_CODE_B)
        var checksum = START_CODE_B
        sanitized.forEachIndexed { index, ch ->
            val value = ch.code - 32
            codes.add(value)
            checksum += value * (index + 1)
        }
        codes.add(checksum % 103)
        codes.add(STOP_CODE)

        val modules = ArrayList<Boolean>(codes.size * 11 + 2)
        codes.forEach { code ->
            val pattern = PATTERNS[code]
            pattern.forEachIndexed { i, digitChar ->
                val isBar = (i % 2 == 0)
                val width = digitChar.digitToInt()
                repeat(width) { modules.add(isBar) }
            }
        }
        return modules.toBooleanArray()
    }
}

/**
 * Draws a crisp Code 128B barcode on a Compose [ComposeCanvas].
 */
@Composable
fun ReceiptBarcodeView(
    code: String,
    modifier: Modifier = Modifier,
    barColor: Color = Color(0xFF1F2328)
) {
    val modules = remember(code) { Code128Encoder.encode(code) }
    ComposeCanvas(modifier = modifier) {
        if (modules.isEmpty()) return@ComposeCanvas
        val moduleWidth = size.width / modules.size.toFloat()
        var x = 0f
        modules.forEach { isBar ->
            if (isBar) {
                drawRect(
                    color = barColor,
                    topLeft = Offset(x, 0f),
                    size = Size(width = moduleWidth + 0.3f, height = size.height)
                )
            }
            x += moduleWidth
        }
    }
}

/**
 * Draws a crisp Code 128B barcode onto an Android PDF [Canvas].
 */
fun drawReceiptBarcodeOnPdfCanvas(
    canvas: Canvas,
    code: String,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    paint: Paint
) {
    val modules = Code128Encoder.encode(code)
    if (modules.isEmpty()) return
    val moduleWidth = width / modules.size.toFloat()
    var x = left
    modules.forEach { isBar ->
        if (isBar) {
            canvas.drawRect(x, top, x + moduleWidth, top + height, paint)
        }
        x += moduleWidth
    }
}
