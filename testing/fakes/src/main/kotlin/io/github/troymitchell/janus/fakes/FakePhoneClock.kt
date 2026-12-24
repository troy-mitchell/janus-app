// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.fakes

import io.github.troymitchell.janus.model.PhoneClock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableSharedFlow

/** A phone's clock that goes with [elapsedMillis], such as a test's virtual time. */
class FakePhoneClock(
    private var start: Instant = Instant.parse("2026-12-24T08:00:00Z"),
    private var zone: ZoneId = ZoneId.of("Europe/London"),
    private val elapsedMillis: () -> Long,
) : PhoneClock {
    override val changes = MutableSharedFlow<Unit>()

    override fun now(): Instant = start.plusMillis(elapsedMillis())

    override fun zone(): ZoneId = zone

    /** The processor stands still for a while, and the clock does not. Nobody is told. */
    fun sleep(duration: Duration) {
        start += duration
    }

    /** The user travels, or puts the clock to another time. */
    suspend fun change(zone: ZoneId = this.zone, by: Duration = Duration.ZERO) {
        this.zone = zone
        start += by
        changes.emit(Unit)
    }
}
