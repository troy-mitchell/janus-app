// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.model

import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

/** The phone's clock, which the watch is set by. */
interface PhoneClock {
    fun now(): Instant

    fun zone(): ZoneId

    /** Says that the clock or the zone was changed, by the user, the network or a journey. */
    val changes: Flow<Unit>
}
