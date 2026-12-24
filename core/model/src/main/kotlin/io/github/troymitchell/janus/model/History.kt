// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow

/** Steps counted in a quarter of an hour, in the local time the watch had then. */
data class StepBucket(val start: Instant, val offset: ZoneOffset, val steps: Int)

data class DaySteps(val day: LocalDate, val steps: Int)

/** Steps by the hour of the watch's day. [hour] is 0 to 23. */
data class HourSteps(val hour: Int, val steps: Int)

/** What the interface reads. Everything is on the phone and there without a watch. */
interface ActivityHistory {
    /** Every day from [first] to [last], both included. A day without steps has 0. */
    fun days(first: LocalDate, last: LocalDate): Flow<List<DaySteps>>

    /** The 24 hours of a day. */
    fun hours(day: LocalDate): Flow<List<HourSteps>>

    /** The first day there is anything of, or null. */
    fun firstDay(): Flow<LocalDate?>
}

/** Where a copy of a watch's history stands. */
data class HistoryCursor(val historyId: Long, val next: Instant)

/** What the sync writes. A platform keeps it (platform:storage). */
interface HistoryStore : ActivityHistory {
    suspend fun cursor(watch: WatchId): HistoryCursor?

    /**
     * Buckets replace those with the same start, and the cursor moves with them or not at all. A
     * cursor that goes back within the same history means that the watch's clock did, and that the
     * watch has dropped what would lie in the future. So does the store: this watch's buckets from
     * the cursor on go before [buckets] come.
     */
    suspend fun put(watch: WatchId, buckets: List<StepBucket>, cursor: HistoryCursor)
}

/** What is remembered of the known watch between two starts of the app. */
data class KnownWatch(
    val identity: WatchIdentity,
    val keepConnected: Boolean,
    val syncedAt: Instant?,
    val battery: Battery?,
    val today: Today?,
)

interface KnownWatchStore {
    suspend fun load(): KnownWatch?

    suspend fun save(watch: KnownWatch?)
}
