package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.PaperVariant

private const val QUIET_ZONE_MODULES = 4
private const val BORDER_WIDTH_DP = 2
private const val CORNER_RADIUS_DP = 12
private const val DEFAULT_QR_SIZE_DP = 210
private const val INNER_PADDING_DP = 8
private const val CELL_OVERLAP_PX = 0.5f

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code rendered via Compose Canvas with a standard 4-module quiet zone.
 * Camera-scannable across Wasm, Android APK, iOS, and JVM with zero external dependencies.
 */
@Suppress("FunctionNaming")
@Composable
fun QrCodeCanvas(
    payload: String,
    modifier: Modifier = Modifier,
    size: Dp = DEFAULT_QR_SIZE_DP.dp,
    foregroundColor: Color = HeroInk,
    backgroundColor: Color = PaperVariant,
) {
    val matrix = remember(payload) { QrCodeEncoder.encode(payload) }

    Box(
        modifier = modifier
            .size(size)
            .background(backgroundColor, RoundedCornerShape(CORNER_RADIUS_DP.dp))
            .border(BORDER_WIDTH_DP.dp, foregroundColor, RoundedCornerShape(CORNER_RADIUS_DP.dp))
            .padding(INNER_PADDING_DP.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val totalModules = matrix.size + QUIET_ZONE_MODULES * 2
            val cellWidth = this.size.width / totalModules
            val cellHeight = this.size.height / totalModules
            for (row in matrix.indices) {
                for (col in matrix[row].indices) {
                    if (matrix[row][col]) {
                        drawRect(
                            color = foregroundColor,
                            topLeft = Offset(
                                (col + QUIET_ZONE_MODULES) * cellWidth,
                                (row + QUIET_ZONE_MODULES) * cellHeight,
                            ),
                            size = Size(cellWidth + CELL_OVERLAP_PX, cellHeight + CELL_OVERLAP_PX),
                        )
                    }
                }
            }
        }
    }
}
