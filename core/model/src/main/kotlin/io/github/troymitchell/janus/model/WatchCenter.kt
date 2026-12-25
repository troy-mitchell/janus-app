// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.model

import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Everything the interface knows of the watch. A value outlives the connection it came with: [link]
 * and [heardAt] say how fresh it is.
 */
data class WatchSnapshot(
    val identity: WatchIdentity,
    val link: LinkState,
    val abilities: Set<Ability> = emptySet(),
    val battery: Battery? = null,
    val today: Today? = null,
    val settings: WatchSettings? = null,
    val sync: SyncState = SyncState.Idle,
    /** When the history was last copied to its end. */
    val syncedAt: Instant? = null,
    /** When the watch last said anything. */
    val heardAt: Instant? = null,
    /** The watch draws attention, by its own word. Never without a connection. */
    val locating: Boolean = false,
)

/**
 * The watch, for the interface and the background service. One implementation speaks to a real one
 * (core:watch), another plays one (testing:fakes).
 *
 * Nothing here throws for what happens to a watch in daily life: being away, refusing, answering
 * late. That is an [Outcome]. Every function may be called from any thread.
 */
interface WatchCenter {
    val radio: StateFlow<RadioState>

    /** The known watch, null before the first pairing and after [forget]. */
    val watch: StateFlow<WatchSnapshot?>

    /** The watches nearby, the nearest first. Looks for them while collected, and only then. */
    fun nearby(): Flow<List<FoundWatch>>

    /**
     * Pair with a watch that was found and make it the known one. The flow does the work: to stop
     * collecting it before its end gives up.
     */
    fun pair(id: WatchId): Flow<PairingStep>

    /** Unpair, on the watch as well if it can be reached. The history stays on the phone. */
    suspend fun forget(): Outcome

    /** Keep a connection from now on, or stop. Survives a restart of the app. */
    fun keepConnected(on: Boolean)

    /**
     * Copy the time, the settings and the phone's language, and the history to its end. The time stays the
     * watch's own where its user sets it, and so does the language where its user has chosen one: that is
     * no failure.
     */
    suspend fun sync(): Outcome

    /**
     * Have the watch draw attention, or stop it. Needs [Ability.LOCATE]. [WatchSnapshot.locating] follows,
     * also when the time is up or somebody has found the watch and touches it.
     */
    suspend fun locate(on: Boolean): Outcome

    /** Change settings on the watch. [WatchSnapshot.settings] follows when the watch has done it. */
    suspend fun change(change: SettingsChange): Outcome

    /** The watch wants the phone to ring until then. Null: silence. */
    val ringUntil: StateFlow<Instant?>

    /** The user has found the phone. */
    fun stopRinging()
}
