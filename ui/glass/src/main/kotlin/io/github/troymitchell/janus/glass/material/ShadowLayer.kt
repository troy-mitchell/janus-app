// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.material

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset

/**
 * A [graphicsLayer] for what has a shadow. While a layer is half transparent it is drawn by itself
 * first, and what reaches over its edge is cut off: the shadow would end in a hard rectangle for as long
 * as the fade lasts. This layer is larger by [reach] on each side, and nothing around it moves for that.
 *
 * The size that [block] sees is that of the layer. Its middle is still that of the content.
 */
fun Modifier.shadowLayer(
    reach: Dp,
    block: GraphicsLayerScope.() -> Unit,
): Modifier = layout { measurable, constraints ->
    val room = reach.roundToPx()
    val placeable = measurable.measure(constraints.offset(2 * room, 2 * room))
    layout(placeable.width - 2 * room, placeable.height - 2 * room) { placeable.place(-room, -room) }
}.graphicsLayer(block).padding(reach)
