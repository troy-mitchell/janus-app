// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.material.GlassSource
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.LocalGlassSource
import io.github.troymitchell.janus.glass.material.feels
import io.github.troymitchell.janus.glass.material.glass
import io.github.troymitchell.janus.glass.material.rememberGlassTouch
import io.github.troymitchell.janus.glass.theme.Capsule
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space

enum class ButtonKind {
    /** One of several, or the way out. */
    PLAIN,

    /** What this screen is for. One per screen. */
    MAIN,

    /** [MAIN] on the way to a watch. The green of steps and goals comes with the watch. */
    BEGIN,

    /** Takes something away. Only as the answer to a question. */
    GRAVE,
}

/** How much of its color a glass button has: enough for its text, and still light comes through. */
internal const val MAIN_TINT = .86f
internal const val BEGIN_TINT = .95f
internal const val GRAVE_TINT = .95f

/** What is left of the color of a control that cannot be used now. Its text stays readable. */
internal const val OFF = .25f

/** The ink of a symbol that cannot be used now: 3:1, as a symbol needs. */
internal const val OFF_SYMBOL = .5f

/** A button that floats. It swells under the finger, and light gathers there. */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    symbol: ImageVector? = null,
    kind: ButtonKind = ButtonKind.PLAIN,
    enabled: Boolean = true,
    source: GlassSource? = LocalGlassSource.current,
) {
    val touch = rememberGlassTouch()
    val colors = Janus.colors
    val strength = if (enabled) 1f else OFF
    val tint = when (kind) {
        ButtonKind.PLAIN -> Color.Transparent
        ButtonKind.MAIN -> colors.motion.copy(alpha = MAIN_TINT * strength)
        ButtonKind.BEGIN -> colors.begin.accent.copy(alpha = BEGIN_TINT * strength)
        ButtonKind.GRAVE -> colors.grave.copy(alpha = GRAVE_TINT * strength)
    }
    Label(
        text,
        symbol,
        if (enabled) kind.ink() else colors.quietOnGlass,
        modifier
            .glass(GlassStyle.Button, 1000.dp, tint, if (enabled) touch else null, source)
            .feels(touch)
            .clip(Capsule)
            .clickable(null, LocalIndication.current, enabled, role = Role.Button, onClick = onClick),
    )
}

/** A button on solid ground or on the glass of a sheet, where glass has no place. */
@Composable
fun SolidButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    symbol: ImageVector? = null,
    kind: ButtonKind = ButtonKind.PLAIN,
    enabled: Boolean = true,
) {
    val colors = Janus.colors
    val fill = when (kind) {
        ButtonKind.PLAIN -> colors.well
        ButtonKind.MAIN -> colors.motion
        ButtonKind.BEGIN -> colors.begin.accent
        ButtonKind.GRAVE -> colors.grave
    }
    Label(
        text,
        symbol,
        if (enabled) kind.ink() else colors.quiet,
        modifier
            .clip(Capsule)
            .background(if (enabled) fill else fill.copy(alpha = fill.alpha * OFF))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    )
}

/** A round button with a symbol only, on solid ground. */
@Composable
fun RoundButton(
    symbol: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = Box(
    modifier
        .clip(Capsule)
        .background(if (enabled) Janus.colors.well else Janus.colors.well.copy(alpha = Janus.colors.well.alpha * OFF))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = description }
        .defaultMinSize(Space.target, Space.target)
        .padding(12.dp),
    contentAlignment = Alignment.Center,
) { Symbol(symbol, null, color = if (enabled) Janus.colors.ink else Janus.colors.ink.copy(alpha = OFF_SYMBOL)) }

@Composable
private fun ButtonKind.ink(): Color = when (this) {
    ButtonKind.PLAIN -> Janus.colors.ink
    ButtonKind.MAIN -> Janus.colors.onMotion
    ButtonKind.BEGIN -> Janus.colors.begin.onAccent
    ButtonKind.GRAVE -> Janus.colors.onGrave
}

@Composable
private fun Label(text: String, symbol: ImageVector?, ink: Color, modifier: Modifier) = Row(
    modifier.defaultMinSize(
        minWidth = Space.mainTarget,
        minHeight = Space.mainTarget,
    ).padding(horizontal = 24.dp, vertical = 14.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (symbol != null) Symbol(symbol, null, size = 22.dp, color = ink)
    Text(text, Modifier.weight(1f, fill = false), Janus.type.action, ink, TextAlign.Center)
}
