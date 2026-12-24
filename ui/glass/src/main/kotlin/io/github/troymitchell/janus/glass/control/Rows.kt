// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.R
import io.github.troymitchell.janus.glass.material.shadowLayer
import io.github.troymitchell.janus.glass.theme.ContinuousShape
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Radius
import io.github.troymitchell.janus.glass.theme.Space

/** Solid ground for content. */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    modifier.clip(ContinuousShape(Radius.card)).background(Janus.colors.surface)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .padding(Space.margin),
    content = content,
)

/** Rows that belong together, with a line between each two. [title] says what they have in common. */
@Composable
fun Group(
    modifier: Modifier = Modifier,
    title: String? = null,
    color: Color = Janus.colors.surface,
    content: @Composable () -> Unit,
) = Column(modifier) {
    if (title != null) {
        Text(
            title,
            Modifier.padding(start = Space.margin, end = Space.margin, bottom = Space.small).semantics { heading() },
            Janus.type.label,
            Janus.colors.quiet,
        )
    }
    val line = Janus.colors.hairline
    var ends by remember { mutableStateOf(emptyList<Int>()) }
    Layout(
        content,
        Modifier.clip(ContinuousShape(Radius.card)).background(color).drawWithContent {
            drawContent()
            ends.dropLast(1).forEach { y ->
                drawLine(
                    line,
                    Offset(Space.margin.toPx(), y.toFloat()),
                    Offset(size.width - Space.margin.toPx(), y.toFloat()),
                    1.dp.toPx(),
                )
            }
        },
    ) { measurables, constraints ->
        val rows = measurables.map {
            it.measure(Constraints(minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth))
        }
        var y = 0
        val bottoms = rows.map {
            y += it.height
            y
        }
        ends = bottoms
        layout(constraints.maxWidth, y) {
            rows.forEachIndexed { index, row -> row.place(0, bottoms[index] - row.height) }
        }
    }
}

/** A row that leads somewhere or lets one choose. [waiting]: [value] is asked for, not confirmed. */
@Composable
fun LinkRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    note: String? = null,
    waiting: Boolean = false,
    enabled: Boolean = true,
) {
    val asked = stringResource(R.string.glass_waiting)
    RowBody(
        title,
        note,
        modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics {
            if (waiting) {
                stateDescription = asked
            }
        },
        enabled,
    ) {
        if (value != null) Text(value, Modifier.weight(1f, fill = false), color = Janus.colors.quiet)
        // A row that leads nowhere now keeps the room, so that nothing moves when it does again
        Symbol(
            if (waiting) Symbols.Sync else Symbols.Chevron,
            null,
            Modifier.graphicsLayer { alpha = if (enabled || waiting) 1f else 0f },
            size = 16.dp,
            color = Janus.colors.quiet,
        )
    }
}

/** A row that only says something. */
@Composable
fun FactRow(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
) = RowBody(title, null, modifier.semantics(mergeDescendants = true) {}) { Text(value, color = Janus.colors.quiet) }

/** A row with a switch. The whole row is the target. */
@Composable
fun SwitchRow(
    title: String,
    on: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    wish: Boolean? = null,
    enabled: Boolean = true,
) {
    val asked = stringResource(R.string.glass_waiting)
    RowBody(
        title,
        note,
        modifier.toggleable(on, enabled = enabled, role = Role.Switch) { onChange(!(wish ?: on)) }.semantics {
            if (wish != null) {
                stateDescription = asked
            }
        },
        enabled,
    ) { SwitchMark(on, Modifier.shadowLayer(KnobReach) { alpha = if (enabled) 1f else .45f }, wish = wish) }
}

/** One of a list of which one is chosen. For sheets. */
@Composable
fun ChoiceRow(
    title: String,
    chosen: Boolean,
    onChoose: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
) =
    RowBody(title, note, modifier.selectable(chosen, role = Role.RadioButton, onClick = onChoose)) {
        Symbol(Symbols.Check, null, Modifier.graphicsLayer { alpha = if (chosen) 1f else 0f }, 22.dp, Janus.colors.ink)
    }

/**
 * What stands at the end goes below the title when the two have no room beside each other. A row
 * that cannot be used now can still be read: its title steps back to the ink of a label.
 */
@Composable
private fun RowBody(
    title: String,
    note: String?,
    modifier: Modifier,
    enabled: Boolean = true,
    end: @Composable RowScope.() -> Unit,
) = FlowRow(
    modifier.fillMaxWidth().heightIn(min = Space.mainTarget).padding(horizontal = Space.margin, vertical = 14.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalArrangement = Arrangement.spacedBy(Space.hair, Alignment.CenterVertically),
    itemVerticalAlignment = Alignment.CenterVertically,
) {
    Column(
        Modifier.padding(end = Space.medium).weight(1f, fill = false),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, color = if (enabled) Janus.colors.ink else Janus.colors.quiet)
        if (note != null) Text(note, style = Janus.type.label, color = Janus.colors.quiet)
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(Space.small),
        verticalAlignment = Alignment.CenterVertically,
        content = end,
    )
}
