// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.material

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import io.github.troymitchell.janus.glass.theme.Janus

/**
 * Content that glass can lie on. [Modifier.glassSource] fills it, a glass draws it a second time,
 * bent.
 *
 * Glass must never be inside its own source: it would have to show itself. So what floats is a
 * sibling after the source, not a child of it. A screen that has glass of its own among its content
 * makes a source for that content; [behind] is what shows where that content is transparent.
 */
@Stable
class GlassSource internal constructor(
    internal val layer: GraphicsLayer,
    private val behind: GlassSource?,
    private val base: Color,
) {
    private var coordinates: LayoutCoordinates? = null
    private val readers = mutableSetOf<GlassNode>()

    internal fun moved(to: LayoutCoordinates?) {
        coordinates = to
        readers.forEach { it.invalidateDraw() }
    }

    internal fun attach(reader: GlassNode) {
        readers += reader
        behind?.attach(reader)
    }

    internal fun detach(reader: GlassNode) {
        readers -= reader
        behind?.detach(reader)
    }

    internal fun drawBase(scope: DrawScope) {
        if (behind == null) scope.drawRect(base) else behind.drawBase(scope)
    }

    /** Draw the content where it is, seen from [reader]. */
    internal fun drawFor(scope: DrawScope, reader: LayoutCoordinates) {
        behind?.drawFor(scope, reader)
        val place = coordinates?.takeIf { it.isAttached && reader.isAttached } ?: return
        val offset = reader.localPositionOf(place, Offset.Zero)
        scope.translate(offset.x, offset.y) { drawLayer(layer) }
    }
}

/** What lies behind the glass at this place of the tree. Null: nothing was captured, glass is solid. */
val LocalGlassSource = staticCompositionLocalOf<GlassSource?> { null }

/** [base] is the color where neither this content nor what is [behind] it covers anything. */
@Composable
fun rememberGlassSource(
    behind: GlassSource? = LocalGlassSource.current,
    base: Color = Janus.colors.ground,
): GlassSource {
    val layer = rememberGraphicsLayer()
    return remember(layer, behind, base) { GlassSource(layer, behind, base) }
}

/** Record this content for the glass that lies on it. It looks the same. */
fun Modifier.glassSource(source: GlassSource): Modifier = this then SourceElement(source)

private data class SourceElement(val source: GlassSource) : ModifierNodeElement<SourceNode>() {
    override fun create() = SourceNode(source)

    override fun update(node: SourceNode) {
        if (node.source === source) return
        node.source.moved(null)
        node.source = source
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "glassSource"
    }
}

private class SourceNode(var source: GlassSource) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    override fun ContentDrawScope.draw() {
        source.layer.record { this@draw.drawContent() }
        drawLayer(source.layer)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) = source.moved(coordinates)

    override fun onDetach() = source.moved(null)
}
