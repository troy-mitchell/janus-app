// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.SyncState
import io.github.troymitchell.janus.model.WatchSnapshot
import java.time.Instant

/**
 * How things stand between phone and watch, in the one order that matters to a user: what the phone
 * does not allow comes before what the watch does.
 */
internal sealed interface Condition {
    data object NotAllowed : Condition

    data object BluetoothOff : Condition

    /** The user disconnected. */
    data object Off : Condition

    data class Searching(val since: Instant) : Condition

    data object Connecting : Condition

    data object Connected : Condition

    data object Syncing : Condition

    data class Blocked(val problem: Problem) : Condition

    /** It is waiting for the user, not for the watch. */
    val needsUser: Boolean get() = this is NotAllowed || this is BluetoothOff || this is Off || this is Blocked
}

internal fun condition(radio: RadioState, watch: WatchSnapshot): Condition = when (radio) {
    RadioState.NOT_ALLOWED -> Condition.NotAllowed

    RadioState.OFF -> Condition.BluetoothOff

    // A phone without Bluetooth never got as far as having a watch, unless its data was moved
    RadioState.MISSING, RadioState.READY -> when (val link = watch.link) {
        LinkState.Off -> Condition.Off
        is LinkState.Searching -> Condition.Searching(link.since)
        LinkState.Connecting -> Condition.Connecting
        is LinkState.Connected -> if (watch.sync == SyncState.Running) Condition.Syncing else Condition.Connected
        is LinkState.Blocked -> Condition.Blocked(link.reason)
    }
}
