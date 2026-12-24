// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.fakes

import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState

/** What [PlayWatchCenter] plays. [named] has those worth a picture. */
data class PlayScene(
    /** Null: no watch is known yet. */
    val link: Link? = Link.CONNECTED,
    /** With [Link.BLOCKED]. */
    val problem: Problem = Problem.KEY_REFUSED,
    val radio: RadioState = RadioState.READY,
    val syncing: Boolean = false,
    /** Percent. */
    val battery: Int = 76,
    /** Days of history before today. Null: none, not even of today. */
    val days: Int? = 40,
    val ringing: Boolean = false,
) {
    enum class Link { OFF, SEARCHING, CONNECTING, CONNECTED, BLOCKED }

    companion object {
        const val DEFAULT = "connected"

        /** By the name that `--es state` takes. Listed in docs/testing.md. */
        val named: Map<String, PlayScene> = buildMap {
            put("no-watch", PlayScene(link = null, days = null))
            put("bluetooth-off", PlayScene(link = null, days = null, radio = RadioState.OFF))
            put("not-allowed", PlayScene(link = null, days = null, radio = RadioState.NOT_ALLOWED))
            put("no-bluetooth", PlayScene(link = null, days = null, radio = RadioState.MISSING))
            put("off", PlayScene(link = Link.OFF))
            put("searching", PlayScene(link = Link.SEARCHING))
            put("connecting", PlayScene(link = Link.CONNECTING))
            put(DEFAULT, PlayScene())
            for (problem in Problem.entries) {
                val name = problem.name.lowercase().replace('_', '-')
                put("blocked-$name", PlayScene(link = Link.BLOCKED, problem = problem))
            }
            put("syncing", PlayScene(syncing = true))
            put("low-battery", PlayScene(battery = 7))
            put("empty-history", PlayScene(days = null))
            put("full-year", PlayScene(days = 365))
            put("ringing", PlayScene(ringing = true))
        }
    }
}
