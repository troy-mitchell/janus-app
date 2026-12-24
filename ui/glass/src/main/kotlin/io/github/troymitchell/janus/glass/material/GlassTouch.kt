// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.material

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.theme.Springs
import kotlin.math.sqrt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** How a piece of glass feels a finger: how firmly, where, and which way it is pulled. */
@Stable
class GlassTouch internal constructor() {
    private val press = Animatable(0f)
    private val pull = Animatable(Offset.Zero, Offset.VectorConverter)

    /** In the pixels of the piece. */
    internal var at by mutableStateOf(Offset.Unspecified)
        private set

    internal val pressure: Float get() = press.value

    /** How far the piece has given way. */
    internal val shift: Offset get() = pull.value

    internal suspend fun down(at: Offset) {
        this.at = at
        press.animateTo(1f, Springs.answer())
    }

    internal suspend fun drag(at: Offset, by: Offset, most: Float) {
        this.at = at
        // It follows less the further it is pulled, and never more than `most`
        val length = by.getDistance()
        pull.snapTo(
            if (length == 0f) Offset.Zero else by / length * (most * length / sqrt(length * length + most * most * 64)),
        )
    }

    internal suspend fun up() = coroutineScope {
        launch { press.animateTo(0f, Springs.answer()) }
        launch { pull.animateTo(Offset.Zero, Springs.answer()) }
    }

    /** The size it swells to, as a factor on both sides. */
    internal fun scale(size: Size, swell: Float): Offset {
        if (size.minDimension <= 0f) return Offset(1f, 1f)
        val grown = 2 * swell * press.value
        return Offset(1 + grown / size.width, 1 + grown / size.height)
    }
}

@Composable
fun rememberGlassTouch(): GlassTouch = remember { GlassTouch() }

/** Let [touch] watch the finger. It takes nothing away from whoever handles the gesture. */
fun Modifier.feels(touch: GlassTouch): Modifier = pointerInput(touch) {
    coroutineScope {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            launch { touch.down(down.position) }
            while (true) {
                val change =
                    awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                launch { touch.drag(change.position, change.position - down.position, 6.dp.toPx()) }
            }
            launch { touch.up() }
        }
    }
}
