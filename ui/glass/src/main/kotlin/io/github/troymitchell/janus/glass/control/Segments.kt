// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.troymitchell.janus.glass.material.glassSource
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import io.github.troymitchell.janus.glass.theme.Capsule
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.glass.theme.continuousPath

/** A choice of two or three short words, on solid ground. */
@Composable
fun Segments(
    names: List<String>,
    chosen: Int,
    onChoose: (Int) -> Unit,
    modifier: Modifier = Modifier,
    ground: Color = Janus.colors.ground,
) {
    val source = rememberGlassSource(null, ground)
    val lens = remember { LensState(chosen) }
    val current by rememberUpdatedState(chosen)
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val colors = Janus.colors
    val haptics = Janus.haptics
    val inset = 3.dp
    var size by remember { mutableStateOf(Size.Zero) }
    LaunchedEffect(chosen) { if (lens.hold.targetValue == 0f) lens.settle(chosen) }

    fun rest(count: Int, inset: Float): Rect {
        val width = size.width / count
        val left = (if (mirrored) count - 1 - lens.place.value else lens.place.value) * width
        return Rect(Offset(left, 0f), Size(width, size.height)).deflate(inset)
    }
    Box(modifier.height(Space.target + 12.dp * (LocalDensity.current.fontScale - 1).coerceIn(0f, 1f))) {
        Row(
            Modifier.glassSource(source).padding(vertical = 2.dp).clip(Capsule).background(colors.well).onSize {
                size = it
            }
                .picksWithLens(lens, names.size, { current }, mirrored, haptics::tick, onChoose)
                .selectableGroup()
                .drawBehind {
                    val box = rest(names.size, inset.toPx())
                    val solid = 1 - lens.hold.value.coerceIn(0f, 1f)
                    drawPath(
                        continuousPath(box, box.height / 2),
                        if (colors.dark) colors.ink.copy(alpha = .2f) else colors.surface,
                        alpha = solid,
                    )
                },
        ) {
            names.forEachIndexed { index, name ->
                val here = index == chosen
                Box(
                    Modifier.weight(1f).fillMaxHeight().defaultMinSize(minWidth = 64.dp).clip(Capsule)
                        .selectable(here, role = Role.Tab, onClick = { onChoose(index) }).padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val style = Janus.type.action.copy(fontSize = 15.sp)
                    Text(
                        name,
                        style = style,
                        color = if (here) colors.ink else colors.quiet,
                        align = TextAlign.Center,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = style.fontSize / LocalDensity.current.fontScale.coerceAtLeast(1f),
                            maxFontSize = style.fontSize,
                            stepSize = .5.sp,
                        ),
                    )
                }
            }
        }
        Lens(source, { lens.hold.value }, {
            lens.place.velocity * 2
        }, { rest(names.size, inset.toPx()).translate(0f, 2.dp.toPx()) }, Modifier.matchParentSize(), grow = 5f)
    }
}
