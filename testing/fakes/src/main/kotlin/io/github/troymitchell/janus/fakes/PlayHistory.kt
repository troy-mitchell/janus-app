// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.fakes

import io.github.troymitchell.janus.model.StepBucket
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.exp
import kotlin.random.Random

/** A wearer: up at about seven, to work and back on weekdays, a longer walk at the weekend. */
internal object PlayHistory {
    private const val QUARTER = 15L

    /** The quarters from [first] up to [now]. A day is always the same, whatever the range. */
    fun buckets(first: LocalDate, now: Instant, zone: ZoneId): List<StepBucket> {
        val today = now.atZone(zone).toLocalDate()
        return generateSequence(first) { it.plusDays(1) }.takeWhile { it <= today }
            .flatMap { day(it, zone) }
            .filter { it.start < now }
            .toList()
    }

    private fun day(day: LocalDate, zone: ZoneId): List<StepBucket> {
        val random = Random(day.toEpochDay())
        val weekend = day.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        // Now and then a day in bed, now and then a hike
        val vigor = when (random.nextInt(20)) {
            0 -> 0.25
            1 -> 2.1
            else -> random.nextDouble(0.7, 1.35)
        }
        // Hour of the day, how many steps at its height, how wide in hours
        val walks = if (weekend) {
            listOf(Walk(10.5, 420, 1.4), Walk(15.0 + random.nextDouble(2.0), 760, 1.1), Walk(20.0, 160, 1.0))
        } else {
            listOf(Walk(8.2, 880, 0.4), Walk(12.6, 520, 0.4), Walk(18.3, 940, 0.5), Walk(20.8, 220, 0.8))
        }
        return (0 until 24 * 60 / QUARTER.toInt()).mapNotNull { quarter ->
            val hour = quarter * QUARTER / 60.0
            val awake = hour in 6.75..23.25
            val base = if (awake && random.nextInt(3) > 0) random.nextInt(4, 70) else 0
            val steps = walks.sumOf { it.at(hour) } * vigor * random.nextDouble(0.75, 1.25) + base
            if (!awake || steps < 1) return@mapNotNull null
            val start = day.atTime(LocalTime.ofSecondOfDay(quarter * QUARTER * 60)).atZone(zone)
            StepBucket(start.toInstant(), start.offset, steps.toInt())
        }
    }

    private class Walk(val hour: Double, val steps: Int, val width: Double) {
        fun at(hour: Double): Double {
            val away = (hour - this.hour) / width
            return steps * exp(-away * away)
        }
    }
}
