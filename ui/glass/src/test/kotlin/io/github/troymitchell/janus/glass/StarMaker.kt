// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import io.github.troymitchell.janus.glass.figure.MilkyWay
import io.github.troymitchell.janus.glass.figure.Stars
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val SEED = 7

/** How far the band falls from one side to the other, in widths of the screen. */
private const val SLOPE = .56

/** The light at which the next of `StarSizes` begins. */
private val Steps = listOf(.10, .17, .36, .95)

/**
 * Finds the places of the stars for the sky of the first steps, from a fixed seed. It is the sky of the
 * launcher icon, whose stars art/icon/stars.js finds in the same way.
 *
 * [tries] is how many places are looked at. About one in three gets a star.
 */
internal fun makeStars(tries: Int): List<MilkyWay.Star> = buildList {
    val random = Random(SEED)

    fun bell() = sqrt(-2 * ln(1 - random.nextDouble())) * sin(6.28318 * random.nextDouble())

    fun star(x: Double, y: Double, inBand: Boolean) {
        // As in a real sky there are the more stars the fainter they are
        val light = .07 * (1 - random.nextDouble() * .9995).pow(-.66) * if (inBand) 1.0 else .8
        val size = Steps.indexOfFirst { light < it }.takeIf { it >= 0 } ?: Steps.size
        val side = x + (random.nextDouble() - .5) * .9
        val color = when {
            side < .33 -> 0
            side < .7 -> 1
            else -> 2
        }
        add(MilkyWay.Star(x.toFloat(), y.toFloat(), inBand, Stars.Look(size, color)))
    }

    repeat(tries) {
        val x = -.05 + 1.1 * random.nextDouble()
        val width = .125 + .05 * exp(-((x - .5) / .3).pow(2))
        val off = bell() * width * if (random.nextDouble() < .84) 1.0 else 1.9
        val y = SLOPE * (x - .5) + .035 * sin(x * 6) + off
        val bend = noise(x * 2.6 + 4, off * 3 + 9) - .5
        val clump = noise(x * 5 + 7, off * 7 + bend * 2)
        val lane = noise(x * 3.6 + 20, off * 9 + bend * 3 + 3)
        val dark = .95 * smooth(.455, .57, lane) * exp(-(off / .085).pow(2))
        val dense = (clump * 1.8).pow(3.2) * .55 * (1 - dark) * (1 - .9 * smooth(.22, .42, y))
        if (random.nextDouble() < dense) star(x, y, inBand = true)
    }
    // And a few anywhere, fewer in the lower half
    repeat(tries / 90) {
        val y = random.nextDouble()
        if (random.nextDouble() < 1 - .75 * smooth(.45, .54, y)) star(random.nextDouble(), y, inBand = false)
    }
}

private fun smooth(from: Double, to: Double, x: Double): Double {
    val part = ((x - from) / (to - from)).coerceIn(0.0, 1.0)
    return part * part * (3 - 2 * part)
}

/** Clouds of five sizes on each other, 0 to 1. */
private fun noise(x: Double, y: Double): Double {
    var sum = 0.0
    var share = .5
    var (u, v) = x to y
    repeat(5) { octave ->
        val i = floor(u)
        val j = floor(v)
        val right = smooth(0.0, 1.0, u - i)
        val down = smooth(0.0, 1.0, v - j)
        val above = corner(i, j, octave) * (1 - right) + corner(i + 1, j, octave) * right
        val below = corner(i, j + 1, octave) * (1 - right) + corner(i + 1, j + 1, octave) * right
        sum += share * (above * (1 - down) + below * down)
        u = u * 2.03 + 3.1
        v = v * 2.03 + 1.7
        share /= 2
    }
    return sum
}

/** Always the same number for a corner, and no pattern among them. */
private fun corner(i: Double, j: Double, octave: Int): Double {
    val wave = sin(i * 127.1 + j * 311.7 + octave * 17.3) * 43758.5453
    return wave - floor(wave)
}
