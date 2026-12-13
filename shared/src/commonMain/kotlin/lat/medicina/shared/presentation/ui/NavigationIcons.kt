package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lat.medicina.shared.presentation.ui.theme.HeroInk

private const val DEFAULT_ICON_SIZE_DP = 24
private const val MENU_STROKE_DP = 2.4f
private const val USER_STROKE_DP = 2.0f
private const val MENU_TOP_Y = 0.25f
private const val MENU_MID_Y = 0.50f
private const val MENU_BOT_Y = 0.75f
private const val MENU_START_X = 0.14f
private const val MENU_END_X = 0.86f
private const val HEAD_CENTER_Y = 0.34f
private const val HEAD_RADIUS_RATIO = 0.17f
private const val SHOULDER_TOP_Y = 0.58f
private const val SHOULDER_LEFT_X = 0.18f
private const val SHOULDER_WIDTH_RATIO = 0.64f
private const val SHOULDER_HEIGHT_RATIO = 0.44f
private const val ARC_START_DEG = 180f
private const val ARC_SWEEP_DEG = 180f

@Suppress("FunctionNaming")
@Composable
fun MenuHamburgerIcon(
    modifier: Modifier = Modifier,
    tint: Color = HeroInk,
    size: Dp = DEFAULT_ICON_SIZE_DP.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val stroke = MENU_STROKE_DP.dp.toPx()
        val x1 = this.size.width * MENU_START_X
        val x2 = this.size.width * MENU_END_X
        listOf(MENU_TOP_Y, MENU_MID_Y, MENU_BOT_Y).forEach { yRatio ->
            val y = this.size.height * yRatio
            drawLine(
                color = tint,
                start = Offset(x1, y),
                end = Offset(x2, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
fun UserAccountIcon(
    modifier: Modifier = Modifier,
    tint: Color = HeroInk,
    size: Dp = DEFAULT_ICON_SIZE_DP.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val stroke = Stroke(width = USER_STROKE_DP.dp.toPx(), cap = StrokeCap.Round)
        val w = this.size.width
        val h = this.size.height
        drawCircle(
            color = tint,
            radius = w * HEAD_RADIUS_RATIO,
            center = Offset(w / 2f, h * HEAD_CENTER_Y),
            style = stroke,
        )
        drawArc(
            color = tint,
            startAngle = ARC_START_DEG,
            sweepAngle = ARC_SWEEP_DEG,
            useCenter = false,
            topLeft = Offset(w * SHOULDER_LEFT_X, h * SHOULDER_TOP_Y),
            size = Size(w * SHOULDER_WIDTH_RATIO, h * SHOULDER_HEIGHT_RATIO),
            style = stroke,
        )
    }
}

@Suppress("FunctionNaming", "MagicNumber")
@Composable
fun DropdownChevronIcon(
    modifier: Modifier = Modifier,
    tint: Color = HeroInk,
) {
    Canvas(modifier = modifier.size(12.dp)) {
        val stroke = 2f.dp.toPx()
        val midX = size.width / 2f
        val topY = size.height * 0.3f
        val botY = size.height * 0.72f
        drawLine(tint, Offset(size.width * 0.15f, topY), Offset(midX, botY), stroke, StrokeCap.Round)
        drawLine(tint, Offset(midX, botY), Offset(size.width * 0.85f, topY), stroke, StrokeCap.Round)
    }
}

@Suppress("FunctionNaming", "MagicNumber")
@Composable
internal fun DeleteIcon(tint: Color) {
    Canvas(modifier = Modifier.size(DEFAULT_ICON_SIZE_DP.dp)) {
        val stroke = 2.dp.toPx()
        val w = size.width
        val h = size.height
        drawLine(tint, Offset(w * 0.2f, h * 0.25f), Offset(w * 0.8f, h * 0.25f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.4f, h * 0.13f), Offset(w * 0.6f, h * 0.13f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.3f, h * 0.3f), Offset(w * 0.35f, h * 0.85f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.7f, h * 0.3f), Offset(w * 0.65f, h * 0.85f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.35f, h * 0.85f), Offset(w * 0.65f, h * 0.85f), stroke, StrokeCap.Round)
    }
}
