/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class Ic { PLAY, PAUSE, PREV, NEXT, SHUFFLE, REPEAT, HEART, HEART_FILLED, SEARCH, HOME, HOME_FILLED, PLUS, BACK, FORWARD, QUEUE, LYRICS, VOLUME, MUTE, EXPAND, PANEL, GEAR, PUZZLE, MORE, CLOSE }

/** Small icons drawn with paths, so they take any colour (the text glyphs of the first version did not). */
@Composable
fun Icon(kind: Ic, tint: Color = Palette.Text, size: Dp = 20.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { drawIcon(kind, tint) }
}

/** A round icon button: dim, white when the pointer is over it, green when [active]. */
@Composable
fun IconBtn(
    kind: Ic, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Palette.TextDim,
    active: Boolean = false, size: Dp = 20.dp, enabled: Boolean = true,
) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val color = when {
        !enabled -> Palette.TextDim.copy(alpha = 0.35f)
        active -> Palette.Accent
        hovered -> Palette.Text
        else -> tint
    }
    Box(modifier.clip(CircleShape).hoverable(src).clickable(enabled = enabled, onClick = onClick).padding(8.dp), contentAlignment = Alignment.Center) {
        Icon(kind, color, size)
    }
}

/** Highlights a row while the pointer is over it. */
@Composable
fun Modifier.rowHover(shape: Shape = RoundedCornerShape(6.dp), selected: Boolean = false): Modifier {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    return this.clip(shape).background(if (selected) Palette.SurfaceHigh else if (hovered) Palette.Hover else Color.Transparent).hoverable(src)
}

private fun DrawScope.drawIcon(kind: Ic, c: Color) {
    val w = size.width
    val h = size.height
    fun p(x: Float, y: Float) = Offset(x * w, y * h)
    val sw = w * 0.1f
    val line = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun poly(vararg pts: Pair<Float, Float>, closed: Boolean = false, fill: Boolean = false) {
        val path = Path()
        pts.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x * w, y * h) else path.lineTo(x * w, y * h) }
        if (closed) path.close()
        drawPath(path, c, style = if (fill) Fill else line)
    }
    when (kind) {
        Ic.PLAY -> poly(0.25f to 0.12f, 0.88f to 0.5f, 0.25f to 0.88f, closed = true, fill = true)
        Ic.PAUSE -> {
            drawRoundRect(c, p(0.2f, 0.12f), androidx.compose.ui.geometry.Size(w * 0.2f, h * 0.76f), androidx.compose.ui.geometry.CornerRadius(w * 0.04f))
            drawRoundRect(c, p(0.6f, 0.12f), androidx.compose.ui.geometry.Size(w * 0.2f, h * 0.76f), androidx.compose.ui.geometry.CornerRadius(w * 0.04f))
        }
        Ic.PREV -> {
            drawRoundRect(c, p(0.16f, 0.17f), androidx.compose.ui.geometry.Size(w * 0.12f, h * 0.66f), androidx.compose.ui.geometry.CornerRadius(w * 0.03f))
            poly(0.86f to 0.17f, 0.36f to 0.5f, 0.86f to 0.83f, closed = true, fill = true)
        }
        Ic.NEXT -> {
            drawRoundRect(c, p(0.72f, 0.17f), androidx.compose.ui.geometry.Size(w * 0.12f, h * 0.66f), androidx.compose.ui.geometry.CornerRadius(w * 0.03f))
            poly(0.14f to 0.17f, 0.64f to 0.5f, 0.14f to 0.83f, closed = true, fill = true)
        }
        Ic.SHUFFLE -> {
            poly(0.06f to 0.72f, 0.3f to 0.72f, 0.62f to 0.28f, 0.84f to 0.28f)
            poly(0.06f to 0.28f, 0.3f to 0.28f, 0.62f to 0.72f, 0.84f to 0.72f)
            poly(0.8f to 0.14f, 0.96f to 0.28f, 0.8f to 0.42f, closed = true, fill = true)
            poly(0.8f to 0.58f, 0.96f to 0.72f, 0.8f to 0.86f, closed = true, fill = true)
        }
        Ic.REPEAT -> {
            poly(0.16f to 0.62f, 0.16f to 0.32f, 0.76f to 0.32f)
            poly(0.84f to 0.38f, 0.84f to 0.68f, 0.24f to 0.68f)
            poly(0.7f to 0.16f, 0.92f to 0.32f, 0.7f to 0.48f, closed = true, fill = true)
            poly(0.3f to 0.52f, 0.08f to 0.68f, 0.3f to 0.84f, closed = true, fill = true)
        }
        Ic.HEART, Ic.HEART_FILLED -> {
            val path = Path().apply {
                moveTo(w * 0.5f, h * 0.88f)
                cubicTo(w * 0.0f, h * 0.5f, w * 0.1f, h * 0.12f, w * 0.32f, h * 0.12f)
                cubicTo(w * 0.43f, h * 0.12f, w * 0.5f, h * 0.2f, w * 0.5f, h * 0.28f)
                cubicTo(w * 0.5f, h * 0.2f, w * 0.57f, h * 0.12f, w * 0.68f, h * 0.12f)
                cubicTo(w * 0.9f, h * 0.12f, w * 1.0f, h * 0.5f, w * 0.5f, h * 0.88f)
                close()
            }
            drawPath(path, c, style = if (kind == Ic.HEART_FILLED) Fill else line)
        }
        Ic.SEARCH -> {
            drawCircle(c, radius = w * 0.28f, center = p(0.43f, 0.43f), style = line)
            drawLine(c, p(0.64f, 0.64f), p(0.9f, 0.9f), strokeWidth = sw, cap = StrokeCap.Round)
        }
        Ic.HOME -> poly(0.1f to 0.48f, 0.5f to 0.12f, 0.9f to 0.48f, 0.8f to 0.48f, 0.8f to 0.88f, 0.2f to 0.88f, 0.2f to 0.48f, closed = true)
        Ic.HOME_FILLED -> poly(0.08f to 0.5f, 0.5f to 0.1f, 0.92f to 0.5f, 0.8f to 0.5f, 0.8f to 0.9f, 0.2f to 0.9f, 0.2f to 0.5f, closed = true, fill = true)
        Ic.PLUS -> { drawLine(c, p(0.5f, 0.15f), p(0.5f, 0.85f), strokeWidth = sw, cap = StrokeCap.Round); drawLine(c, p(0.15f, 0.5f), p(0.85f, 0.5f), strokeWidth = sw, cap = StrokeCap.Round) }
        Ic.BACK -> poly(0.62f to 0.15f, 0.28f to 0.5f, 0.62f to 0.85f)
        Ic.FORWARD -> poly(0.38f to 0.15f, 0.72f to 0.5f, 0.38f to 0.85f)
        Ic.QUEUE -> {
            drawLine(c, p(0.1f, 0.25f), p(0.9f, 0.25f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(c, p(0.1f, 0.5f), p(0.9f, 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(c, p(0.1f, 0.75f), p(0.55f, 0.75f), strokeWidth = sw, cap = StrokeCap.Round)
            poly(0.68f to 0.62f, 0.92f to 0.75f, 0.68f to 0.88f, closed = true, fill = true)
        }
        Ic.LYRICS -> {
            drawRoundRect(c, p(0.1f, 0.14f), androidx.compose.ui.geometry.Size(w * 0.8f, h * 0.62f), androidx.compose.ui.geometry.CornerRadius(w * 0.1f), style = line)
            drawLine(c, p(0.26f, 0.35f), p(0.74f, 0.35f), strokeWidth = sw * 0.8f, cap = StrokeCap.Round)
            drawLine(c, p(0.26f, 0.55f), p(0.58f, 0.55f), strokeWidth = sw * 0.8f, cap = StrokeCap.Round)
            poly(0.3f to 0.76f, 0.3f to 0.92f, 0.46f to 0.76f, closed = true, fill = true)
        }
        Ic.VOLUME, Ic.MUTE -> {
            poly(0.1f to 0.38f, 0.3f to 0.38f, 0.52f to 0.18f, 0.52f to 0.82f, 0.3f to 0.62f, 0.1f to 0.62f, closed = true, fill = true)
            if (kind == Ic.VOLUME) {
                drawArc(c, -50f, 100f, false, p(0.34f, 0.3f), androidx.compose.ui.geometry.Size(w * 0.4f, h * 0.4f), style = line)
                drawArc(c, -50f, 100f, false, p(0.26f, 0.16f), androidx.compose.ui.geometry.Size(w * 0.56f, h * 0.68f), style = line)
            } else {
                drawLine(c, p(0.68f, 0.36f), p(0.92f, 0.64f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(c, p(0.92f, 0.36f), p(0.68f, 0.64f), strokeWidth = sw, cap = StrokeCap.Round)
            }
        }
        Ic.EXPAND -> {
            poly(0.58f to 0.1f, 0.9f to 0.1f, 0.9f to 0.42f)
            poly(0.42f to 0.9f, 0.1f to 0.9f, 0.1f to 0.58f)
            drawLine(c, p(0.9f, 0.1f), p(0.58f, 0.42f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(c, p(0.1f, 0.9f), p(0.42f, 0.58f), strokeWidth = sw, cap = StrokeCap.Round)
        }
        Ic.PANEL -> {
            drawRoundRect(c, p(0.1f, 0.18f), androidx.compose.ui.geometry.Size(w * 0.8f, h * 0.64f), androidx.compose.ui.geometry.CornerRadius(w * 0.08f), style = line)
            drawLine(c, p(0.62f, 0.2f), p(0.62f, 0.8f), strokeWidth = sw, cap = StrokeCap.Round)
        }
        Ic.GEAR -> {
            drawCircle(c, radius = w * 0.17f, center = p(0.5f, 0.5f), style = line)
            drawCircle(c, radius = w * 0.36f, center = p(0.5f, 0.5f), style = Stroke(width = sw * 1.6f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(w * 0.09f, w * 0.1f))))
        }
        Ic.PUZZLE -> {
            drawRoundRect(c, p(0.14f, 0.3f), androidx.compose.ui.geometry.Size(w * 0.62f, h * 0.56f), androidx.compose.ui.geometry.CornerRadius(w * 0.08f), style = line)
            drawCircle(c, radius = w * 0.11f, center = p(0.45f, 0.2f), style = line)
            drawCircle(c, radius = w * 0.11f, center = p(0.86f, 0.58f), style = line)
        }
        Ic.MORE -> listOf(0.2f, 0.5f, 0.8f).forEach { drawCircle(c, radius = w * 0.07f, center = p(it, 0.5f)) }
        Ic.CLOSE -> { drawLine(c, p(0.22f, 0.22f), p(0.78f, 0.78f), strokeWidth = sw, cap = StrokeCap.Round); drawLine(c, p(0.78f, 0.22f), p(0.22f, 0.78f), strokeWidth = sw, cap = StrokeCap.Round) }
    }
}
