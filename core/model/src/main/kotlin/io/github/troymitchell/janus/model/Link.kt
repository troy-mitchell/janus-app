// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.model

import java.time.Instant

/** Whether this phone can look for a watch at all. */
enum class RadioState {
    READY,
    OFF,

    /** The user has not allowed the app to use Bluetooth, or has taken it back. */
    NOT_ALLOWED,

    /** No Bluetooth LE. */
    MISSING,
}

/** Where the connection to the known watch is. */
sealed interface LinkState {
    /** The user wants no connection now. */
    data object Off : LinkState

    /** Looking for the watch, for as long as it takes: it is away, off, or with another client. */
    data class Searching(val since: Instant) : LinkState

    data object Connecting : LinkState

    /** Connected, encrypted, both sides know each other. The only state in which the watch hears us. */
    data class Connected(val since: Instant) : LinkState

    /** It will not get better by itself. */
    data class Blocked(val reason: Problem) : LinkState
}

/** What went wrong, for a user to act on. The interface has a text for each. */
enum class Problem {
    /** The watch does not know this phone any more. Pair again. */
    KEY_REFUSED,

    /** The watch speaks a newer protocol. Update the app. */
    APP_TOO_OLD,

    /** The app speaks a newer protocol. Update the watch. */
    WATCH_TOO_OLD,

    /** The user, on either side, said no or did not answer. */
    PAIRING_REFUSED,

    /** Out of range, or off. */
    NOT_REACHED,

    /** Not connected now. */
    NOT_CONNECTED,

    /** The watch said no. */
    REFUSED_BY_WATCH,

    /** Anything else. The log has more. */
    FAILED,
}

/** The answer to something asked of the watch. */
sealed interface Outcome {
    data object Done : Outcome

    data class Failed(val problem: Problem) : Outcome
}

sealed interface SyncState {
    data object Idle : SyncState

    data object Running : SyncState

    data class Failed(val problem: Problem) : SyncState
}

/** How far a pairing is. It ends with [Paired] or [Failed]. */
sealed interface PairingStep {
    data object Connecting : PairingStep

    /** The phone's system and the watch each show a number. The user compares them. */
    data object Comparing : PairingStep

    /** Paired. The first exchange is under way. */
    data object SettingUp : PairingStep

    data class Paired(val watch: WatchIdentity) : PairingStep

    data class Failed(val problem: Problem) : PairingStep
}
