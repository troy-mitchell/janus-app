// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.figure

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalResources
import io.github.troymitchell.janus.glass.R
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Springs

/**
 * The sky of the launcher icon, behind the way to the first watch: the night with the Milky Way in
 * the dark theme, the dawn in the light one. It is not like [LivingBackground], which tells the hour.
 *
 * It fills the window and covers everything behind it. When there is a watch it is not [shown] any
 * more and gives way to what is there. It does not move: it is drawn once, and again only where the
 * [words] on it have moved.
 */
@Composable
fun BeginSky(shown: Boolean, words: SkyWords, modifier: Modifier = Modifier) {
    val strength by animateFloatAsState(if (shown) 1f else 0f, Springs.arrive(), label = "sky")
    val there by remember { derivedStateOf { strength > 0f } }
    if (!there) return
    val dark = Janus.colors.dark
    val colors = Janus.colors.begin
    val resources = LocalResources.current
    val river = remember(dark) {
        // Fewer in the morning: the day begins
        MilkyWay.read(resources.openRawResource(if (dark) R.raw.stars_night else R.raw.stars_dawn))
    }
    Spacer(
        modifier.fillMaxSize().graphicsLayer {
            alpha = strength
            // A ring that travels in front of the sky then costs a copy of it, not every star
            compositingStrategy = CompositingStrategy.Offscreen
        }.drawWithCache {
            val (width, height) = size
            val sky = Brush.verticalGradient(*colors.sky.toTypedArray())
            val warm = glow(colors.glow.first, Offset(width * .05f, width * .92f), width * .7f)
            val cool = glow(colors.glow.second, Offset(width * .95f, width * .62f), width * .75f)
            val stars = river.on(size, density, words.places.values).map {
                val (diameter, opacity) = StarSizes[it.look.size]
                it.points to Paint().apply {
                    style = PaintingStyle.Stroke
                    strokeCap = StrokeCap.Round
                    strokeWidth = diameter * density
                    color = colors.stars[it.look.color].let { star -> star.copy(alpha = star.alpha * opacity) }
                }
            }
            onDrawBehind {
                drawRect(sky)
                drawRect(warm)
                drawRect(cool)
                drawIntoCanvas { canvas ->
                    stars.forEach { (points, paint) -> canvas.drawRawPoints(PointMode.Points, points, paint) }
                }
            }
        },
    )
}

private fun glow(color: Color, center: Offset, radius: Float) =
    Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius)

/** Where words stand in the sky, in pixels of the window: no star is behind them. */
@Stable
class SkyWords {
    internal val places = mutableStateMapOf<Any, Rect>()

    /** Whether some words have kept all of [area] free of stars. */
    fun cover(area: Rect): Boolean = places.values.any { it.intersect(area) == area }
}

/** The words over the sky of these pages. Null: there is no sky, and [inSky] does nothing. */
val LocalSkyWords = staticCompositionLocalOf<SkyWords?> { null }

/**
 * For words that stand in the sky itself, without glass between. A bright star behind a letter
 * would take away its contrast, so there is none, wherever the words are and however large.
 */
fun Modifier.inSky(): Modifier = this then InSkyElement

private object InSkyElement : ModifierNodeElement<InSkyNode>() {
    override fun create() = InSkyNode()

    override fun update(node: InSkyNode) = Unit

    override fun hashCode() = System.identityHashCode(this)

    override fun equals(other: Any?) = other === this

    override fun InspectorInfo.inspectableProperties() {
        name = "inSky"
    }
}

private class InSkyNode :
    Modifier.Node(),
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    private var words: SkyWords? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val now = currentValueOf(LocalSkyWords)
        if (now !== words) words?.places?.remove(this)
        words = now
        val place = coordinates.boundsInRoot()
        if (now != null && now.places[this] != place) now.places[this] = place
    }

    override fun onDetach() {
        words?.places?.remove(this)
        words = null
    }
}
