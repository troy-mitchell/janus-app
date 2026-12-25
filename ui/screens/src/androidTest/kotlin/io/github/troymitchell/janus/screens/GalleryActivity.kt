// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.SyncState
import io.github.troymitchell.janus.model.WatchId
import io.github.troymitchell.janus.model.WatchSettings
import java.time.Instant
import java.time.ZonedDateTime
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow

/**
 * The whole interface on a real screen, with a watch that is only played: for the glass, the
 * gestures and the frame times, which no test on a computer shows. Which part comes up first is the
 * extra `scene`: `home`, `welcome`, `off`, `blocked` or `ring`.
 */
class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val scene = intent.getStringExtra("scene") ?: "home"
        val now = ZonedDateTime.now()
        val fresh = Connected.copy(
            today = Connected.today?.copy(day = now.toLocalDate()),
            heardAt = Instant.now(),
            syncedAt = Instant.now().minusSeconds(720),
            link = when (scene) {
                "off" -> LinkState.Off
                "blocked" -> LinkState.Blocked(Problem.KEY_REFUSED)
                else -> Connected.link
            },
        )
        val center = PlayCenter(fresh.takeIf { scene != "welcome" })
        if (scene == "ring") center.ringUntil.value = Instant.now().plusSeconds(60)
        center.live = { asked -> answer(center, asked) }
        center.steps = flow {
            emit(PairingStep.Connecting)
            delay(2.seconds)
            emit(PairingStep.Comparing)
            delay(4.seconds)
            emit(PairingStep.SettingUp)
            delay(3.seconds)
            center.watch.value = fresh
            emit(PairingStep.Paired(fresh.identity))
        }
        setContent {
            LaunchedEffect(Unit) {
                delay(1500.milliseconds)
                center.found.value = listOf(FoundWatch(WatchId("1"), "Ada's watch", -48, false))
                delay(2.seconds)
                center.found.value += FoundWatch(WatchId("2"), "HK10 Pro Max+", -66, false)
                center.found.value += FoundWatch(WatchId("3"), "Janus 4F2A", -79, true)
            }
            JanusApp(center, PlayHistory(today = now), PlayAccess())
        }
    }

    /** As slow as a real one. */
    private suspend fun answer(center: PlayCenter, asked: Any): Outcome {
        when (asked) {
            "sync" -> {
                center.watch.value = center.watch.value?.copy(sync = SyncState.Running)
                delay(2.seconds)
                center.watch.value =
                    center.watch.value?.let {
                        it.copy(
                            sync = SyncState.Idle,
                            today = it.today?.copy(
                                steps = (it.today?.steps ?: 0) + 760,
                            ),
                        )
                    }
            }

            is SettingsChange -> {
                delay(1.seconds)
                center.watch.value = center.watch.value?.let { it.copy(settings = it.settings?.with(asked)) }
            }

            else -> delay(500.milliseconds)
        }
        return Outcome.Done
    }

    private fun WatchSettings.with(change: SettingsChange) = copy(
        name = change.name ?: name,
        brightness = change.brightness ?: brightness,
        raiseToWake = change.raiseToWake ?: raiseToWake,
        screenTimeout = change.screenTimeout ?: screenTimeout,
        language = change.language ?: language,
        automaticLanguage = change.automaticLanguage ?: automaticLanguage,
        hour12 = change.hour12 ?: hour12,
        automaticTime = change.automaticTime ?: automaticTime,
        stepGoal = change.stepGoal ?: stepGoal,
    )
}
