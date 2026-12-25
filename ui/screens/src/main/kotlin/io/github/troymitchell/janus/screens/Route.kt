// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import io.github.troymitchell.janus.glass.theme.Springs

/** Every screen there is. The three places stand in the order of the bar. */
internal enum class Route {
    WELCOME,
    FIND,
    PAIRING,
    TODAY,
    ACTIVITY,
    WATCH,
    SETTINGS,
    ABOUT,
    PRIVACY,
    LICENCES,

    /** The text of one of [LICENCES]. */
    LICENCE,
}

internal val Places = listOf(Route.TODAY, Route.ACTIVITY, Route.WATCH)

/** The page one came from, if that was not one of the three places. */
internal val Route.above: Route? get() = Route.LICENCES.takeIf { this == Route.LICENCE }

/**
 * What lies below what. The way to a watch is in [pairing], which outlives a screen; [place] and
 * [detail] are where one is with a watch. Back from any place leads to Today, and from there out.
 */
internal fun routes(pairing: PairingView?, place: Route, detail: Route?): List<Route> = when (pairing) {
    is PairingView.Welcome -> listOf(Route.WELCOME)
    PairingView.Find -> listOf(Route.WELCOME, Route.FIND)
    is PairingView.Running -> listOf(Route.WELCOME, Route.FIND, Route.PAIRING)
    null -> listOfNotNull(Route.TODAY, place.takeIf { it != Route.TODAY }, detail?.above, detail)
}

/** Between places one moves sideways, as they lie in the bar. Everything else lies deeper or higher. */
internal fun move(from: Route, to: Route, back: Boolean, mirrored: Boolean): ContentTransform {
    val end = if (mirrored) -1 else 1
    return when {
        from in Places && to in Places -> {
            val way = (if (to > from) 1 else -1) * end
            fadeIn(Springs.travel()) + slideInHorizontally(Springs.travel()) { way * it / 8 } togetherWith
                fadeOut(Springs.answer()) + slideOutHorizontally(Springs.travel()) { -way * it / 8 }
        }

        back -> fadeIn(Springs.travel()) + scaleIn(Springs.travel(), .94f) togetherWith
            fadeOut(Springs.travel()) + slideOutHorizontally(Springs.travel()) { end * it / 3 }

        else -> fadeIn(Springs.travel()) + slideInHorizontally(Springs.travel()) { end * it / 3 } togetherWith
            fadeOut(Springs.travel()) + scaleOut(Springs.travel(), .94f)
    }
}
