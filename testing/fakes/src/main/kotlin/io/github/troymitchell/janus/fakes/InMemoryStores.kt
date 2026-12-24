// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.fakes

import io.github.troymitchell.janus.model.ActivityHistory
import io.github.troymitchell.janus.model.DaySteps
import io.github.troymitchell.janus.model.HistoryCursor
import io.github.troymitchell.janus.model.HistoryStore
import io.github.troymitchell.janus.model.HourSteps
import io.github.troymitchell.janus.model.KnownWatch
import io.github.troymitchell.janus.model.KnownWatchStore
import io.github.troymitchell.janus.model.StepBucket
import io.github.troymitchell.janus.model.WatchId
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** The rule for days and hours in a few lines, to compare a real store with. */
class InMemoryHistoryStore : HistoryStore {
    private data class Content(
        val buckets: Map<Pair<WatchId, Instant>, StepBucket> = emptyMap(),
        val cursors: Map<WatchId, HistoryCursor> = emptyMap(),
    )

    private val content = MutableStateFlow(Content())

    val buckets: List<StepBucket> get() = content.value.buckets.values.sortedBy(StepBucket::start)

    /** How often something was put. */
    var puts = 0
        private set

    override suspend fun cursor(watch: WatchId) = content.value.cursors[watch]

    override suspend fun put(watch: WatchId, buckets: List<StepBucket>, cursor: HistoryCursor) {
        puts++
        content.update {
            val before = it.cursors[watch]
            val back = before != null && before.historyId == cursor.historyId && cursor.next < before.next
            val kept = it.buckets.filterNot { (key, _) -> back && key.first == watch && key.second >= cursor.next }
            Content(
                kept + buckets.associateBy { bucket -> watch to bucket.start },
                it.cursors + (watch to cursor),
            )
        }
    }

    override fun days(first: LocalDate, last: LocalDate) = content.map { daysOf(it.buckets.values, first, last) }

    override fun hours(day: LocalDate) = content.map { hoursOf(it.buckets.values, day) }

    override fun firstDay() = content.map { content -> content.buckets.values.minOfOrNull(StepBucket::day) }
}

class InMemoryKnownWatchStore(var known: KnownWatch? = null) : KnownWatchStore {
    /** How often something was saved. */
    var saves = 0
        private set

    override suspend fun load() = known

    override suspend fun save(watch: KnownWatch?) {
        known = watch
        saves++
    }
}

/** An [ActivityHistory] of buckets that do not change. */
internal class FixedHistory(private val buckets: List<StepBucket>) : ActivityHistory {
    override fun days(first: LocalDate, last: LocalDate): Flow<List<DaySteps>> =
        MutableStateFlow(daysOf(buckets, first, last))

    override fun hours(day: LocalDate): Flow<List<HourSteps>> = MutableStateFlow(hoursOf(buckets, day))

    override fun firstDay(): Flow<LocalDate?> = MutableStateFlow(buckets.minOfOrNull(StepBucket::day))
}

private val StepBucket.local get() = start.atOffset(offset).toLocalDateTime()
private val StepBucket.day get() = local.toLocalDate()

private fun daysOf(buckets: Collection<StepBucket>, first: LocalDate, last: LocalDate): List<DaySteps> {
    val steps = buckets.groupBy(StepBucket::day).mapValues { (_, of) -> of.sumOf(StepBucket::steps) }
    return generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }
        .map { DaySteps(it, steps[it] ?: 0) }.toList()
}

private fun hoursOf(buckets: Collection<StepBucket>, day: LocalDate): List<HourSteps> {
    val steps = buckets.filter { it.day == day }.groupBy { it.local.hour }
    return List(24) { hour -> HourSteps(hour, steps[hour].orEmpty().sumOf(StepBucket::steps)) }
}
