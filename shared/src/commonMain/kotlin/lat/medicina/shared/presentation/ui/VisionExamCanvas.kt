package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

private const val SPOKE_COUNT = 12
private const val TAU = 6.2831855f
private const val RADIUS_INNER_FRACTION = 0.10f
private const val RADIUS_OUTER_FRACTION = 0.46f
private const val RING_RADIUS_FRACTION = 0.49f
private const val RING_STROKE_FRACTION = 0.012f
private const val SPOKE_STROKE_FRACTION = 0.020f
private const val PATTERN_ASPECT = 1f
private const val CENTER_FRACTION = 0.5f
private const val HUB_RADIUS_FRACTION = 0.05f

/**
 * Colours of the astigmatism pattern.
 *
 * The spokes and the ring are drawn in near-black on the cream surface so the pattern has maximum
 * contrast: any blur the holder perceives comes from their own optics rather than from a
 * low-contrast drawing that would look soft to everybody.
 */
@Suppress("MagicNumber")
private val PatternInk = Color(0xFF121417)

/**
 * Renders the radial spoke pattern used to screen for astigmatism.
 *
 * A holder with regular astigmatism does not focus all meridians on the same plane, so some of the
 * spokes look blurrier, darker or doubled than the ones at right angles to them. A holder with
 * normal vision sees every spoke equally sharp. The pattern is therefore a stimulus for a
 * self-reported observation, not a measurement — which is why the step asks the holder to describe
 * what they see rather than recording a value.
 *
 * The geometry is deliberately axis-aligned: the spokes sit at even 30° intervals so the "some
 * lines are darker than others" effect is easy for the holder to spot in either eye.
 */
@Suppress("FunctionNaming")
@Composable
internal fun AstigmatismPatternCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxWidth().aspectRatio(PATTERN_ASPECT)) {
        val side = size.minDimension
        val center = Offset(size.width * CENTER_FRACTION, size.height * CENTER_FRACTION)
        val innerRadius = side * RADIUS_INNER_FRACTION
        val outerRadius = side * RADIUS_OUTER_FRACTION
        val spokeStroke = side * SPOKE_STROKE_FRACTION

        drawCircle(
            color = PatternInk,
            radius = side * RING_RADIUS_FRACTION,
            center = center,
            style = Stroke(width = side * RING_STROKE_FRACTION),
        )

        repeat(SPOKE_COUNT) { index ->
            val angleRad = index * (TAU / SPOKE_COUNT)
            val direction = Offset(cos(angleRad), sin(angleRad))
            drawLine(
                color = PatternInk,
                start = center + direction * innerRadius,
                end = center + direction * outerRadius,
                strokeWidth = spokeStroke,
                cap = StrokeCap.Round,
            )
        }

        drawCircle(
            color = PatternInk,
            radius = side * HUB_RADIUS_FRACTION,
            center = center,
        )
    }
}
