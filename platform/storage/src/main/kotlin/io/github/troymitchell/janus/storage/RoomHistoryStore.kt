// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.storage

import io.github.troymitchell.janus.model.DaySteps
import io.github.troymitchell.janus.model.HistoryCursor
import io.github.troymitchell.janus.model.HistoryStore
import io.github.troymitchell.janus.model.HourSteps
import io.github.troymitchell.janus.model.StepBucket
import io.github.troymitchell.janus.model.WatchId
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The history of every watch this phone ever had. A question is answered from all of them together:
 * who changes the watch in the middle of a day has taken the steps of both.
 */
internal class RoomHistoryStore(private val dao: HistoryDao) : HistoryStore {
    override suspend fun cursor(watch: WatchId): HistoryCursor? =
        dao.cursor(watch.value)?.let { HistoryCursor(it.history, Instant.ofEpochSecond(it.next)) }

    override suspend fun put(watch: WatchId, buckets: List<StepBucket>, cursor: HistoryCursor) =
        dao.put(
            buckets.map { it.toRow(watch) },
            CursorRow(watch.value, cursor.historyId, cursor.next.epochSecond),
        )

    // Room asks again after every write to the table, also when these days have not changed

    override fun days(first: LocalDate, last: LocalDate): Flow<List<DaySteps>> =
        dao.days(first.toEpochDay(), last.toEpochDay()).distinctUntilChanged().map { rows ->
            val steps = rows.associate { it.day to it.steps }
            (first.toEpochDay()..last.toEpochDay()).map { DaySteps(LocalDate.ofEpochDay(it), steps[it] ?: 0) }
        }

    override fun hours(day: LocalDate): Flow<List<HourSteps>> =
        dao.hours(day.toEpochDay()).distinctUntilChanged().map { rows ->
            val steps = rows.associate { it.hour to it.steps }
            List(24) { HourSteps(it, steps[it] ?: 0) }
        }

    override fun firstDay(): Flow<LocalDate?> =
        dao.firstDay().distinctUntilChanged().map { it?.let(LocalDate::ofEpochDay) }
}

private fun StepBucket.toRow(watch: WatchId): StepRow {
    val local = start.atOffset(offset)
    return StepRow(
        watch = watch.value,
        start = start.epochSecond,
        offset = offset.totalSeconds,
        steps = steps,
        day = local.toLocalDate().toEpochDay(),
        hour = local.hour,
    )
}
