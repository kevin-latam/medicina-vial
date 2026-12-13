package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import lat.medicina.shared.domain.model.IshiharaPlate
import kotlin.random.Random

/**
 * Colours of a pseudoisochromatic plate.
 *
 * The figure is drawn in [figureColor] over a field of [backgroundColor]. For the test to work the
 * two must be hard to tell apart for a red-green deficiency but clearly different for normal
 * colour vision, so the pairs below differ mainly in hue and only slightly in lightness.
 */
private data class PlatePalette(
    val backgroundColor: Color,
    val figureColor: Color,
)

@Suppress("MagicNumber")
private val PlateTealGreen = Color(0xFF3E8E7E)
@Suppress("MagicNumber")
private val PlateAmberGold = Color(0xFFE8B84B)
@Suppress("MagicNumber")
private val PlateMutedViolet = Color(0xFF7A5EA8)
@Suppress("MagicNumber")
private val PlateSoftYellow = Color(0xFFE4D26A)
@Suppress("MagicNumber")
private val PlateRustOrange = Color(0xFFB0562F)
@Suppress("MagicNumber")
private val PlateSageGreen = Color(0xFF86C6A8)

private val PlatePalettes = listOf(
    PlatePalette(backgroundColor = PlateTealGreen, figureColor = PlateAmberGold),
    PlatePalette(backgroundColor = PlateMutedViolet, figureColor = PlateSoftYellow),
    PlatePalette(backgroundColor = PlateRustOrange, figureColor = PlateSageGreen),
)

private const val PLATE_ASPECT = 1f
private const val DOT_GRID = 26
private const val DOT_RADIUS_FRACTION = 0.46f
private const val JITTER_FRACTION = 0.3f
private const val JITTER_CENTER = 0.5f
private const val CELL_CENTER = 0.5f
private const val GLYPH_WIDTH = 5
private const val GLYPH_HEIGHT = 7
private const val GLYPH_GAP = 2

/**
 * Renders a pseudoisochromatic (Ishihara-style) plate: a field of coloured dots with a number
 * hidden in a second colour.
 *
 * The figure is derived from [IshiharaPlate.answer], so the plate always matches the answer the
 * screening is scored against. Dots are placed on a jittered grid so the plate keeps the ragged
 * texture of a real Ishihara card rather than looking like a clean pixel grid.
 */
@Suppress("FunctionNaming")
@Composable
fun IshiharaPlateCanvas(
    plate: IshiharaPlate,
    modifier: Modifier = Modifier,
) {
    val mask = remember(plate.answer) { buildFigureMask(plate.answer) }
    val palette = remember(plate.id) { PlatePalettes[paletteIndexOf(plate.id)] }
    val seed = remember(plate.id) { plate.id.hashCode() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(PLATE_ASPECT),
    ) {
        val cell = size.width / DOT_GRID
        val radius = cell * DOT_RADIUS_FRACTION
        val random = Random(seed)

        for (row in 0 until DOT_GRID) {
            for (column in 0 until DOT_GRID) {
                val jitterX = (random.nextFloat() - JITTER_CENTER) * cell * JITTER_FRACTION
                val jitterY = (random.nextFloat() - JITTER_CENTER) * cell * JITTER_FRACTION
                val center = Offset(
                    x = column * cell + cell * CELL_CENTER + jitterX,
                    y = row * cell + cell * CELL_CENTER + jitterY,
                )
                val isFigure = mask[row][column]
                drawCircle(
                    color = if (isFigure) palette.figureColor else palette.backgroundColor,
                    radius = radius,
                    center = center,
                )
            }
        }
    }
}

/** Index of the palette for [plateId]; always in range, including for a hash code of Int.MIN_VALUE. */
private fun paletteIndexOf(plateId: String): Int {
    val raw = plateId.hashCode() % PlatePalettes.size
    return if (raw < 0) raw + PlatePalettes.size else raw
}

/**
 * Builds a boolean mask of the cells that form the digits of [answer].
 *
 * The digits are rendered with a simple 5x7 segment font, scaled to whatever number of digits the
 * answer has and centred in the grid, so the figure keeps the same size on every plate and stays
 * legible once the dots are scattered over it.
 */
private fun buildFigureMask(answer: String): List<List<Boolean>> {
    val mask = MutableList(DOT_GRID) { MutableList(DOT_GRID) { false } }
    val glyphs = answer.mapNotNull { DigitGlyph.of(it) }
    if (glyphs.isEmpty()) return mask

    val figures = glyphs.size
    val glyphSpan = figures * GLYPH_WIDTH + (figures - 1) * GLYPH_GAP
    val startColumn = ((DOT_GRID - glyphSpan) / 2).coerceAtLeast(0)
    val startRow = ((DOT_GRID - GLYPH_HEIGHT) / 2).coerceAtLeast(0)

    glyphs.forEachIndexed { index, glyph ->
        val offsetColumn = startColumn + index * (GLYPH_WIDTH + GLYPH_GAP)
        glyph.rows.forEachIndexed { rowIndex, row ->
            row.forEachIndexed { columnIndex, filled ->
                if (!filled) return@forEachIndexed
                val targetRow = startRow + rowIndex
                val targetColumn = offsetColumn + columnIndex
                if (targetRow in 0 until DOT_GRID && targetColumn in 0 until DOT_GRID) {
                    mask[targetRow][targetColumn] = true
                }
            }
        }
    }
    return mask
}

/** A 5x7 pixel glyph for the digits the plates use. */
private class DigitGlyph(val rows: List<List<Boolean>>) {
    companion object {
        private val glyphs: Map<Char, DigitGlyph> = mapOf(
            '0' to ofRows(
                "11111", "10001", "10001", "10001", "10001", "10001", "11111",
            ),
            '1' to ofRows(
                "00100", "01100", "10100", "00100", "00100", "00100", "11111",
            ),
            '2' to ofRows(
                "11111", "10001", "00001", "00010", "00100", "01000", "11111",
            ),
            '3' to ofRows(
                "11111", "10001", "00001", "00010", "00001", "10001", "11111",
            ),
            '4' to ofRows(
                "00100", "01100", "10100", "10100", "11111", "00100", "00100",
            ),
            '5' to ofRows(
                "11111", "10000", "11110", "00001", "00001", "10001", "11111",
            ),
            '6' to ofRows(
                "11111", "10000", "11110", "10001", "10001", "10001", "11111",
            ),
            '7' to ofRows(
                "11111", "10001", "00001", "00010", "00100", "00100", "00100",
            ),
            '8' to ofRows(
                "11111", "10001", "10001", "11111", "10001", "10001", "11111",
            ),
            '9' to ofRows(
                "11111", "10001", "10001", "11111", "00001", "00001", "11111",
            ),
        )

        fun of(digit: Char): DigitGlyph? = glyphs[digit]

        /** Builds a glyph from one string per row, where '1' is a filled cell. */
        private fun ofRows(vararg rows: String): DigitGlyph = DigitGlyph(
            rows.map { row -> row.map { it == FILLED_CELL } },
        )

        private const val FILLED_CELL = '1'
    }
}
