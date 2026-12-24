// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.troymitchell.janus.glass.control.Card
import io.github.troymitchell.janus.glass.control.EmptyState
import io.github.troymitchell.janus.glass.control.RoundButton
import io.github.troymitchell.janus.glass.control.Segments
import io.github.troymitchell.janus.glass.control.Symbols
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.figure.Bar
import io.github.troymitchell.janus.glass.figure.BarChart
import io.github.troymitchell.janus.glass.figure.Level
import io.github.troymitchell.janus.glass.figure.RollingNumber
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import java.time.LocalDate

/** [now] is the hour it is: what comes after it today stays empty. */
@Composable
internal fun ActivityScreen(
    shown: ActivityModel.Shown?,
    goal: Int?,
    now: Int,
    formats: Formats,
    onRange: (Range) -> Unit,
    onDay: (LocalDate) -> Unit,
    onTurn: (Long) -> Unit,
) {
    val name = stringResource(R.string.place_activity)
    Page(name) {
        when (shown) {
            null -> Unit

            ActivityModel.None -> EmptyState(
                Symbols.Activity,
                stringResource(R.string.activity_none_title),
                stringResource(R.string.activity_none_text),
                Modifier.align(Alignment.CenterHorizontally).padding(top = Space.target),
            )

            is ActivityModel.Days -> {
                Days(shown.view, goal, formats, onDay)
                Turner(shown.view, formats, onRange, onTurn)
                HoursOfDay(shown.view, now, formats)
                Summary(shown.view, formats)
            }
        }
    }
}

@Composable
private fun dayName(day: LocalDate, today: LocalDate, formats: Formats): String = when (day) {
    today -> stringResource(R.string.activity_today)
    today.minusDays(1) -> stringResource(R.string.activity_yesterday)
    else -> formats.day(day)
}

@Composable
private fun steps(
    count: Int,
    formats: Formats,
) = pluralStringResource(R.plurals.today_steps, count, formats.number(count))

/** The chosen day in figures, and the days around it. */
@Composable
private fun Days(
    view: ActivityView,
    goal: Int?,
    formats: Formats,
    onDay: (LocalDate) -> Unit,
) = Card(Modifier.fillMaxWidth()) {
    Column(
        Modifier.padding(bottom = Space.medium).semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        Text(dayName(view.chosen, view.today, formats), style = Janus.type.label, color = Janus.colors.quiet)
        Row(horizontalArrangement = Arrangement.spacedBy(Space.small)) {
            RollingNumber(
                formats.number(view.steps),
                Janus.type.hero.copy(
                    fontSize = Janus.type.hero.fontSize * .68f,
                    lineHeight = Janus.type.hero.lineHeight * .7f,
                ),
                Modifier.alignByBaseline(),
                value = view.steps,
            )
            Text(
                pluralStringResource(R.plurals.today_steps, view.steps, "").trim(),
                Modifier.alignByBaseline(),
                Janus.type.body,
                Janus.colors.quiet,
            )
        }
    }
    val bars = view.days.map { day ->
        val mark = when {
            view.range == Range.WEEK -> formats.weekdayMark(day.day)

            // Every seventh day, so that the same weekday stands below each other mark
            day.day.dayOfMonth % 7 == 1 -> formats.dayOfMonth(day.day)

            else -> ""
        }
        Bar(
            day.steps.takeIf { day.day <= view.today },
            mark,
            stringResource(R.string.activity_spoken, dayName(day.day, view.today, formats), steps(day.steps, formats)),
        )
    }
    BarChart(
        bars,
        view.days.indexOfFirst { it.day == view.chosen }.takeIf { it >= 0 },
        { index -> onDay(view.days[index].day) },
        stringResource(if (view.range == Range.WEEK) R.string.activity_chart_week else R.string.activity_chart_month),
        level = goal?.let { Level(it, stringResource(R.string.activity_goal, formats.number(it))) },
    )
}

/** Which week or month: in the middle of the screen, where the thumb is, not above the chart. */
@Composable
private fun Turner(view: ActivityView, formats: Formats, onRange: (Range) -> Unit, onTurn: (Long) -> Unit) = Column(
    Modifier.fillMaxWidth().padding(vertical = Space.hair),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Space.small),
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Space.card),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(Symbols.Back, stringResource(R.string.range_earlier), { onTurn(-1) }, enabled = view.earlier)
        Segments(
            listOf(
                stringResource(R.string.range_week),
                stringResource(R.string.range_month),
            ),
            view.range.ordinal,
            { onRange(Range.entries[it]) },
            Modifier.weight(1f),
        )
        RoundButton(Symbols.Chevron, stringResource(R.string.range_later), { onTurn(1) }, enabled = view.later)
    }
    Text(
        if (view.range == Range.WEEK) formats.days(view.first, view.last) else formats.month(view.first),
        style = Janus.type.label,
        color = Janus.colors.quiet,
    )
}

@Composable
private fun HoursOfDay(view: ActivityView, now: Int, formats: Formats) = Card(Modifier.fillMaxWidth()) {
    var chosen by remember(view.chosen) { mutableStateOf<Int?>(null) }
    val busiest = view.busiest
    val hour = chosen?.let { view.hours.getOrNull(it) }
    fun span(hour: Int) = formats.hourSpoken(hour) to formats.hourSpoken(hour + 1)
    val text = when {
        hour != null -> span(hour.hour).let { (from, to) ->
            stringResource(
                R.string.activity_spoken,
                stringResource(R.string.activity_hour, from, to),
                steps(hour.steps, formats),
            )
        }

        busiest != null -> span(busiest.hour).let { (from, to) ->
            stringResource(R.string.activity_hours_most, from, to)
        }

        else -> stringResource(R.string.activity_hours_none)
    }
    Text(stringResource(R.string.activity_hours), Modifier.semantics { heading() }, Janus.type.headline)
    Text(
        text,
        Modifier.padding(bottom = Space.card).semantics { liveRegion = LiveRegionMode.Polite },
        Janus.type.label,
        Janus.colors.quiet,
    )
    val bars = view.hours.map {
        val (from, to) = span(it.hour)
        val spoken =
            stringResource(
                R.string.activity_spoken,
                stringResource(R.string.activity_hour, from, to),
                steps(it.steps, formats),
            )
        Bar(
            if (view.chosen == view.today) it.until(now) else it.steps,
            if (it.hour % 6 == 0) formats.hour(it.hour) else "",
            spoken,
        )
    }
    BarChart(bars, chosen, { chosen = it }, stringResource(R.string.activity_hours), height = Space.target * 2)
}

@Composable
private fun Summary(view: ActivityView, formats: Formats) {
    val average = view.average?.let { stringResource(R.string.activity_average, formats.number(it)) }
    val best = view.best?.let {
        stringResource(
            R.string.activity_best,
            if (view.range == Range.WEEK) formats.weekday(it.day) else formats.shortDay(it.day),
            formats.number(it.steps),
        )
    }
    if (average == null && best == null) return
    Card(Modifier.fillMaxWidth()) {
        Text(listOfNotNull(average, best).joinToString(stringResource(R.string.sentence_gap)))
    }
}
