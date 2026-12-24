// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import android.graphics.BlurMaskFilter
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.theme.continuousPath

/** How far around it the shadow of a [knob] can be seen. */
internal val KnobReach = 8.dp

/** The thumb of a switch or slider at rest: solid and white, and still to be seen on a white card. */
internal fun DrawScope.knob(box: Rect, alpha: Float) {
    if (alpha <= 0f) return
    drawIntoCanvas { canvas ->
        val shadow = Paint().apply {
            color = Color.Black.copy(alpha = .22f * alpha)
            nativePaint.maskFilter = BlurMaskFilter(3.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawPath(continuousPath(box.translate(0f, 1.5.dp.toPx()), box.minDimension / 2), shadow)
    }
    val line = box.inflate(.5.dp.toPx())
    drawPath(continuousPath(line, line.minDimension / 2), Color.Black, alpha = .09f * alpha)
    drawPath(continuousPath(box, box.minDimension / 2), Color.White, alpha = alpha)
}
