package local.since

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Bespoke unified-stroke vector icon family for Since.
 * Every glyph shares one exact DNA: 1.5dp uniform stroke weight, rounded caps & joins,
 * open horological geometry, zero generic stock Material icon silhouettes.
 */
object SinceIcons {

    /** Exact miniature companion to the launcher icon & notification bar monogram. */
    @Composable
    fun BrandMark(
        modifier: Modifier = Modifier,
        size: Dp = 20.dp,
        ringColor: Color = colors.onSurface,
        anchorColor: Color = colors.error,
        handColor: Color = colors.primary
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val u = s / 24f
            val stroke = 1.65f * u
            val r = 8.2f * u
            val c = Offset(s / 2f, s / 2f)
            // 270° clockwise open ring starting at 12 o'clock
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = Offset(c.x - r, c.y - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            // Elapsed hand at 1:30
            drawLine(
                color = handColor,
                start = c,
                end = Offset(c.x + 4.3f * u, c.y - 4.3f * u),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            // Pivot dot
            drawCircle(color = ringColor, radius = 1.35f * u, center = c)
            // Signature terracotta 12 o'clock anchor
            drawCircle(color = anchorColor, radius = 1.75f * u, center = Offset(c.x, c.y - r))
        }
    }

    /** Architectural minimal home mark with quiet threshold dot when active. */
    @Composable
    fun Home(tint: Color, active: Boolean = false, size: Dp = 21.dp) {
        Canvas(Modifier.size(size)) {
            val u = this.size.minDimension / 24f
            val sw = 1.5f * u
            val path = Path().apply {
                moveTo(3.8f * u, 11.2f * u)
                lineTo(12f * u, 4.2f * u)
                lineTo(20.2f * u, 11.2f * u)
                moveTo(6.2f * u, 9.8f * u)
                lineTo(6.2f * u, 19.2f * u)
                lineTo(17.8f * u, 19.2f * u)
                lineTo(17.8f * u, 9.8f * u)
            }
            drawPath(path, tint, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (active) {
                drawCircle(tint, radius = 1.45f * u, center = Offset(12f * u, 14.5f * u))
            }
        }
    }

    /** Open horological dial mark mirroring the Since brand logo. */
    @Composable
    fun History(tint: Color, active: Boolean = false, size: Dp = 21.dp) {
        Canvas(Modifier.size(size)) {
            val u = this.size.minDimension / 24f
            val sw = 1.5f * u
            val r = 7.8f * u
            val c = Offset(12f * u, 12f * u)
            drawArc(
                color = tint,
                startAngle = -90f,
                sweepAngle = if (active) 300f else 265f,
                useCenter = false,
                topLeft = Offset(c.x - r, c.y - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(sw, cap = StrokeCap.Round)
            )
            // Subtle two-segment clock hand
            val hands = Path().apply {
                moveTo(12f * u, 7.6f * u)
                lineTo(12f * u, 12.2f * u)
                lineTo(15.2f * u, 14.2f * u)
            }
            drawPath(hands, tint, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (active) {
                drawCircle(tint, radius = 1.25f * u, center = Offset(12f * u, 4.2f * u))
            }
        }
    }

    /** Three sleek Braun/Teenage Engineering hairline instrument faders (replaces generic gear). */
    @Composable
    fun Settings(tint: Color, active: Boolean = false, size: Dp = 21.dp) {
        Canvas(Modifier.size(size)) {
            val u = this.size.minDimension / 24f
            val sw = 1.5f * u
            val bg = if (active) tint else Color.Transparent
            // Three tracks
            val rows = listOf(7.2f to 9.2f, 12f to 15.2f, 16.8f to 10.6f)
            rows.forEach { (y, knobX) ->
                val yy = y * u
                val kx = knobX * u
                val kr = 2.0f * u
                drawLine(tint, Offset(4f * u, yy), Offset(kx - kr, yy), sw, StrokeCap.Round)
                drawLine(tint, Offset(kx + kr, yy), Offset(20f * u, yy), sw, StrokeCap.Round)
                drawCircle(bg, kr, Offset(kx, yy))
                drawCircle(tint, kr, Offset(kx, yy), style = Stroke(sw))
            }
        }
    }

    @Composable
    fun Search(tint: Color, size: Dp = 20.dp) {
        Canvas(Modifier.size(size)) {
            val u = this.size.minDimension / 24f
            val sw = 1.55f * u
            drawCircle(tint, 6.2f * u, Offset(10.8f * u, 10.8f * u), style = Stroke(sw))
            drawLine(tint, Offset(15.4f * u, 15.4f * u), Offset(19.6f * u, 19.6f * u), sw, StrokeCap.Round)
        }
    }

    @Composable
    fun Close(tint: Color, size: Dp = 19.dp) {
        Canvas(Modifier.size(size)) {
            val u = this.size.minDimension / 24f
            val sw = 1.6f * u
            drawLine(tint, Offset(6.2f * u, 6.2f * u), Offset(17.8f * u, 17.8f * u), sw, StrokeCap.Round)
            drawLine(tint, Offset(17.8f * u, 6.2f * u), Offset(6.2f * u, 17.8f * u), sw, StrokeCap.Round)
        }
    }

    @Composable
    fun Plus(tint: Color, size: Dp = 19.dp) {
        Canvas(Modifier.size(size)) {
            val u = this.size.minDimension / 24f
            val sw = 1.65f * u
            drawLine(tint, Offset(12f * u, 5.2f * u), Offset(12f * u, 18.8f * u), sw, StrokeCap.Round)
            drawLine(tint, Offset(5.2f * u, 12f * u), Offset(18.8f * u, 12f * u), sw, StrokeCap.Round)
        }
    }
}
