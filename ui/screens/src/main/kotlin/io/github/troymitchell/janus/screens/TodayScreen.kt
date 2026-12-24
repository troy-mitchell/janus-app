// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.troymitchell.janus.glass.control.Card
import io.github.troymitchell.janus.glass.control.Pull
import io.github.troymitchell.janus.glass.control.Symbol
import io.github.troymitchell.janus.glass.control.Symbols
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.control.pulls
import io.github.troymitchell.janus.glass.figure.Bar
import io.github.troymitchell.janus.glass.figure.BarChart
import io.github.troymitchell.janus.glass.figure.ProgressRing
import io.github.troymitchell.janus.glass.figure.RollingNumber
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.model.HeartRate
import io.github.troymitchell.janus.model.HourSteps
import io.github.troymitchell.janus.model.WatchSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * The watch's day. What the watch does not measure is null and not shown.
 *
 * @property asOf when these values were true, if they may have changed since. Null: they are fresh.
 */
internal data class TodayView(
    val steps: Int?,
    val goal: Int?,
    val meters: Int?,
    val kcal: Int?,
    val heart: HeartRate?,
    val asOf: Instant?,
) {
    val share: Float? get() = if (steps == null || goal == null || goal <= 0) null else steps / goal.toFloat()
    val empty: Boolean get() = steps == null && meters == null && kcal == null && heart == null
}

internal fun todayView(watch: WatchSnapshot, condition: Condition, today: LocalDate): TodayView {
    val day = watch.today
    val fresh = (condition == Condition.Connected || condition == Condition.Syncing) && day?.day == today
    return TodayView(
        day?.steps,
        day?.stepGoal,
        day?.distanceMeters,
        day?.activeKcal,
        day?.heart,
        if (fresh || day == null) null else watch.heardAt,
    )
}

@Composable
internal fun TodayScreen(
    view: TodayView,
    condition: Condition,
    hours: List<HourSteps>,
    now: ZonedDateTime,
    formats: Formats,
    pull: Pull,
    actions: Actions,
) {
    val name = stringResource(R.string.place_today)
    val today = now.toLocalDate()
    val syncs = condition == Condition.Connected || condition is Condition.Searching
    Page(name, title = null, scrollModifier = Modifier.pulls(pull, syncs, actions.sync)) {
        // The capsule floats here
        Spacer(Modifier.height(Space.target + Space.small))
        if (condition.needsUser) Notice(condition, actions, Modifier.padding(bottom = Space.small))
        if (view.empty) {
            // The ring is there from the first day on, and waits
            Frame(null, Modifier.align(Alignment.CenterHorizontally).padding(vertical = Space.card)) {
                Text(stringResource(R.string.today_none_title), style = Janus.type.headline, align = TextAlign.Center)
            }
            val connected = condition == Condition.Connected || condition == Condition.Syncing
            Text(
                stringResource(if (connected) R.string.today_none_connected else R.string.today_none_text),
                Modifier.align(Alignment.CenterHorizontally).padding(horizontal = Space.margin),
                color = Janus.colors.quiet,
                align = TextAlign.Center,
            )
            return@Page
        }
        Hero(view, today, formats, Modifier.align(Alignment.CenterHorizontally).padding(vertical = Space.card))
        Tiles(view, today, formats)
        if (hours.any { it.steps > 0 }) Hours(hours, now.hour, formats, actions.activity)
    }
}

/** The ring in the size of this screen, with what stands in it. */
@Composable
private fun Frame(
    share: Float?,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) = BoxWithConstraints(modifier) {
    // Large, but what lies below it still shows on a small phone
    val screen = LocalWindowInfo.current.containerDpSize.height
    val side = min(maxWidth - 24.dp, (screen * .40f).coerceIn(216.dp, 340.dp))
    val thickness = side * .074f
    ProgressRing(share, Modifier.size(side), thickness) {
        Column(
            Modifier.padding(horizontal = thickness + side * .07f),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

@Composable
private fun Hero(view: TodayView, today: LocalDate, formats: Formats, modifier: Modifier) {
    val steps = view.steps ?: return
    val goal = view.goal
    val spoken = listOfNotNull(
        pluralStringResource(R.plurals.today_steps, steps, formats.number(steps)),
        goal?.let { pluralStringResource(R.plurals.today_of, it, formats.number(it)) },
        view.asOf?.let { stringResource(R.string.today_as_of, formats.moment(it, today)) },
    ).joinToString()
    val reached = view.share != null && view.share!! >= 1f
    Frame(view.share, modifier.clearAndSetSemantics { contentDescription = spoken }) {
        RollingNumber(formats.number(steps), Janus.type.hero, value = steps)
        Row(horizontalArrangement = Arrangement.spacedBy(Space.hair), verticalAlignment = Alignment.CenterVertically) {
            if (reached) Symbol(Symbols.Check, null, size = 18.dp, color = Janus.colors.ink)
            val text = when {
                reached -> stringResource(R.string.today_reached)
                goal != null -> pluralStringResource(R.plurals.today_of, goal, formats.number(goal))
                else -> pluralStringResource(R.plurals.today_steps, steps, "").trim()
            }
            Text(
                text,
                style = Janus.type.label.copy(fontSize = 15.sp, lineHeight = 20.sp),
                color = if (reached) Janus.colors.ink else Janus.colors.quiet,
                align = TextAlign.Center,
            )
        }
        if (view.asOf != null) {
            Text(
                stringResource(R.string.today_as_of, formats.moment(view.asOf, today)),
                style = Janus.type.label,
                color = Janus.colors.quiet,
                align = TextAlign.Center,
            )
        }
    }
}

private fun min(a: Dp, b: Dp): Dp = if (a < b) a else b

/** What else the watch measures, as many as there are. */
@Composable
private fun Tiles(view: TodayView, today: LocalDate, formats: Formats) {
    val small = SpanStyle(fontSize = Janus.type.figure.fontSize * .56f, color = Janus.colors.quiet)
    val heartUnit = stringResource(R.string.today_heart_unit)
    val tiles = listOfNotNull<@Composable () -> Unit>(
        view.heart?.let {
            {
                Tile(
                    Symbols.Heart,
                    Janus.colors.heart,
                    stringResource(R.string.today_heart),
                    formats.rate(it.bpm, heartUnit, small),
                    formats.moment(it.at, today),
                )
            }
        },
        view.meters?.let {
            {
                Tile(
                    Symbols.Distance,
                    Janus.colors.motion,
                    stringResource(R.string.today_distance),
                    formats.distance(it, small),
                )
            }
        },
        view.kcal?.let {
            {
                Tile(
                    Symbols.Energy,
                    Janus.colors.motion,
                    stringResource(R.string.today_energy),
                    formats.energy(it, small),
                )
            }
        },
    )
    if (tiles.isEmpty()) return
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    // As many beside each other as have room, all of the same size
    Layout({ tiles.forEach { it() } }, Modifier.fillMaxWidth()) { measurables, constraints ->
        val gap = Space.card.roundToPx()
        val least = (136.dp * scale).roundToPx()
        val fits = ((constraints.maxWidth + gap) / (least + gap)).coerceIn(1, measurables.size)
        // Three in rows of two would leave a hole: then the first has a row of its own
        val rows = if (fits >= measurables.size) {
            listOf(measurables)
        } else if (fits == 1) {
            measurables.map { listOf(it) }
        } else {
            listOf(measurables.take(1), measurables.drop(1))
        }
        val placed = rows.map { row ->
            val width = (constraints.maxWidth - gap * (row.size - 1)) / row.size
            val height = row.maxOf { it.minIntrinsicHeight(width) }
            row.map { it.measure(Constraints.fixed(width, height)) }
        }
        layout(constraints.maxWidth, placed.sumOf { it.first().height } + gap * (placed.size - 1)) {
            var y = 0
            placed.forEach { row ->
                var x = 0
                row.forEach {
                    it.placeRelative(x, y)
                    x += it.width + gap
                }
                y += row.first().height + gap
            }
        }
    }
}

@Composable
private fun Tile(
    symbol: ImageVector,
    color: Color,
    name: String,
    value: AnnotatedString,
    note: String? = null,
) = Card(Modifier.semantics(mergeDescendants = true) {}) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.small), verticalAlignment = Alignment.CenterVertically) {
        Symbol(symbol, null, size = 18.dp, color = color)
        Text(name, style = Janus.type.label, color = Janus.colors.quiet)
    }
    Text(value, Modifier.padding(top = Space.small), Janus.type.figure)
    if (note != null) Text(note, style = Janus.type.label, color = Janus.colors.quiet)
}

/** Null for an hour that has not begun. Should the watch be ahead, what it counted is shown. */
internal fun HourSteps.until(now: Int): Int? = steps.takeIf { hour <= now || it > 0 }

/** The day by the hour, small: the way to all of it is a tap. */
@Composable
private fun Hours(hours: List<HourSteps>, now: Int, formats: Formats, onOpen: () -> Unit) {
    val title = stringResource(R.string.today_hours)
    val busiest = hours.maxBy { it.steps }
    val most =
        stringResource(
            R.string.activity_hours_most,
            formats.hourSpoken(busiest.hour),
            formats.hourSpoken(busiest.hour + 1),
        )
    Card(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, onOpen) {
        Row(Modifier.padding(bottom = Space.card), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Janus.type.headline)
                Text(most, style = Janus.type.label, color = Janus.colors.quiet)
            }
            Symbol(Symbols.Chevron, null, size = 16.dp, color = Janus.colors.quiet)
        }
        Box(Modifier.clearAndSetSemantics {}) {
            BarChart(
                hours.map {
                    Bar(
                        it.until(now),
                        if (it.hour % 6 == 0) formats.hour(it.hour) else "",
                        "",
                    )
                },
                null,
                null,
                title,
                height = 64.dp,
            )
        }
    }
}
