// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.theme

import androidx.compose.ui.unit.dp

/** A grid of 4 dp. */
object Space {
    val hair = 4.dp
    val small = 8.dp

    /** Between cards. */
    val card = 12.dp
    val medium = 16.dp

    /** Around a screen, and inside a card. */
    val margin = 20.dp
    val large = 28.dp

    /** The least a finger is offered. */
    val target = 48.dp

    /** The main actions. */
    val mainTarget = 56.dp

    /** The navigation bar without the inset below it. */
    val bar = 64.dp

    /** No line of a screen is longer than this, however wide the window. */
    val readable = 520.dp
}

object Radius {
    val card = 28.dp
    val sheet = 36.dp

    /** A row or a bed inside a card, [Space.small] from its edge. */
    val inner = 20.dp
}
