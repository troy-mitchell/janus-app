// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.model

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

/**
 * A protocol, as the rest of the app sees it. Our own is core:protocol behind an adapter in
 * core:watch. Support for another kind of watch is another implementation: neither the center,
 * the stores nor the interface know which one is in use.
 */
interface WatchDriver {
    /** Begin a session on an open pipe. Throws a [LinkException]. */
    suspend fun open(pipe: PacketPipe, id: WatchId): WatchSession
}

/** A watch that answers. Every function throws a [LinkException] once the session has ended. */
interface WatchSession {
    val identity: WatchIdentity
    val abilities: Set<Ability>

    /**
     * Changes and requests from the watch. Ends or fails with the session. What a function below
     * learns of the battery, today and the settings is told here as well, all in the order in which
     * the watch said it: who keeps the last one has the truth. To be collected once, without waiting
     * for an answer of the session in between.
     */
    val events: Flow<WatchEvent>

    /**
     * Set the clock and the zone. Returns how far the watch was off, positive if behind. A watch whose
     * user sets its clock refuses: [WatchSettings.automaticTime].
     */
    suspend fun setTime(now: Instant, zone: ZoneId): Duration

    suspend fun battery(): Battery

    suspend fun today(): Today

    suspend fun settings(): WatchSettings

    suspend fun change(change: SettingsChange): WatchSettings

    /** The history from [cursor] on, page by page. Null reads all there is. */
    fun history(cursor: HistoryCursor?): Flow<HistoryPage>

    suspend fun locate(duration: Duration)

    /** How eagerly the watch should tell of changes. */
    suspend fun listen(attention: Attention)

    /** Have the watch forget this phone. The session ends with it. */
    suspend fun forget()

    /** End on purpose. */
    suspend fun close()
}

data class HistoryPage(val buckets: List<StepBucket>, val cursor: HistoryCursor)

enum class Attention {
    /** On the screen: at once. */
    WATCHING,

    /** In the background: rarely, for the batteries of both. */
    RESTING,
}

sealed interface WatchEvent {
    data class BatteryChanged(val battery: Battery) : WatchEvent

    data class TodayChanged(val today: Today) : WatchEvent

    data class SettingsChanged(val settings: WatchSettings) : WatchEvent

    /** How much longer the watch draws attention. Zero: somebody has found it, or gave up. */
    data class LocateChanged(val left: Duration) : WatchEvent

    /** Zero: stop ringing. */
    data class RingPhone(val duration: Duration) : WatchEvent
}
