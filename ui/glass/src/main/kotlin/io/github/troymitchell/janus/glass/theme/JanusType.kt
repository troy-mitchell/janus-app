// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.troymitchell.janus.glass.R

/**
 * The watch's face for numbers and titles. It has Latin only: the phone's own font steps in for
 * every other script.
 */
private val Instrument = FontFamily(
    Font(R.font.instrument_sans_400, FontWeight.W400),
    Font(R.font.instrument_sans_550, FontWeight.W500),
    Font(R.font.instrument_sans_600, FontWeight.W600),
)

/** The same with figures of one width, for numbers that stand below each other. */
private val InstrumentTabular = FontFamily(
    Font(R.font.instrument_sans_400_tnum, FontWeight.W400),
    Font(R.font.instrument_sans_600_tnum, FontWeight.W600),
)

private val Centered = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private val Base = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeightStyle = Centered)

/** Sizes are in sp and follow the user's font scale. Nothing that shows text has a fixed height. */
@Immutable
class JanusType internal constructor() {
    /** The one number of a screen. */
    val hero = Base.copy(
        fontFamily = Instrument,
        fontWeight = FontWeight.W500,
        fontSize = 76.sp,
        lineHeight = 80.sp,
        letterSpacing = (-.03).em,
    )

    /** The number of a card. */
    val figure = Base.copy(
        fontFamily = Instrument,
        fontWeight = FontWeight.W500,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-.015).em,
    )

    /** The name of a screen. */
    val title = Base.copy(
        fontFamily = Instrument,
        fontWeight = FontWeight.W600,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-.015).em,
        lineBreak = LineBreak.Heading,
    )

    /** The name of a card or a sheet. */
    val headline = Base.copy(
        fontFamily = Instrument,
        fontWeight = FontWeight.W600,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-.005).em,
        lineBreak = LineBreak.Heading,
    )

    /** What a button says. */
    val action = Base.copy(fontFamily = Instrument, fontWeight = FontWeight.W600, fontSize = 17.sp, lineHeight = 22.sp)

    val body = Base.copy(fontSize = 17.sp, lineHeight = 24.sp, lineBreak = LineBreak.Paragraph)

    /** Units, captions, what explains a row. */
    val label = Base.copy(fontWeight = FontWeight.W500, fontSize = 13.sp, lineHeight = 18.sp)

    /** Numbers in a column or along an axis. */
    val tabular = Base.copy(
        fontFamily = InstrumentTabular,
        fontWeight = FontWeight.W400,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )

    /** The name of a place in the navigation bar. */
    val place = Base.copy(
        fontFamily = Instrument,
        fontWeight = FontWeight.W600,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        letterSpacing = .005.em,
    )
}
