package org.pyfold.yoloweather

import android.animation.ValueAnimator
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.pyfold.yoloweather.design.Motion
import org.pyfold.yoloweather.design.figurePath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

private val sunColor = Color(0xFFFFC64D)
private val moonColor = Color(0xFFE9E4FF)

/** A cloud one unit wide with its middle at the origin. */
private val cloudShape = Path().apply {
    addRoundRect(RoundRect(Rect(-0.5f, 0f, 0.5f, 0.3f), CornerRadius(0.15f)))
    addOval(Rect(Offset(-0.2f, 0.03f), 0.2f))
    addOval(Rect(Offset(0.12f, -0.04f), 0.27f))
}

/** The lit part of the moon, one unit in radius. */
fun moonShape(phase: Float): Path {
    val full = Path().apply { addOval(Rect(Offset.Zero, 1f)) }
    if (abs(phase - 0.5f) < 0.03f) return full
    // the edge of the shadow is an ellipse; at the quarters it is a straight line
    val k = kotlin.math.cos(phase * 2 * PI).toFloat()
    val right = phase < 0.5f
    val half = Path().apply { addRect(if (right) Rect(0f, -1f, 1f, 1f) else Rect(-1f, -1f, 0f, 1f)) }
    val lit = Path().apply { op(full, half, PathOperation.Intersect) }
    val edge = Path().apply { addOval(Rect(-abs(k), -1f, abs(k), 1f)) }
    return Path().apply { op(lit, edge, if (k > 0) PathOperation.Difference else PathOperation.Union) }
}

private inline fun DrawScope.put(x: Float, y: Float, scale: Float, turn: Float = 0f, draw: DrawScope.() -> Unit) = withTransform({
    translate(x, y)
    rotate(turn, Offset.Zero)
    scale(scale, scale, Offset.Zero)
}) { draw() }

/** The little coloured picture of the weather in lists, on the chart and in the widget. */
fun DrawScope.weather(kind: Kind, day: Boolean, phase: Float, cloud: Color = Color(0xFFB9C3D9), night: Color = moonColor) {
    val s = size.minDimension
    fun light(x: Float, y: Float, r: Float) = put(s * x, s * y, s * r) {
        if (day) drawPath(sunIcon, sunColor) else {
            drawCircle(night.copy(alpha = 0.28f), 0.86f, Offset.Zero)
            withTransform({ scale(0.86f, 0.86f, Offset.Zero) }) { drawPath(moonShape(phase), night) }
        }
    }
    fun cloud(y: Float, w: Float = 0.84f, x: Float = 0.5f) = put(s * x, s * y, s * w) { drawPath(cloudShape, cloud) }
    fun drops(color: Color, xs: List<Float>) = xs.forEachIndexed { i, x ->
        drawLine(color, Offset(s * x, s * (0.76f + i % 2 * 0.04f)), Offset(s * (x - 0.05f), s * (0.9f + i % 2 * 0.04f)), s * 0.075f, StrokeCap.Round)
    }
    when (kind) {
        Kind.CLEAR -> light(0.5f, 0.5f, 0.42f)
        Kind.PARTLY -> { light(0.65f, 0.36f, 0.3f); cloud(0.58f, 0.74f, 0.42f) }
        Kind.CLOUDY -> cloud(0.46f, 0.9f)
        Kind.FOG -> { cloud(0.3f, 0.74f); for (i in 0..1) drawLine(cloud, Offset(s * (0.2f + i * 0.08f), s * (0.72f + i * 0.15f)), Offset(s * (0.72f + i * 0.08f), s * (0.72f + i * 0.15f)), s * 0.08f, StrokeCap.Round) }
        Kind.RAIN -> { cloud(0.36f); drops(Color(0xFF4FA3FF), listOf(0.32f, 0.53f, 0.74f)) }
        Kind.SNOW -> { cloud(0.36f); listOf(0.28f to 0.8f, 0.5f to 0.88f, 0.72f to 0.8f).forEach { (x, y) -> drawCircle(Color(0xFF8FD3FF), s * 0.06f, Offset(s * x, s * y)) } }
        Kind.STORM -> {
            cloud(0.34f)
            drawPath(Path().apply { moveTo(s * 0.55f, s * 0.6f); lineTo(s * 0.38f, s * 0.82f); lineTo(s * 0.49f, s * 0.82f); lineTo(s * 0.43f, s); lineTo(s * 0.64f, s * 0.75f); lineTo(s * 0.52f, s * 0.75f); close() }, sunColor)
        }
    }
}

private val sunIcon by lazy { figurePath("cookie") }

@Composable
fun WeatherIcon(code: Int, day: Boolean, size: Dp, modifier: Modifier = Modifier, phase: Float = 0.12f) {
    val dark = darkTheme()
    Canvas(modifier.size(size)) { weather(kind(code), day, phase, cloudInk(dark), moonInk(dark)) }
}

@Composable
fun darkTheme() = androidx.compose.material3.MaterialTheme.colorScheme.background.let { it.red + it.green + it.blue < 1.5f }

fun cloudInk(dark: Boolean) = if (dark) Color(0xFFB9C3D9) else Color(0xFF8391AD)

fun moonInk(dark: Boolean) = if (dark) moonColor else Color(0xFF6A62B0)

/** Top and bottom of the sky; white text is readable on all of them. */
fun skyColors(kind: Kind, day: Boolean, dusk: Boolean): Pair<Color, Color> = when {
    kind == Kind.STORM -> Color(0xFF241B45) to Color(0xFF4F3F7A)
    dusk && kind in setOf(Kind.CLEAR, Kind.PARTLY) -> Color(0xFF3B2E7E) to Color(0xFFB8505A)
    !day && kind == Kind.CLEAR -> Color(0xFF0D1030) to Color(0xFF2F3478)
    !day && kind == Kind.PARTLY -> Color(0xFF12152F) to Color(0xFF363C70)
    !day -> Color(0xFF171B2B) to Color(0xFF363F58)
    kind == Kind.CLEAR -> Color(0xFF1B56C4) to Color(0xFF3A78D6)
    kind == Kind.PARTLY -> Color(0xFF2A5DB4) to Color(0xFF4878BD)
    kind == Kind.CLOUDY -> Color(0xFF45566F) to Color(0xFF66788F)
    kind == Kind.FOG -> Color(0xFF56626F) to Color(0xFF6F7B86)
    kind == Kind.RAIN -> Color(0xFF274862) to Color(0xFF45708A)
    else -> Color(0xFF41618A) to Color(0xFF6482A6)
}

private class Bit(r: Random) {
    val x = r.nextFloat()
    val y = r.nextFloat()
    val z = r.nextFloat()
}

/** The sky behind the big number. It moves only while it is on the screen. */
@Composable
fun Sky(h: Hour, dusk: Boolean, phase: Float, figure: String, alive: Boolean, modifier: Modifier = Modifier) {
    val kind = kind(h.code)
    val (a, b) = skyColors(kind, h.day, dusk)
    val top by animateColorAsState(a, Motion.fade(), label = "top")
    val bottom by animateColorAsState(b, Motion.fade(), label = "bottom")
    // both lights slide along the same arc, one of them always under the edge
    val sun by animateFloatAsState(if (h.day) 1f else 0f, Motion.fade(), label = "sun")
    val open by animateFloatAsState(when (kind) { Kind.CLEAR -> 1f; Kind.PARTLY -> 0.95f; Kind.CLOUDY -> 0.12f; else -> 0f }, Motion.fade(), label = "open")
    val clouds by animateFloatAsState(when (kind) { Kind.CLEAR -> h.cloud / 400f; Kind.PARTLY -> 0.5f; else -> 1f }, Motion.fade(), label = "clouds")
    val rain by animateFloatAsState(when (kind) { Kind.RAIN -> 0.35f + (h.rain / 5).coerceAtMost(0.65f); Kind.STORM -> 1f; else -> 0f }, Motion.fade(), label = "rain")
    val snow by animateFloatAsState(if (kind == Kind.SNOW) 0.45f + (h.rain / 2).coerceAtMost(0.55f) else 0f, Motion.fade(), label = "snow")
    val fog by animateFloatAsState(if (kind == Kind.FOG) 1f else 0f, Motion.fade(), label = "fog")
    var t by remember { mutableFloatStateOf(12f) }
    val moving = alive && remember { ValueAnimator.areAnimatorsEnabled() }
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos {
            t += ((it - last) / 1e9f).coerceIn(0f, 0.1f)
            last = it
        }
    }
    val bits = remember { Random(7).let { r -> List(90) { Bit(r) } } }
    val sunPath = remember(figure) { figurePath(figure) }
    val moonPath = remember(phase) { moonShape(phase) }
    val wind = h.wind.coerceAtMost(20f)
    Canvas(modifier) {
        val w = size.width
        val u = size.width.coerceAtMost(420.dp.toPx())
        drawRect(Brush.verticalGradient(listOf(top, bottom)))
        val night = 1 - sun
        if (night > 0.01f && open > 0.05f) for (i in 0 until 55) {
            val p = bits[i]
            val shine = 0.35f + 0.65f * abs(sin(t * (0.4f + p.z) + p.x * 9))
            drawCircle(Color.White.copy(alpha = shine * night * open * 0.9f), (0.7f + p.z * 1.2f).dp.toPx(), Offset(p.x * w, p.y * size.height * 0.75f))
        }
        val x = w - u * 0.24f
        val y = u * 0.33f
        if (open > 0.01f) {
            put(x, y + (1 - sun) * u * 0.7f, u * 0.17f, t * 5) {
                drawCircle(sunColor.copy(alpha = 0.10f * open * sun), 1.85f, Offset.Zero)
                drawCircle(sunColor.copy(alpha = 0.14f * open * sun), 1.42f, Offset.Zero)
                drawPath(sunPath, sunColor.copy(alpha = open * sun))
            }
            put(x, y + sun * u * 0.7f, u * 0.125f, -18f) {
                drawCircle(moonColor.copy(alpha = 0.08f * open * night), 1.6f, Offset.Zero)
                drawCircle(moonColor.copy(alpha = 0.13f * open * night), 1f, Offset.Zero)
                drawPath(moonPath, moonColor.copy(alpha = open * night))
            }
        }
        if (clouds > 0.02f) for (i in 0 until 5) {
            val p = bits[i + 60]
            val size1 = u * (0.34f + p.z * 0.3f)
            val span = w + size1 * 1.4f
            val cx = ((p.x + i * 0.21f) * span + t * (3 + wind * 1.3f) * (0.5f + p.z) * density).mod(span) - size1 * 0.7f
            put(cx, u * (0.12f + i % 3 * 0.13f) + p.y * u * 0.06f, size1) { drawPath(cloudShape, Color.White.copy(alpha = (0.10f + p.z * 0.10f) * clouds)) }
        }
        if (fog > 0.01f) for (i in 0 until 6) {
            val shift = sin(t * 0.25f + i * 1.7f) * u * 0.08f
            drawLine(Color.White.copy(alpha = 0.10f * fog), Offset(w * 0.08f + shift, size.height * (0.2f + i * 0.13f)), Offset(w * 0.92f + shift, size.height * (0.2f + i * 0.13f)), u * 0.075f, StrokeCap.Round)
        }
        if (rain > 0.01f) for (i in 0 until (90 * rain).toInt()) {
            val p = bits[i]
            val k = (p.y + t * (0.9f + p.z * 0.6f)).mod(1.1f) - 0.05f
            val lean = wind * 0.012f
            val len = u * (0.035f + p.z * 0.035f)
            val at = Offset(((p.x + 0.3f - k * lean * 2) * w).mod(w), k * size.height)
            drawLine(Color.White.copy(alpha = 0.18f + p.z * 0.25f), at, Offset(at.x - len * lean * 2.5f, at.y + len), 2.2.dp.toPx(), StrokeCap.Round)
        }
        if (snow > 0.01f) for (i in 0 until (90 * snow).toInt()) {
            val p = bits[i]
            val k = (p.y + t * (0.07f + p.z * 0.09f)).mod(1.1f) - 0.05f
            val sway = sin(t * (0.5f + p.z) + p.x * 20) * 0.025f - k * wind * 0.02f
            drawCircle(Color.White.copy(alpha = 0.4f + p.z * 0.45f), (1.6f + p.z * 2.6f).dp.toPx(), Offset(((p.x + sway).mod(1f)) * w, k * size.height))
        }
        if (kind == Kind.STORM && moving) {
            val beat = t.mod(6.5f)
            // soft and rare: a hard flicker is dangerous for some people
            if (beat < 0.5f) drawRect(Color.White.copy(alpha = 0.16f * (1 - beat / 0.5f)))
        }
        drawRect(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.22f)))
    }
}
