// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.em
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.continuousPath

/** What stands on the drawn screen. */
internal data class WatchFace(val time: String, val date: String, val steps: String?, val share: Float?)

/** The screen of the watch, in its pixels. */
private const val WIDE = 410f
private const val TALL = 494f

/** Around the screen: the case on each side, and the part of the strap that shows above and below. */
private const val CASE = 26f
private const val STRAP = 128f
private const val CROWN = 20f

/**
 * The watch, drawn: a screen of 410 by 494 pixels in its case, the crown at the right, and a face
 * with what the real one shows. [awake] false dims the face: nobody knows what is on it now.
 */
@Composable
internal fun WatchFigure(face: WatchFace, spoken: String, modifier: Modifier = Modifier, awake: Boolean = true) {
    val measurer = rememberTextMeasurer(16)
    val bold = Janus.type.action
    val dark = Janus.colors.dark
    Spacer(
        modifier.aspectRatio((WIDE + 2 * CASE + 2 * CROWN) / (TALL + 2 * CASE + 2 * STRAP))
            .semantics {
                contentDescription = spoken
                role = Role.Image
            }
            .drawBehind {
                val unit = size.width / (WIDE + 2 * CASE + 2 * CROWN)
                val screen = Rect(Offset((CASE + CROWN) * unit, (STRAP + CASE) * unit), Size(WIDE * unit, TALL * unit))
                strap(screen, unit, dark)
                case(screen, unit)
                face(face, screen, unit, measurer, bold, if (awake) 1f else .45f)
            },
    )
}

private fun DrawScope.strap(screen: Rect, unit: Float, dark: Boolean) {
    val color = if (dark) Color(0xFF2B2B31) else Color(0xFF34343B)
    val near = screen.width * .39f
    val far = screen.width * .33f
    fun band(from: Float, to: Float) = Path().apply {
        moveTo(screen.center.x - near, from)
        cubicTo(
            screen.center.x - near,
            from + (to - from) * .5f,
            screen.center.x - far,
            from + (to - from) * .4f,
            screen.center.x - far,
            to,
        )
        lineTo(screen.center.x + far, to)
        cubicTo(
            screen.center.x + far,
            from + (to - from) * .4f,
            screen.center.x + near,
            from + (to - from) * .5f,
            screen.center.x + near,
            from,
        )
        close()
    }
    // The strap goes on around a wrist one does not see
    val top = screen.top - CASE * unit
    val bottom = screen.bottom + CASE * unit
    drawPath(
        band(top + 40 * unit, 0f),
        Brush.verticalGradient(0f to Color.Transparent, .75f to color, 1f to color, startY = 0f, endY = top),
    )
    drawPath(
        band(bottom - 40 * unit, size.height),
        Brush.verticalGradient(
            0f to color,
            .25f to color,
            1f to Color.Transparent,
            startY = bottom,
            endY = size.height,
        ),
    )
}

private fun DrawScope.case(screen: Rect, unit: Float) {
    val body = screen.inflate(CASE * unit)
    val round = 128 * unit
    // The crown, with its grip
    val crown = Rect(Offset(body.right - 4 * unit, body.top + body.height * .27f), Size(20 * unit, 92 * unit))
    drawPath(
        continuousPath(crown, 8 * unit),
        Brush.horizontalGradient(
            listOf(Color(0xFF55555C), Color(0xFF9A9AA2), Color(0xFF3A3A40)),
            crown.left,
            crown.right,
        ),
    )
    for (line in 1..8) {
        val y = crown.top + crown.height * line / 9
        drawLine(
            Color.Black,
            Offset(crown.left + 6 * unit, y),
            Offset(crown.right - 2 * unit, y),
            2.4f * unit,
            alpha = .38f,
        )
    }
    val key = Rect(Offset(body.right - 4 * unit, body.top + body.height * .56f), Size(9 * unit, 104 * unit))
    drawPath(continuousPath(key, 5 * unit), Color(0xFF5B5B62))

    drawPath(
        continuousPath(body, round),
        Brush.linearGradient(
            listOf(Color(0xFF8E8E96), Color(0xFF3C3C42), Color(0xFF26262B), Color(0xFF5A5A62)),
            body.topLeft,
            body.bottomRight,
        ),
    )
    drawPath(continuousPath(body.deflate(1.5f * unit), round), Color.White, alpha = .28f, style = Stroke(1.6f * unit))
    // The glass over the screen begins before the pixels do
    drawPath(continuousPath(screen.inflate(13 * unit), round - 13 * unit), Color.Black)
}

private fun DrawScope.face(
    face: WatchFace,
    screen: Rect,
    unit: Float,
    measurer: TextMeasurer,
    style: TextStyle,
    light: Float,
) {
    fun text(text: String, pixels: Float, color: Color, spacing: Float = 0f) =
        measurer.measure(
            text,
            style.copy(
                color = color,
                fontSize = (pixels * unit).toSp(),
                lineHeight = (pixels * 1.1f * unit).toSp(),
                letterSpacing = spacing.em,
            ),
            maxLines = 1,
            softWrap = false,
            layoutDirection = LayoutDirection.Ltr,
        )
    val green = Color(0xFF30D158)
    val margin = 40 * unit

    val date = text(face.date, 32f, Color(0xFF64D2FF))
    drawText(date, topLeft = Offset(screen.left + margin, screen.top + 44 * unit), alpha = light)

    var time = text(face.time, 148f, Color.White, -.045f)
    val room = screen.width - 2 * margin + 8 * unit
    if (time.size.width > room) time = text(face.time, 148f * room / time.size.width, Color.White, -.045f)
    drawText(
        time,
        topLeft = Offset(
            screen.left + margin - 4 * unit,
            screen.top + 172 * unit - time.size.height / 2f + 32 * unit,
        ),
        alpha = light,
    )

    if (face.steps == null) return
    val ring = Rect(Offset(screen.left + margin, screen.bottom - 152 * unit), Size(100 * unit, 100 * unit))
    val stroke = Stroke(14 * unit, cap = StrokeCap.Round)
    drawCircle(green, ring.width / 2 - 7 * unit, ring.center, alpha = .25f * light, style = Stroke(14 * unit))
    if (face.share != null && face.share > 0) {
        drawArc(
            green,
            -90f,
            360 * face.share.coerceAtMost(1f),
            false,
            ring.deflate(7 * unit).topLeft,
            ring.deflate(7 * unit).size,
            light,
            stroke,
        )
    }
    val steps = text(face.steps, 56f, green)
    drawText(steps, topLeft = Offset(ring.right + 26 * unit, ring.center.y - steps.size.height / 2f), alpha = light)
}
