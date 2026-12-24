// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * A rectangle whose corners ease into their curve instead of starting it at once: a circle's
 * curvature jumps from nothing to 1/r, and the eye sees where.
 *
 * Each corner is an arc in the middle with a cubic on both sides. [smoothing] is how much of the
 * arc the cubics take, and they need up to 1 + [smoothing] radii of the side. A shape with less
 * room gets less smoothing, down to the plain arc of a capsule.
 */
@Immutable
data class ContinuousShape(val radius: Dp, val smoothing: Float = .6f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(
            continuousPath(
                Rect(0f, 0f, size.width, size.height),
                with(density) { radius.toPx() },
                smoothing,
            ),
        )
}

/** Fully round ends. */
val Capsule = ContinuousShape(1000.dp, 0f)

/** The outline of [ContinuousShape] in [box], for what is drawn and not laid out. */
fun continuousPath(box: Rect, radius: Float, smoothing: Float = .6f): Path {
    val room = min(box.width, box.height) / 2
    val path = Path()
    if (room <= 0f) return path
    val r = min(radius, room)
    if (r <= 0f) return path.apply { addRect(box) }
    val s = min(smoothing, room / r - 1f).coerceIn(0f, 1f)

    // The corner at the top right, seen from its tip: x runs back along the top, y down the side
    val reach = r * (1 + s)
    val arc = PI.toFloat() / 2 * (1 - s)
    val turn = (PI.toFloat() / 2 - arc) / 2
    val chord = r * sin(arc / 2) * sqrt(2f)
    val lead = r * tan(turn / 2)
    val c = lead * cos(turn)
    val d = c * tan(turn)
    val b = (reach - chord - c - d) / 3
    val a = 2 * b

    // One corner is drawn four times, turned about the middle. Width and height swap each time
    path.moveTo(box.center.x, box.top)
    for (quarter in 0..3) {
        val across = if (quarter % 2 == 0) box.width / 2 else box.height / 2
        val down = if (quarter % 2 == 0) box.height / 2 else box.width / 2
        fun at(x: Float, y: Float) = box.center + when (quarter) {
            0 -> Offset(x, y)
            1 -> Offset(-y, x)
            2 -> Offset(-x, -y)
            else -> Offset(y, -x)
        }
        fun ease(from: Offset, to: Offset, end: Offset) = path.cubicTo(from.x, from.y, to.x, to.y, end.x, end.y)
        val start = at(across - reach, -down)
        path.lineTo(start.x, start.y)
        ease(
            at(across - reach + a, -down),
            at(across - reach + a + b, -down),
            at(across - reach + a + b + c, -down + d),
        )
        path.arcTo(
            Rect(at(across - r, -down + r), r),
            startAngleDegrees = -90 + 90f * quarter + turn * 180 / PI.toFloat(),
            sweepAngleDegrees = arc * 180 / PI.toFloat(),
            forceMoveTo = false,
        )
        ease(at(across, -down + reach - a - b), at(across, -down + reach - a), at(across, -down + reach))
    }
    path.close()
    return path
}
