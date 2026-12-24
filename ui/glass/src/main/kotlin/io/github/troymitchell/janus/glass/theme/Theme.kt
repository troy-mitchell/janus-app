// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalHapticFeedback
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.material.LocalGlassQuality
import io.github.troymitchell.janus.glass.material.LocalLight
import io.github.troymitchell.janus.glass.material.rememberGlassQuality
import io.github.troymitchell.janus.glass.material.rememberLight

private val LocalColors = staticCompositionLocalOf { LightColors }
private val LocalHaptics = staticCompositionLocalOf<Haptics> { error("No JanusTheme") }
private val LocalMotion = staticCompositionLocalOf { true }
private val Type = JanusType()

/** The tokens, inside a [JanusTheme]. */
object Janus {
    val colors: JanusColors
        @Composable @ReadOnlyComposable
        get() = LocalColors.current

    val type: JanusType get() = Type

    val haptics: Haptics
        @Composable @ReadOnlyComposable
        get() = LocalHaptics.current

    /** False when the user removed animations. */
    val motion: Boolean
        @Composable @ReadOnlyComposable
        get() = LocalMotion.current
}

/**
 * [quality] and [motion] follow the system unless a test or a preview says otherwise.
 */
@Composable
fun JanusTheme(
    dark: Boolean = isSystemInDarkTheme(),
    quality: GlassQuality = rememberGlassQuality(),
    motion: Boolean = motionAllowed(),
    content: @Composable () -> Unit,
) {
    val colors = if (dark) DarkColors else LightColors
    val feedback = LocalHapticFeedback.current
    CompositionLocalProvider(
        LocalColors provides colors,
        LocalHaptics provides remember(feedback) { Haptics(feedback) },
        LocalMotion provides motion,
        LocalGlassQuality provides quality,
        LocalLight provides rememberLight(motion && quality == GlassQuality.LENS),
        LocalIndication provides remember(colors) { InkIndication(colors.ink, colors.power) },
        LocalTextSelectionColors provides TextSelectionColors(colors.motion, colors.motion.copy(alpha = .3f)),
        content = content,
    )
}
