// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** How long to wait after a failure: 1 s, then twice as long each time, at most 5 min. */
internal class Backoff {
    @Volatile
    private var failures = 0

    fun next(): Duration = minOf(1.seconds * (1 shl minOf(failures++, 20)), 5.minutes)

    fun reset() {
        failures = 0
    }
}
