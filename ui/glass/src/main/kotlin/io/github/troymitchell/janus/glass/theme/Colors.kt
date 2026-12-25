// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Colors by what they say. docs/design.md has the table and the reasons. */
@Immutable
class JanusColors internal constructor(
    val dark: Boolean,
    /** Behind everything. */
    val ground: Color,
    /** Content cards. */
    val surface: Color,
    val ink: Color,
    /** Labels. 4.5:1 on ground and surface. */
    val quiet: Color,
    /** Labels on glass, whose brightness is only known within limits. 4.5:1 at the worst of them. */
    val quietOnGlass: Color,
    /** The track of a control, the bed of a chosen thing. Not for text. */
    val well: Color,
    /** Lines between rows, grid lines. */
    val hairline: Color,
    /** Steps, goal, done. */
    val motion: Color,
    /** The same color for what is not chosen: as far from the ground as from [motion]. */
    val motionQuiet: Color,
    /** Heart rate only. */
    val heart: Color,
    /** The ring that shows where the keyboard is. */
    val power: Color,
    /** Something needs the user. */
    val warning: Color,
    /** The button that takes something away. Deeper than [heart], which is a reading. */
    val grave: Color,
    /** Text on a filled [motion]. */
    val onMotion: Color,
    /** Text on a filled [grave]. */
    val onGrave: Color,
    /** The solid form of the glass, when there is no transparency. */
    val solidGlass: Color,
    /** The pages before there is a watch, and only they. */
    val begin: BeginColors,
)

/**
 * The colors of the launcher icon, for the way from the first start to a paired watch: a night with
 * the Milky Way, or the dawn after it. They run from what was, which is warm, to what comes, which is
 * cool.
 */
@Immutable
class BeginColors internal constructor(
    /** The sky by the share of its height, from the top. Its end is close to the ground of the other pages. */
    val sky: List<Pair<Float, Color>>,
    /** The glow of the icon's ring at the left edge and at the right one. */
    val glow: Pair<Color, Color>,
    /** Stars on the warm side, between, and on the cool side. */
    val stars: List<Color>,
    /** The sun from its lower left to its upper right. */
    val sun: List<Pair<Float, Color>>,
    /** The mark on the sun. For a symbol, not for text. */
    val onSun: Color,
    /** The button that leads on. */
    val accent: Color,
    /** Text on a filled [accent]. */
    val onAccent: Color,
)

private val Ink = Color(0xFF0B0B0F)
private val Paper = Color(0xFFF7F7FA)

/** The light in the icon's ring. It is the same by day and by night. */
private val Sun = listOf(
    0f to Color(0xFFFFB077),
    .36f to Color(0xFFFF6F9C),
    .66f to Color(0xFFA45CFF),
    1f to Color(0xFF4668FF),
)
private val Violet = Color(0xFF5548EA)

private val Dawn = BeginColors(
    sky = listOf(
        0f to Color(0xFFB3C3FF),
        .24f to Color(0xFFD0CBFB),
        .45f to Color(0xFFF3DDE9),
        .62f to Color(0xFFF7EEF1),
        .8f to Color(0xFFF2F2F6),
    ),
    glow = Color.Transparent to Color.Transparent,
    stars = List(3) { Color.White.copy(alpha = .95f) },
    sun = Sun,
    onSun = Color.White,
    accent = Violet,
    onAccent = Color.White,
)

private val Night = BeginColors(
    sky = listOf(
        0f to Color(0xFF172150),
        .34f to Color(0xFF0F1534),
        .62f to Color(0xFF080A18),
        1f to Color(0xFF05060C),
    ),
    glow = Color(0xFFFF7F8E).copy(alpha = .10f) to Color(0xFF5A6BFF).copy(alpha = .16f),
    stars = listOf(Color(0xFFFFE9D6), Color.White, Color(0xFFD9E2FF)),
    sun = Sun,
    onSun = Color.White,
    accent = Violet,
    onAccent = Color.White,
)

internal val LightColors = JanusColors(
    dark = false,
    ground = Color(0xFFF2F2F6),
    surface = Color(0xFFFFFFFF),
    ink = Ink,
    quiet = Ink.copy(alpha = .62f),
    quietOnGlass = Ink.copy(alpha = .74f),
    well = Ink.copy(alpha = .08f),
    hairline = Ink.copy(alpha = .09f),
    motion = Color(0xFF0FA968),
    motionQuiet = Color(0xFF8CD2B2),
    heart = Color(0xFFE5304A),
    power = Color(0xFF0E86E8),
    warning = Color(0xFFB25E00),
    grave = Color(0xFFB91C1C),
    onMotion = Ink,
    onGrave = Color.White,
    solidGlass = Color(0xFFFCFCFE),
    begin = Dawn,
)

internal val DarkColors = JanusColors(
    dark = true,
    ground = Color(0xFF000000),
    surface = Color(0xFF16161A),
    ink = Paper,
    quiet = Paper.copy(alpha = .62f),
    quietOnGlass = Paper.copy(alpha = .76f),
    well = Paper.copy(alpha = .13f),
    hairline = Paper.copy(alpha = .12f),
    motion = Color(0xFF30D158),
    motionQuiet = Color(0xFF23703C),
    heart = Color(0xFFFF5C72),
    power = Color(0xFF4DB8FF),
    warning = Color(0xFFFFB340),
    grave = Color(0xFFC92522),
    onMotion = Ink,
    onGrave = Color.White,
    solidGlass = Color(0xFF26262C),
    begin = Night,
)
