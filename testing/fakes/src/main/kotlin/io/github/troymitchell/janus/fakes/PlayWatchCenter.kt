// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.fakes

import io.github.troymitchell.janus.model.Ability
import io.github.troymitchell.janus.model.ActivityHistory
import io.github.troymitchell.janus.model.Battery
import io.github.troymitchell.janus.model.Charge
import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.Language
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.SyncState
import io.github.troymitchell.janus.model.Today
import io.github.troymitchell.janus.model.WatchCenter
import io.github.troymitchell.janus.model.WatchId
import io.github.troymitchell.janus.model.WatchIdentity
import io.github.troymitchell.janus.model.WatchSettings
import io.github.troymitchell.janus.model.WatchSnapshot
import java.time.Instant
import java.time.ZoneId
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/**
 * A watch and its wearer, played: for previews, screenshots, tests on a device and the demo mode of a
 * debug build. The same [scene], [now] and [zone] always give the same picture. What the user does
 * works as with a real watch, after the time that one needs, and is gone with the object.
 *
 * It owns no coroutine: everything happens in the caller's.
 */
class PlayWatchCenter private constructor(
    scene: PlayScene,
    private val now: Instant,
    zone: ZoneId,
    private val history: ActivityHistory,
) : WatchCenter, ActivityHistory by history {

    constructor(scene: PlayScene = PlayScene(), now: Instant = NOW, zone: ZoneId = ZONE) :
        this(scene, now, zone, FixedHistory(bucketsOf(scene, now, zone)))

    constructor(name: String, now: Instant = NOW, zone: ZoneId = ZONE) :
        this(requireNotNull(PlayScene.named[name]) { "no scene $name" }, now, zone)

    private val identity = WatchIdentity(ID, "Janus", "HK10 Pro Max+", "0.0.1-play", "JNS-000042")

    private val connected = WatchSnapshot(
        identity = identity,
        link = LinkState.Connected(now.minusSeconds(2_400)),
        abilities = Ability.entries.toSet(),
        battery = Battery(scene.battery, Charge.NOT_CHARGING, externalPower = false),
        today = Today(
            day = now.atZone(zone).toLocalDate(),
            steps = stepsToday(scene, now, zone),
            stepGoal = GOAL,
            distanceMeters = stepsToday(scene, now, zone) * 7 / 10,
            activeKcal = stepsToday(scene, now, zone) / 25,
        ),
        settings = WatchSettings(
            name = "Janus",
            brightness = 60,
            raiseToWake = true,
            screenTimeout = 10,
            language = PHONE_LANGUAGE,
            automaticLanguage = true,
            hour12 = false,
            automaticTime = true,
            stepGoal = GOAL,
            languages = listOf(Language("en", "English"), Language("zh", "简体中文")),
        ),
        sync = if (scene.syncing) SyncState.Running else SyncState.Idle,
        syncedAt = now.minusSeconds(if (scene.link == PlayScene.Link.CONNECTED) 90 else 7_500),
        heardAt = now.minusSeconds(if (scene.link == PlayScene.Link.CONNECTED) 5 else 7_300),
    )

    override val radio = MutableStateFlow(scene.radio)

    override val watch = MutableStateFlow(
        when (scene.link) {
            null -> null
            PlayScene.Link.CONNECTED -> connected
            else -> connected.copy(link = linkOf(scene), sync = SyncState.Idle)
        },
    )

    override val ringUntil = MutableStateFlow(now.plusSeconds(30).takeIf { scene.ringing })

    private fun linkOf(scene: PlayScene): LinkState = when (scene.link) {
        PlayScene.Link.SEARCHING -> LinkState.Searching(now.minusSeconds(7_200))
        PlayScene.Link.CONNECTING -> LinkState.Connecting
        PlayScene.Link.CONNECTED -> connected.link
        PlayScene.Link.BLOCKED -> LinkState.Blocked(scene.problem)
        PlayScene.Link.OFF, null -> LinkState.Off
    }

    override fun nearby(): Flow<List<FoundWatch>> = flow {
        if (radio.value != RadioState.READY) {
            emit(emptyList())
            radio.first { it == RadioState.READY }
        }
        emit(emptyList())
        delay(900.milliseconds)
        emit(NEARBY.take(1))
        delay(700.milliseconds)
        emit(NEARBY)
        // The signal of the second one breathes a little, as signals do
        while (true) {
            for (signal in intArrayOf(-71, -73, -70, -74)) {
                delay(1.seconds)
                emit(listOf(NEARBY[0], NEARBY[1].copy(signal = signal)))
            }
        }
    }

    override fun pair(id: WatchId): Flow<PairingStep> = flow {
        val found = NEARBY.firstOrNull { it.id == id }
        emit(PairingStep.Connecting)
        delay(1.seconds)
        // The second one is there to show what a refusal looks like
        if (found != NEARBY[0]) {
            emit(PairingStep.Comparing)
            delay(3.seconds)
            emit(PairingStep.Failed(Problem.PAIRING_REFUSED))
            return@flow
        }
        emit(PairingStep.Comparing)
        delay(3.seconds)
        emit(PairingStep.SettingUp)
        delay(1.seconds)
        watch.value = connected
        emit(PairingStep.Paired(identity))
    }

    override suspend fun forget(): Outcome {
        delay(300.milliseconds)
        watch.value = null
        return Outcome.Done
    }

    override fun keepConnected(on: Boolean) = watch.update {
        it?.copy(link = if (on) connected.link else LinkState.Off, locating = false)
    }

    override suspend fun sync(): Outcome = whenConnected {
        watch.update { it?.copy(sync = SyncState.Running) }
        delay(1_800.milliseconds)
        watch.update { it?.copy(sync = SyncState.Idle, syncedAt = now, heardAt = now) }
    }

    override suspend fun locate(on: Boolean): Outcome = whenConnected {
        watch.update { it?.copy(locating = on) }
    }

    override suspend fun change(change: SettingsChange): Outcome = whenConnected {
        watch.update { snapshot ->
            snapshot?.copy(
                settings = snapshot.settings?.with(change),
                today = snapshot.today?.copy(stepGoal = change.stepGoal ?: snapshot.today?.stepGoal),
                identity = snapshot.identity.copy(name = change.name ?: snapshot.identity.name),
            )
        }
    }

    override fun stopRinging() {
        ringUntil.value = null
    }

    private suspend fun whenConnected(action: suspend () -> Unit): Outcome {
        if (watch.value?.link !is LinkState.Connected) return Outcome.Failed(Problem.NOT_CONNECTED)
        delay(250.milliseconds)
        action()
        return Outcome.Done
    }

    companion object {
        /** A Thursday afternoon, with most of the goal done. */
        val NOW: Instant = Instant.parse("2026-12-24T16:42:00Z")
        val ZONE: ZoneId = ZoneId.of("Europe/London")

        private val ID = WatchId("play")
        private const val GOAL = 8000

        /** The played phone's. */
        private const val PHONE_LANGUAGE = "en"
        private val NEARBY = listOf(
            FoundWatch(ID, "Janus", signal = -48, paired = false),
            FoundWatch(WatchId("play-2"), "Janus 4F2A", signal = -72, paired = false),
        )

        private fun bucketsOf(scene: PlayScene, now: Instant, zone: ZoneId) = scene.days?.let {
            PlayHistory.buckets(now.atZone(zone).toLocalDate().minusDays(it.toLong()), now, zone)
        }.orEmpty()

        /** The same steps as in the history's last day, so that Today and Activity agree. */
        private fun stepsToday(scene: PlayScene, now: Instant, zone: ZoneId) =
            bucketsOf(scene.copy(days = scene.days?.let { 0 }), now, zone).sumOf { it.steps }

        private fun WatchSettings.with(change: SettingsChange) = copy(
            name = change.name ?: name,
            brightness = change.brightness ?: brightness,
            raiseToWake = change.raiseToWake ?: raiseToWake,
            screenTimeout = change.screenTimeout ?: screenTimeout,
            // At once, where a real phone has to say its language after the answer
            language = change.language ?: PHONE_LANGUAGE.takeIf { change.automaticLanguage == true } ?: language,
            automaticLanguage = change.automaticLanguage ?: automaticLanguage,
            hour12 = change.hour12 ?: hour12,
            automaticTime = change.automaticTime ?: automaticTime,
            stepGoal = change.stepGoal ?: stepGoal,
        )
    }
}
