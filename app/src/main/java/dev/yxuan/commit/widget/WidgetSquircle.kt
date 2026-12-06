package dev.yxuan.commit.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.unit.ColorProvider
import dev.yxuan.commit.ui.theme.Squircle
import kotlin.math.roundToInt

/**
 * Squircles for the widget. Glance's cornerRadius only clips to circular corners, so the corners
 * are drawn into small white bitmaps (tinted to the colour) and the straight runs between them are
 * plain coloured boxes. Nothing overlaps, so the panel's see-through colour stays even.
 *
 * Launchers tint images with SRC_ATOP, which blends a see-through tint onto the white instead of
 * making it see-through, so the tint is always opaque and any transparency is drawn into the
 * bitmap itself ([alpha]).
 */
internal object SquircleBitmaps {
    enum class Part { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, LEFT, RIGHT, WHOLE }

    private val cache = HashMap<List<Any>, Bitmap>()

    /** A [side]-px square squircle cut into [part]; the same object for the same inputs. */
    @Synchronized
    fun get(side: Int, radius: Float, part: Part, alpha: Float = 1f): Bitmap = cache.getOrPut(listOf(side, radius.roundToInt(), part, alpha)) {
        val whole = cache.getOrPut(listOf(side, radius.roundToInt(), Part.WHOLE, alpha)) { draw(side, radius, alpha) }
        val h = side / 2
        when (part) {
            Part.WHOLE -> whole
            Part.TOP_LEFT -> Bitmap.createBitmap(whole, 0, 0, h, h)
            Part.TOP_RIGHT -> Bitmap.createBitmap(whole, side - h, 0, h, h)
            Part.BOTTOM_LEFT -> Bitmap.createBitmap(whole, 0, side - h, h, h)
            Part.BOTTOM_RIGHT -> Bitmap.createBitmap(whole, side - h, side - h, h, h)
            Part.LEFT -> Bitmap.createBitmap(whole, 0, 0, h, side)
            Part.RIGHT -> Bitmap.createBitmap(whole, side - h, 0, h, side)
        }
    }

    private fun draw(side: Int, radius: Float, alpha: Float): Bitmap {
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val path = Path()
        Squircle.trace(side.toFloat(), side.toFloat(), radius, object : Squircle.Sink {
            override fun moveTo(x: Float, y: Float) = path.moveTo(x, y)
            override fun lineTo(x: Float, y: Float) = path.lineTo(x, y)
            override fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) = path.cubicTo(x1, y1, x2, y2, x3, y3)
            override fun arc(cx: Float, cy: Float, r: Float, startDeg: Float, sweep: Float) =
                path.arcTo(RectF(cx - r, cy - r, cx + r, cy + r), startDeg, sweep, false)
            override fun close() = path.close()
        })
        Canvas(bmp).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; this.alpha = (alpha * 255).roundToInt() })
        return bmp
    }
}

@Composable
private fun px(dp: Dp): Int = (dp.value * LocalContext.current.resources.displayMetrics.density).roundToInt().coerceAtLeast(2)

@Composable
private fun Corner(side: Int, radiusPx: Float, part: SquircleBitmaps.Part, color: ColorProvider, modifier: GlanceModifier, alpha: Float = 1f) {
    Image(
        ImageProvider(SquircleBitmaps.get(side, radiusPx, part, alpha)),
        contentDescription = null,
        colorFilter = ColorFilter.tint(color),
        contentScale = ContentScale.FillBounds,
        modifier = modifier,
    )
}

/**
 * The widget's panel: a squircle of [radius] filling [modifier], [content] on top. [color] fills
 * the straight runs; the corners are [solid] (the same colour, opaque) drawn at [alpha].
 */
@Composable
internal fun SquirclePanel(radius: Dp, color: ColorProvider, solid: ColorProvider, alpha: Float, modifier: GlanceModifier, content: @Composable () -> Unit) {
    // Corners are a quarter of a square twice their reach: the square's own corners never meet.
    // The bitmap is exactly as many pixels as the corner view, so the launcher never rescales it:
    // a rescaled edge blends with what is behind it and shows as a faint line against the straight runs.
    val reach = radius * (1 + Squircle.SMOOTHING)
    val side = px(reach) * 2
    val r = side * (radius / (reach * 2))
    Box(modifier) {
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth().height(reach)) {
                Corner(side, r, SquircleBitmaps.Part.TOP_LEFT, solid, GlanceModifier.size(reach), alpha)
                Box(GlanceModifier.defaultWeight().fillMaxHeight().background(color)) {}
                Corner(side, r, SquircleBitmaps.Part.TOP_RIGHT, solid, GlanceModifier.size(reach), alpha)
            }
            Box(GlanceModifier.fillMaxWidth().defaultWeight().background(color)) {}
            Row(GlanceModifier.fillMaxWidth().height(reach)) {
                Corner(side, r, SquircleBitmaps.Part.BOTTOM_LEFT, solid, GlanceModifier.size(reach), alpha)
                Box(GlanceModifier.defaultWeight().fillMaxHeight().background(color)) {}
                Corner(side, r, SquircleBitmaps.Part.BOTTOM_RIGHT, solid, GlanceModifier.size(reach), alpha)
            }
        }
        content()
    }
}

/**
 * A button's [color] squircle, [height] tall: a rounded half-cap, [content] on a plain middle, the
 * other cap. It is as wide as [content] needs, or, with [stretch], fills the width [modifier] gives
 * it. The caps are siblings of the content, not a layer behind it: a fill-the-parent layer makes a
 * button with no width of its own take the whole row.
 */
@Composable
internal fun SquircleBar(height: Dp, radius: Dp, color: ColorProvider, stretch: Boolean, modifier: GlanceModifier, content: @Composable () -> Unit) {
    val side = px(height)
    val r = side * (radius.coerceAtMost(height / 2) / height)
    val cap = height / 2
    Row(modifier.height(height)) {
        Corner(side, r, SquircleBitmaps.Part.LEFT, color, GlanceModifier.width(cap).fillMaxHeight())
        val middle = if (stretch) GlanceModifier.defaultWeight() else GlanceModifier
        Box(middle.fillMaxHeight().background(color), contentAlignment = Alignment.Center) { content() }
        Corner(side, r, SquircleBitmaps.Part.RIGHT, color, GlanceModifier.width(cap).fillMaxHeight())
    }
}

/** A [size]-square [color] squircle, for the round-ish icon buttons. */
@Composable
internal fun SquircleTile(size: Dp, radius: Dp, color: ColorProvider) {
    val side = px(size)
    Corner(side, side * (radius.coerceAtMost(size / 2) / size), SquircleBitmaps.Part.WHOLE, color, GlanceModifier.fillMaxSize())
}

/**
 * Corner radius of the widget's buttons. They sit [WIDGET_BOTTOM_PADDING] above the panel's bottom
 * edge, so outer = inner + padding gives panel radius − that padding.
 */
internal val LocalWidgetButtonRadius = compositionLocalOf { 18.dp }

internal val WIDGET_BOTTOM_PADDING = 14.dp

/** The panel radius: the theme's, or the launcher's own widget radius for the default theme. */
@Composable
internal fun widgetRadius(theme: dev.yxuan.commit.domain.theme.ActiveTheme): Dp {
    if (theme.usesSystemRadius() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val res = LocalContext.current.resources
        return (res.getDimension(android.R.dimen.system_app_widget_background_radius) / res.displayMetrics.density).dp
    }
    return theme.spec.cornerRadius.dp
}

internal fun buttonRadiusFor(panel: Dp): Dp = (panel - WIDGET_BOTTOM_PADDING).coerceIn(6.dp, 22.dp)
