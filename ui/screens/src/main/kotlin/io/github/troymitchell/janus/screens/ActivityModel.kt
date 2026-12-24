// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import io.github.troymitchell.janus.model.ActivityHistory
import io.github.troymitchell.janus.model.DaySteps
import io.github.troymitchell.janus.model.HourSteps
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal enum class Range { WEEK, MONTH }

/**
 * @property days from the first to the last of the range. Those after today are there with 0: the
 *   chart keeps its place for them.
 * @property average of the days that are over, from the first the phone knows. Null without one.
 * @property best null if all days are 0
 */
internal data class ActivityView(
    val range: Range,
    val first: LocalDate,
    val last: LocalDate,
    val today: LocalDate,
    val chosen: LocalDate,
    val days: List<DaySteps>,
    val hours: List<HourSteps>,
    val average: Int?,
    val best: DaySteps?,
    val earlier: Boolean,
    val later: Boolean,
) {
    val steps: Int get() = days.firstOrNull { it.day == chosen }?.steps ?: 0

    /** The hour with the most steps, null if there were none. */
    val busiest: HourSteps? get() = hours.maxByOrNull { it.steps }?.takeIf { it.steps > 0 }
}

/** Which days one looks at. [today] changes at midnight. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ActivityModel(
    private val history: ActivityHistory,
    today: Flow<LocalDate>,
    private val firstDay: () -> DayOfWeek,
    scope: CoroutineScope,
) {
    /** [day] null: today, whichever day that is. */
    private data class Choice(val range: Range = Range.WEEK, val day: LocalDate? = null)

    private val choice = MutableStateFlow(Choice())

    /** Null until the first read. [None] if the phone has no steps at all. */
    val view: StateFlow<Shown?> = combine(choice, today.distinctUntilChanged(), history.firstDay()) {
            choice,
            now,
            oldest,
        ->
        Triple(choice, now, oldest)
    }
        .flatMapLatest { (choice, now, oldest) -> if (oldest == null) flowOf(None) else read(choice, now, oldest) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    sealed interface Shown

    data object None : Shown

    data class Days(val view: ActivityView) : Shown

    private fun read(choice: Choice, today: LocalDate, oldest: LocalDate): Flow<Shown> {
        val chosen = minOf(choice.day ?: today, today)
        val (first, last) = bounds(choice.range, chosen)
        return combine(history.days(first, last), history.hours(chosen)) { days, hours ->
            val over = days.filter { it.day >= oldest && it.day < today }
            Days(
                ActivityView(
                    choice.range, first, last, today, chosen, days, hours,
                    average = if (over.isEmpty()) null else (over.sumOf { it.steps.toLong() } / over.size).toInt(),
                    best = days.maxByOrNull { it.steps }?.takeIf { it.steps > 0 },
                    earlier = first > oldest, later = last < today,
                ),
            )
        }
    }

    private fun bounds(range: Range, day: LocalDate): Pair<LocalDate, LocalDate> = when (range) {
        Range.WEEK -> day.with(TemporalAdjusters.previousOrSame(firstDay())).let { it to it.plusDays(6) }
        Range.MONTH -> day.withDayOfMonth(1) to day.with(TemporalAdjusters.lastDayOfMonth())
    }

    fun show(range: Range) = choice.update { it.copy(range = range) }

    fun choose(day: LocalDate) = choice.update { it.copy(day = day) }

    /** The same day one week or month earlier (-1) or later (1), and never one that has not come. */
    fun turn(by: Long) {
        val now = (view.value as? Days)?.view ?: return
        val day = if (now.range == Range.WEEK) now.chosen.plusWeeks(by) else now.chosen.plusMonths(by)
        choice.update { it.copy(day = if (day >= now.today) null else day) }
    }
}
