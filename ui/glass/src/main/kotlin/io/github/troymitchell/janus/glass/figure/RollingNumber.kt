// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.figure

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Springs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A formatted number whose figures roll to the next value, upwards when it grows. At rest every
 * figure has its own width, as text of this size should; on the way the widths change with it, so
 * that nothing jumps. If there is not enough room it gets smaller, never cut.
 *
 * [value] only says which way to roll. Null: no direction, the figures change in place.
 */
@Composable
fun RollingNumber(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    value: Int? = text.filter(Char::isDigit).toIntOrNull(),
    color: Color = Janus.colors.ink,
) {
    // Figures run from left to right in every script
    val measurer = rememberTextMeasurer(cacheSize = 32)
    var from by remember { mutableStateOf(text) }
    var to by remember { mutableStateOf(text) }
    var last by remember { mutableStateOf(value) }
    var up by remember { mutableFloatStateOf(0f) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(text) {
        if (text == to) return@LaunchedEffect
        from = to
        to = text
        up = if (value == null || last == null) {
            0f
        } else if (value >= last!!) {
            1f
        } else {
            -1f
        }
        last = value
        progress.snapTo(0f)
        progress.animateTo(1f, Springs.arrive())
    }
    var cells by remember { mutableStateOf(emptyList<Cell>()) }
    Layout(
        {},
        modifier
            .semantics { this.text = AnnotatedString(text) }
            .drawBehind {
                val p = progress.value
                var x =
                    size.width - (size.width - cells.sumOf { lerp(it.before, it.after, p).toDouble() }.toFloat()) / 2
                cells.forEachIndexed { index, cell ->
                    val width = lerp(cell.before, cell.after, p)
                    x -= width
                    if (cell.same) {
                        cell.new?.let { drawText(it, color, Offset(x, 0f)) }
                    } else {
                        // The figures at the end arrive first, as on a counter
                        val own = (p * (1 + .12f * index) - .12f * index).coerceIn(0f, 1f)
                        val way = size.height * .45f * up
                        cell.old?.let {
                            drawText(
                                it,
                                color,
                                Offset(x + (width - it.size.width) / 2, -way * own),
                                alpha = 1 - own,
                            )
                        }
                        cell.new?.let {
                            drawText(it, color, Offset(x + (width - it.size.width) / 2, way * (1 - own)), alpha = own)
                        }
                    }
                }
            },
    ) { _, constraints ->
        fun cells(style: TextStyle) = cells(measurer, style, from, to)
        var made = cells(style)
        val widest = max(made.sumOf { it.before.toDouble() }, made.sumOf { it.after.toDouble() }).toFloat()
        if (constraints.hasBoundedWidth && widest > constraints.maxWidth) {
            val fit = constraints.maxWidth / widest * .99f
            made = cells(style.copy(fontSize = style.fontSize * fit, lineHeight = style.lineHeight * fit))
        }
        cells = made
        val p = progress.value
        val width = made.sumOf { lerp(it.before, it.after, p).toDouble() }.toFloat().roundToInt()
        val height = made.maxOfOrNull { max(it.old?.size?.height ?: 0, it.new?.size?.height ?: 0) } ?: 0
        val baseline = made.firstNotNullOfOrNull { it.new }?.firstBaseline?.roundToInt() ?: 0
        layout(
            width.coerceIn(constraints.minWidth, constraints.maxWidth),
            height,
            mapOf(FirstBaseline to baseline, LastBaseline to baseline),
        ) {}
    }
}

/** One place of the number, counted from its end. Its widths are those it has in the whole text, with kerning. */
private class Cell(
    val old: TextLayoutResult?,
    val new: TextLayoutResult?,
    val before: Float,
    val after: Float,
    val same: Boolean,
)

private fun cells(measurer: TextMeasurer, style: TextStyle, from: String, to: String): List<Cell> {
    val line = Constraints()
    fun glyph(
        text: String,
        at: Int,
    ) = text.getOrNull(at)?.let {
        measurer.measure(it.toString(), style, constraints = line, layoutDirection = LayoutDirection.Ltr)
    }
    fun width(whole: TextLayoutResult, at: Int): Float {
        if (at < 0) return 0f
        val end = if (at + 1 < whole.layoutInput.text.length) {
            whole.getHorizontalPosition(at + 1, true)
        } else {
            whole.size.width.toFloat()
        }
        return end - whole.getHorizontalPosition(at, true)
    }
    val before = measurer.measure(from, style, constraints = line, layoutDirection = LayoutDirection.Ltr)
    val after = measurer.measure(to, style, constraints = line, layoutDirection = LayoutDirection.Ltr)
    return List(max(from.length, to.length)) { index ->
        val a = from.length - 1 - index
        val b = to.length - 1 - index
        Cell(glyph(from, a), glyph(to, b), width(before, a), width(after, b), from.getOrNull(a) == to.getOrNull(b))
    }
}
