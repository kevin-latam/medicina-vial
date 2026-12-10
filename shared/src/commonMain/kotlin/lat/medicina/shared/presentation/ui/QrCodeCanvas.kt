package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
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

private const val MATRIX_SIZE = 21
private const val FINDER_SIZE = 7
private const val FINDER_INNER_START = 2
private const val FINDER_INNER_END = 4
private const val FINDER_BORDER_INDEX = 6
private const val FNV_OFFSET = -3750763034362895579L
private const val FNV_PRIME = 1099511628211L
private const val QUIET_ZONE_DP = 10
private const val BORDER_WIDTH_DP = 2
private const val CORNER_RADIUS_DP = 12
private const val DEFAULT_QR_SIZE_DP = 180
private const val CELL_OVERLAP_PX = 0.5f

/**
 * Pure-Kotlin deterministic QR-style pass visual rendered via Compose Canvas.
 * Works identically across Wasm, Android APK, iOS, and JVM with zero platform dependencies.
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
    val matrix = remember(payload) { buildPassMatrix(payload) }

    Box(
        modifier = modifier
            .size(size)
            .background(backgroundColor, RoundedCornerShape(CORNER_RADIUS_DP.dp))
            .border(BORDER_WIDTH_DP.dp, foregroundColor, RoundedCornerShape(CORNER_RADIUS_DP.dp))
            .padding(QUIET_ZONE_DP.dp),
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val cellWidth = this.size.width / MATRIX_SIZE
            val cellHeight = this.size.height / MATRIX_SIZE
            for (row in 0 until MATRIX_SIZE) {
                for (col in 0 until MATRIX_SIZE) {
                    if (matrix[row][col]) {
                        drawRect(
                            color = foregroundColor,
                            topLeft = Offset(col * cellWidth, row * cellHeight),
                            size = Size(cellWidth + CELL_OVERLAP_PX, cellHeight + CELL_OVERLAP_PX),
                        )
                    }
                }
            }
        }
    }
}

private fun buildPassMatrix(payload: String): Array<BooleanArray> {
    val grid = Array(MATRIX_SIZE) { BooleanArray(MATRIX_SIZE) }
    val originFar = MATRIX_SIZE - FINDER_SIZE
    stampFinder(grid, topRow = 0, leftCol = 0)
    stampFinder(grid, topRow = 0, leftCol = originFar)
    stampFinder(grid, topRow = originFar, leftCol = 0)

    var seed = FNV_OFFSET
    for (ch in payload) {
        seed = (seed xor ch.code.toLong()) * FNV_PRIME
    }

    for (row in 0 until MATRIX_SIZE) {
        for (col in 0 until MATRIX_SIZE) {
            if (!isInsideFinder(row, col, originFar)) {
                seed = (seed xor ((row * MATRIX_SIZE + col).toLong())) * FNV_PRIME
                grid[row][col] = (seed and 1L) == 1L
            }
        }
    }
    return grid
}

private fun stampFinder(grid: Array<BooleanArray>, topRow: Int, leftCol: Int) {
    for (r in 0 until FINDER_SIZE) {
        for (c in 0 until FINDER_SIZE) {
            val isOuterBorder = r == 0 || r == FINDER_BORDER_INDEX || c == 0 || c == FINDER_BORDER_INDEX
            val isInnerCore = r in FINDER_INNER_START..FINDER_INNER_END &&
                c in FINDER_INNER_START..FINDER_INNER_END
            grid[topRow + r][leftCol + c] = isOuterBorder || isInnerCore
        }
    }
}

private fun isInsideFinder(row: Int, col: Int, originFar: Int): Boolean {
    val topLeft = row < FINDER_SIZE && col < FINDER_SIZE
    val topRight = row < FINDER_SIZE && col >= originFar
    val bottomLeft = row >= originFar && col < FINDER_SIZE
    return topLeft || topRight || bottomLeft
}
