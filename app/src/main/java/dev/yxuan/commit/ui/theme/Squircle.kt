package dev.yxuan.commit.ui.theme

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Squircle corners: continuous curvature, like iOS and Figma's "corner smoothing", instead of a
 * circular arc butting straight onto the edges. Each corner eases out of the edge with a cubic,
 * runs a shorter circular arc, then eases back in, so there's no visible "kink" where the curve
 * starts. [Squircle.SMOOTHING] 0.6 is Figma's iOS setting.
 *
 * Small shapes degrade gracefully: when the radius takes up half the side (pills, discs) there's
 * no room left to smooth into, and the corner becomes a plain arc, so pills stay pills.
 */
object Squircle {
    const val SMOOTHING = 0.6f

    /** One corner's measurements, after fitting it into [budget] (half the shorter side). */
    data class Corner(val radius: Float, val p: Float, val a: Float, val b: Float, val c: Float, val d: Float, val arcSweep: Float)

    fun corner(radius: Float, budget: Float, smoothing: Float = SMOOTHING): Corner {
        val r = radius.coerceIn(0f, budget)
        if (r <= 0f) return Corner(0f, 0f, 0f, 0f, 0f, 0f, 0f)
        // Smoothing borrows straight edge beyond the radius; shrink it when the edge isn't long enough.
        val s = min(smoothing, (budget / r - 1f).coerceAtLeast(0f))
        val p = min((1 + s) * r, budget)
        val arcMeasure = 90f * (1 - s)
        val arcSection = sin(rad(arcMeasure / 2)) * r * sqrt(2f)
        val alpha = (90f - arcMeasure) / 2
        val p3ToP4 = r * tan(rad(alpha / 2))
        val beta = 45f * s
        val c = p3ToP4 * cos(rad(beta))
        val d = c * tan(rad(beta))
        val b = ((p - arcSection - c - d) / 3).coerceAtLeast(0f)
        return Corner(r, p, 2 * b, b, c, d, arcMeasure)
    }

    /** Drawing commands, so the same outline feeds Compose paths and the widget's bitmaps. */
    interface Sink {
        fun moveTo(x: Float, y: Float)
        fun lineTo(x: Float, y: Float)
        fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float)
        /** A clockwise arc of [sweep] degrees about (cx, cy) from the current point. */
        fun arc(cx: Float, cy: Float, r: Float, startDeg: Float, sweep: Float)
        fun close()
    }

    /** Traces a w × h squircle with corner [radius], clockwise from the top edge. */
    fun trace(w: Float, h: Float, radius: Float, sink: Sink, smoothing: Float = SMOOTHING) {
        val k = corner(radius, min(w, h) / 2, smoothing)
        val (r, p, a, b, c, d, sweep) = k
        if (r <= 0f) {
            sink.moveTo(0f, 0f); sink.lineTo(w, 0f); sink.lineTo(w, h); sink.lineTo(0f, h); sink.close()
            return
        }
        val arc = sin(rad(sweep / 2)) * r * sqrt(2f)
        // Each corner: ease-in cubic, arc, ease-out cubic (figma-squircle's construction).
        fun arcFrom(x: Float, y: Float, cx: Float, cy: Float) =
            sink.arc(cx, cy, r, deg(atan2(y - cy, x - cx)), sweep)

        // Top right.
        sink.moveTo(w - p, 0f)
        var x = w - p + a + b + c
        var y = d
        sink.cubicTo(w - p + a, 0f, w - p + a + b, 0f, x, y)
        arcFrom(x, y, w - r, r)
        x += arc; y += arc
        sink.cubicTo(x + d, y + c, x + d, y + b + c, x + d, y + a + b + c)
        // Bottom right.
        sink.lineTo(w, h - p)
        x = w; y = h - p
        sink.cubicTo(x, y + a, x, y + a + b, x - d, y + a + b + c)
        x -= d; y += a + b + c
        arcFrom(x, y, w - r, h - r)
        x -= arc; y += arc
        sink.cubicTo(x - c, y + d, x - b - c, y + d, x - a - b - c, y + d)
        // Bottom left.
        sink.lineTo(p, h)
        x = p; y = h
        sink.cubicTo(x - a, y, x - a - b, y, x - a - b - c, y - d)
        x -= a + b + c; y -= d
        arcFrom(x, y, r, h - r)
        x -= arc; y -= arc
        sink.cubicTo(x - d, y - c, x - d, y - b - c, x - d, y - a - b - c)
        // Top left.
        sink.lineTo(0f, p)
        x = 0f; y = p
        sink.cubicTo(x, y - a, x, y - a - b, x + d, y - a - b - c)
        x += d; y -= a + b + c
        arcFrom(x, y, r, r)
        x += arc; y -= arc
        sink.cubicTo(x + c, y - d, x + b + c, y - d, x + a + b + c, y - d)
        sink.close()
    }

    private fun rad(deg: Float) = Math.toRadians(deg.toDouble()).toFloat()
    private fun deg(rad: Float) = Math.toDegrees(rad.toDouble()).toFloat()
}

/** A [Shape] with squircle corners of [radius]. */
class SquircleShape(val radius: Dp, private val smoothing: Float = Squircle.SMOOTHING) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        Squircle.trace(size.width, size.height, with(density) { radius.toPx() }, object : Squircle.Sink {
            override fun moveTo(x: Float, y: Float) = path.moveTo(x, y)
            override fun lineTo(x: Float, y: Float) = path.lineTo(x, y)
            override fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) = path.cubicTo(x1, y1, x2, y2, x3, y3)
            override fun arc(cx: Float, cy: Float, r: Float, startDeg: Float, sweep: Float) =
                path.arcTo(Rect(cx - r, cy - r, cx + r, cy + r), startDeg, sweep, forceMoveTo = false)
            override fun close() = path.close()
        }, smoothing)
        return Outline.Generic(path)
    }

    override fun equals(other: Any?) = other is SquircleShape && other.radius == radius && other.smoothing == smoothing
    override fun hashCode() = 31 * radius.hashCode() + smoothing.hashCode()
    override fun toString() = "SquircleShape($radius)"
}
