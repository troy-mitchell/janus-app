// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.material.GlassSource
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.glass
import io.github.troymitchell.janus.glass.material.shadowLayer
import io.github.troymitchell.janus.glass.theme.Springs
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * What marks the chosen one of a row of equal things: a quiet bed at rest, and under a finger a lens
 * of glass that follows it and shows larger what it passes. The same in every control, so that one
 * learns it once: *what is held is glass, what is settled is solid.*
 */
@Stable
internal class LensState(start: Int) {
    /** In things from the start of the row, whichever side that is. */
    val place = Animatable(start.toFloat())
    val hold = Animatable(0f)

    suspend fun settle(index: Int) = place.animateTo(index.toFloat(), Springs.travel())
}

/**
 * Choose by touching or sliding over [count] equal things. [onPass] is called for each one the
 * finger comes to, [onPick] once it is lifted. Leaving the row upwards or downwards gives up.
 */
internal fun Modifier.picksWithLens(
    state: LensState,
    count: Int,
    chosen: () -> Int,
    mirrored: Boolean,
    onPass: () -> Unit,
    onPick: (Int) -> Unit,
): Modifier = pointerInput(state, count, mirrored) {
    coroutineScope {
        var moving: Job? = null
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            down.consume()
            val width = size.width.toFloat() / count
            fun placeAt(x: Float) = ((if (mirrored) size.width - x else x) / width - .5f).coerceIn(-.12f, count - .88f)
            var place = placeAt(down.position.x)
            var near = place.roundToInt()
            if (near != chosen()) onPass()
            var given = false
            var caught = false
            launch { state.hold.animateTo(1f, Springs.answer()) }
            moving = launch { state.place.animateTo(place, Springs.travel()) }
            while (true) {
                val change =
                    awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                change.consume()
                if (!change.pressed) break
                val away = maxOf(-change.position.y, change.position.y - size.height)
                given = away > 56.dp.toPx()
                val next = if (given) chosen().toFloat() else placeAt(change.position.x)
                if (next == place) continue
                place = next
                if (place.roundToInt() != near) {
                    near = place.roundToInt()
                    onPass()
                }
                // The lens catches up once, then it is where the finger is
                if (caught || abs(state.place.value - place) < .08f) {
                    caught = true
                    moving?.cancel()
                    moving = launch { state.place.snapTo(place) }
                } else {
                    moving = launch { state.place.animateTo(place, Springs.answer()) }
                }
            }
            val pick = if (given) chosen() else near.coerceIn(0, count - 1)
            onPick(pick)
            moving?.cancel()
            moving = launch { state.settle(pick) }
            launch { state.hold.animateTo(0f, Springs.travel()) }
        }
    }
}

/**
 * The lens itself, over what [source] captured. [rest] is where the settled mark lies; held, the
 * lens is larger than that by [grow], and stretches with its speed like a drop.
 */
@Composable
internal fun Lens(
    source: GlassSource,
    hold: () -> Float,
    speed: () -> Float,
    rest: Density.() -> Rect,
    modifier: Modifier = Modifier,
    grow: Float = 8f,
    style: GlassStyle = GlassStyle.Lens,
) {
    Layout(
        content = {
            Box(
                Modifier.shadowLayer(style.reach) {
                    alpha = (hold() * 1.4f).coerceIn(0f, 1f)
                }.glass(style, 1000.dp, source = source),
            )
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val held = hold()
        val stretch = (abs(speed()) / 60f).coerceIn(0f, .18f)
        val box = rest().inflate(grow.dp.toPx() * held)
        val width = (box.width * (1 + stretch)).roundToInt().coerceAtLeast(0)
        val height = (box.height * (1 - stretch * .7f)).roundToInt().coerceAtLeast(0)
        val lens = measurables.first().measure(
            Constraints.fixed(
                if (held < .01f) 0 else width,
                if (held < .01f) 0 else height,
            ),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            lens.place((box.center.x - lens.width / 2f).roundToInt(), (box.center.y - lens.height / 2f).roundToInt())
        }
    }
}
