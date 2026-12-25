// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import androidx.compose.animation.core.SpringSpec
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isUnspecified
import io.github.troymitchell.janus.glass.figure.Day
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.theme.BeginColors
import io.github.troymitchell.janus.glass.theme.DarkColors
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.JanusColors
import io.github.troymitchell.janus.glass.theme.LightColors
import io.github.troymitchell.janus.glass.theme.Radius
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.glass.theme.Springs
import java.io.File
import java.lang.reflect.Modifier
import java.math.BigDecimal
import java.math.RoundingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The tables of docs/design.md say what the theme has: every token, no other, and the same values.
 * The tokens are found by reflection, so that a new one without a row fails as well.
 */
@RunWith(RobolectricTestRunner::class)
class DesignTest {
    private val text = File(System.getProperty("design")!!).readLines()

    /** The first [columns] of the table below [heading], without its head. */
    private fun table(heading: String, columns: Int): List<List<String>> {
        val start = text.indexOfFirst { it.trimStart('#') == " $heading" && it.startsWith("#") }
        assertTrue("no heading $heading", start >= 0)
        val section = text.drop(start + 1).takeWhile { !it.startsWith("#") }
        return section.dropWhile { !it.startsWith("|") }.takeWhile { it.startsWith("|") }.drop(2).map { row ->
            row.trim('|', ' ').split(" | ").take(columns).map { it.replace("`", "").trim() }
        }
    }

    private fun compare(heading: String, have: Map<String, List<String>>) {
        val rows = table(heading, have.values.first().size + 1)
        fun lines(of: List<List<String>>) = of.sortedBy { it.first() }.joinToString("\n") { it.joinToString(" | ") }
        assertEquals(heading, lines(have.map { (name, values) -> listOf(name) + values }), lines(rows))
    }

    /** What [thing] keeps in fields of the class [type], by name. Static ones are those of an object. */
    private fun <T> fields(thing: Any, type: Class<*>, value: (Any) -> T): Map<String, T> =
        thing.javaClass.declaredFields.filter { it.type == type && !it.isSynthetic }.associate {
            it.isAccessible = true
            it.name to value(it.get(if (Modifier.isStatic(it.modifiers)) null else thing)!!)
        }.also { assertTrue("${thing.javaClass}", it.isNotEmpty()) }

    private fun number(value: Number): String =
        BigDecimal(value.toString()).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
            .replace('-', '−')

    private fun percent(share: Float) = "${number(share * 100)} %"

    private fun name(color: Color): String {
        if (color.alpha == 0f) return "none"
        val solid = "#%06X".format(color.toArgb() and 0xFFFFFF)
        // Eight bits have 256 steps, and nobody means one between two percent
        return if (color.alpha == 1f) solid else "$solid ${Math.round(color.alpha * 100)} %"
    }

    /** Colors are kept as the numbers they are made of. */
    private fun colors(of: Any) = fields(of, Long::class.java) { Color((it as Long).toULong()) }

    private fun both(light: Map<String, String>, dark: Map<String, String>): Map<String, List<String>> {
        assertEquals(light.keys, dark.keys)
        return light.mapValues { (name, color) -> listOf(color, dark.getValue(name)) }
    }

    @Test
    fun colors() {
        fun JanusColors.names() = colors(this).mapValues { name(it.value) }
        compare("Color tokens", both(LightColors.names(), DarkColors.names()))
    }

    @Test
    fun `colors of the first steps`() {
        fun List<Pair<Float, Color>>.names() = joinToString { (at, color) -> "${percent(at)} ${name(color)}" }
        fun BeginColors.names() = colors(this).mapValues { name(it.value) } + mapOf(
            "sky" to sky.names(),
            "sun" to sun.names(),
            "glow" to glow.toList().map(::name).distinct().joinToString(),
            "stars" to stars.map(::name).distinct().joinToString(),
        )
        val fields = BeginColors::class.java.declaredFields.map { it.name }.filter { '$' !in it }
        assertEquals(fields.toSet(), LightColors.begin.names().keys)
        compare("Before there is a watch", both(LightColors.begin.names(), DarkColors.begin.names()))
    }

    @Test
    fun `the sky of the day`() = compare(
        "The sky of the day",
        Day.associate { number(it.hour) to listOf(name(it.high), name(it.low), percent(it.side)) },
    )

    @Test
    fun contrast() {
        fun of(pair: String, colors: JanusColors): String {
            val all = colors(colors) + colors(colors.begin)
            val (above, below) = pair.split(" on ").map(all::getValue)
            val lights = listOf(above.compositeOver(below), below).map { it.luminance() + .05f }.sorted()
            return BigDecimal(lights[1].toDouble() / lights[0]).setScale(1, RoundingMode.HALF_UP).toPlainString()
        }
        val pairs = table("Contrast on solid ground", 1).map { it.first() }
        assertTrue("$pairs", pairs.size > 10)
        compare("Contrast on solid ground", pairs.associateWith { listOf(of(it, LightColors), of(it, DarkColors)) })
    }

    @Test
    fun type() {
        fun size(value: TextUnit) = if (value.isUnspecified) "0" else number(value.value)

        /** The file of the font says more than the weight it stands for: that of 500 is cut at 550. */
        fun TextStyle.face(): Pair<String, String> {
            val family = fontFamily as FontListFontFamily? ?: return number(fontWeight?.weight ?: 400) to "The phone's"
            val font = family.fonts.first { it.weight == fontWeight } as ResourceFont
            val file = RuntimeEnvironment.getApplication().resources.getResourceEntryName(font.resId)
            val face = "Instrument Sans" + if (file.endsWith("_tnum")) ", figures of one width" else ""
            return file.removePrefix("instrument_sans_").removeSuffix("_tnum") to face
        }
        val styles = fields(Janus.type, TextStyle::class.java) { it as TextStyle }
        compare(
            "Type scale",
            styles.mapValues { (_, style) ->
                val (weight, face) = style.face()
                val spacing = style.letterSpacing
                if (!spacing.isUnspecified) assertTrue("$spacing", spacing.isEm)
                val part = if (spacing.isUnspecified) "0" else percent(spacing.value)
                listOf(size(style.fontSize), size(style.lineHeight), weight, part, face)
            },
        )
    }

    /** Lengths are kept as numbers as well. */
    private fun lengths(of: Any) = fields(of, Float::class.java) { listOf(number(it as Float)) }

    @Test
    fun distances() = compare("Distances", lengths(Space))

    @Test
    fun radii() = compare("Radii", lengths(Radius))

    @Test
    fun springs() {
        val all = mapOf<String, Any>(
            "answer" to Springs.answer<Float>(),
            "travel" to Springs.travel<Float>(),
            "arrive" to Springs.arrive<Float>(),
        )
        val names = Springs::class.java.declaredMethods.map { it.name }.filter { '$' !in it }.toSet()
        assertEquals(names, all.keys)
        compare(
            "Springs",
            all.mapValues {
                (it.value as SpringSpec<*>).run { listOf(number(stiffness), number(dampingRatio)) }
            },
        )
    }

    @Test
    fun `sizes of glass`() {
        fun number(value: Dp) = number(value.value)
        val styles = GlassStyle::class.java.declaredFields.filter { it.type == GlassStyle::class.java }.associate {
            it.isAccessible = true
            it.name to it.get(null) as GlassStyle
        }
        assertTrue("$styles", styles.size > 5)
        compare(
            "Sizes of glass",
            styles.mapValues { (_, style) ->
                style.run {
                    listOf(
                        number(frost),
                        number(edge),
                        number(depth),
                        percent(dispersion),
                        number(zoom),
                        number(shadow),
                        number(reach),
                        number(swell),
                        number(merge),
                        if (veiled) percent(veil) else "none",
                    )
                }
            },
        )
    }
}
