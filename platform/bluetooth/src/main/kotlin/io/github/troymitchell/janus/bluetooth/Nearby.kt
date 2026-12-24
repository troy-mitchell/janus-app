// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.bluetooth

import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.WatchId
import kotlin.math.roundToInt

/** One advertisement of a watch, as the scanner has it. */
internal data class Sighting(
    val address: String,
    val name: String?,
    val signal: Int,
    val paired: Boolean,
)

/**
 * The watches around, out of single sightings. The strength of a signal jumps by 10 dB from one
 * advertisement to the next, so it is smoothed: a list that changes its order all the time cannot be
 * touched. Time is in ms of any clock that does not jump.
 */
internal class Nearby {
    private class Seen(var sighting: Sighting, var signal: Double, var at: Long)

    private val seen = LinkedHashMap<String, Seen>()

    fun see(sighting: Sighting, now: Long) {
        val before = seen[sighting.address]
        if (before == null) {
            seen[sighting.address] = Seen(sighting, sighting.signal.toDouble(), now)
        } else {
            // The name is in the scan response, which does not come with every advertisement
            before.sighting = sighting.copy(name = sighting.name ?: before.sighting.name)
            before.signal += (sighting.signal - before.signal) * SMOOTHING
            before.at = now
        }
    }

    /** The nearest first. One not heard for a while is gone. */
    fun list(now: Long): List<FoundWatch> {
        seen.values.removeAll { now - it.at > GONE_MS }
        return seen.values.map {
            FoundWatch(
                id = WatchId(it.sighting.address),
                name = it.sighting.name.orEmpty(),
                signal = it.signal.roundToInt(),
                paired = it.sighting.paired,
            )
        }.sortedByDescending(FoundWatch::signal)
    }

    internal companion object {
        const val SMOOTHING = 0.25

        /** Several intervals of a watch that advertises slowly to save power. */
        const val GONE_MS = 8_000L
    }
}
