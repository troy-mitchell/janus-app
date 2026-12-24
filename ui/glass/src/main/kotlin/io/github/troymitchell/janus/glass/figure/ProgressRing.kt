// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.figure

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Springs
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.min

/**
 * How much of a goal is done, and past it, how far around again: the head then lies on the ring with
 * a shadow. Null: there is no goal, the ring is only a frame. Grows from what it showed last, also
 * when one comes back to the screen.
 */
@Composable
fun ProgressRing(
    progress: Float?,
    modifier: Modifier = Modifier,
    thickness: Dp = 20.dp,
    color: Color = Janus.colors.motion,
    content: @Composable BoxScope.() -> Unit,
) {
    var shown by rememberSaveable { mutableFloatStateOf(0f) }
    val value = remember { Animatable(shown) }
    LaunchedEffect(progress) { value.animateTo(progress ?: 0f, Springs.arrive(.0005f)) { shown = this.value } }
    val dark = Janus.colors.dark
    Box(
        modifier.drawBehind { ring(value.value.coerceAtLeast(0f), thickness.toPx(), color, dark) },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

private fun DrawScope.ring(progress: Float, width: Float, color: Color, dark: Boolean) {
    val side = size.minDimension - width
    val box = Rect(center, side / 2)
    val stroke = Stroke(width, cap = StrokeCap.Round)
    drawCircle(color, side / 2, alpha = if (dark) .17f else .13f, style = Stroke(width))
    if (progress <= 0f) return

    // The tail is a step deeper than the head: one sees where it began, and at a full ring where the
    // head lies on it. The seam of the gradient hides under the round start
    val cap = asin(width / side) * 180 / PI.toFloat()
    val deep = lerp(color, Color.Black, if (dark) .26f else .10f)
    val head = (progress - if (progress < 1f) 0 else progress.toInt()) * 360
    if (progress < 1f) {
        rotate(-90 - cap) {
            val end = min(.999f, (head + 2 * cap) / 360)
            drawArc(
                Brush.sweepGradient(0f to deep, end to color, 1f to color),
                cap,
                head,
                false,
                box.topLeft,
                box.size,
                style = stroke,
            )
        }
    } else {
        // Past the goal the start is covered, and the lap is what lies behind the head
        rotate(head - 90) { drawCircle(Brush.sweepGradient(0f to deep, 1f to color), side / 2, style = Stroke(width)) }
    }
    if (progress >= .97f) {
        rotate(head - 90) {
            val band = Path().apply {
                fillType = PathFillType.EvenOdd
                addOval(box.inflate(width / 2))
                addOval(box.deflate(width / 2))
            }
            val tip = Offset(box.right, center.y)
            clipPath(band) {
                val shadow = Offset(tip.x, tip.y + width * .28f)
                drawCircle(
                    Brush.radialGradient(
                        .45f to Color.Black.copy(alpha = .42f),
                        1f to Color.Transparent,
                        center = shadow,
                        radius = width * .92f,
                    ),
                    width * .92f,
                    shadow,
                )
            }
            drawCircle(color, width / 2, tip)
        }
    }
}
