// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import io.github.troymitchell.janus.model.Battery
import io.github.troymitchell.janus.model.Charge
import io.github.troymitchell.janus.model.HeartRate
import io.github.troymitchell.janus.model.Language
import io.github.troymitchell.janus.model.LinkException
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.StepBucket
import io.github.troymitchell.janus.model.Today
import io.github.troymitchell.janus.model.WatchSettings
import io.github.troymitchell.janus.protocol.BadAnswerException
import io.github.troymitchell.janus.protocol.CloseReason
import io.github.troymitchell.janus.protocol.NoAnswerException
import io.github.troymitchell.janus.protocol.PROTOCOL_MAJOR
import io.github.troymitchell.janus.protocol.RefusedException
import io.github.troymitchell.janus.protocol.SessionEnd
import io.github.troymitchell.janus.protocol.SessionEndedException
import io.github.troymitchell.janus.protocol.SessionException
import io.github.troymitchell.janus.protocol.Status
import io.github.troymitchell.janus.protocol.VersionException
import janus.companion.v1.Battery as BatterySchema
import janus.companion.v1.Bucket
import janus.companion.v1.ChargeState
import janus.companion.v1.DeviceSettings
import janus.companion.v1.DisplaySettings
import janus.companion.v1.GoalSettings
import janus.companion.v1.LocaleSettings
import janus.companion.v1.Settings
import janus.companion.v1.TimeSettings
import janus.companion.v1.Today as TodaySchema
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/*
 * Between the schemas and the model. A value that is not there stays away, and one that cannot be is
 * dropped: never a 0 in its place.
 */

internal fun BatterySchema.toModel() = Battery(
    percent = percent.coerceIn(0, 100),
    charge = when (state) {
        ChargeState.CHARGE_STATE_UNKNOWN -> Charge.UNKNOWN
        ChargeState.CHARGE_STATE_NOT_CHARGING -> Charge.NOT_CHARGING
        ChargeState.CHARGE_STATE_CHARGING -> Charge.CHARGING
        ChargeState.CHARGE_STATE_FULL -> Charge.FULL
    },
    externalPower = external_power,
)

/** Null if the day is no date, as on a watch whose clock was never set. */
internal fun TodaySchema.toModel(): Today? {
    val date = try {
        LocalDate.of(day / 10_000, day / 100 % 100, day % 100)
    } catch (_: DateTimeException) {
        return null
    }
    return Today(
        day = date,
        steps = steps,
        stepGoal = step_goal,
        distanceMeters = distance_m,
        activeKcal = active_kcal,
        heart = heart?.takeIf { it.bpm > 0 }?.let { HeartRate(it.bpm, it.measured_at.toInstant()) },
    )
}

internal fun Bucket.toModel(): StepBucket {
    // The specification's range. Anything else is no answer to work with
    if (utc_offset_min !in -840..840 || steps < 0) throw LinkException(Problem.FAILED, "a bad bucket")
    return StepBucket(start.toInstant(), ZoneOffset.ofTotalSeconds(utc_offset_min * 60), steps)
}

private fun Int.toInstant() = Instant.ofEpochSecond(toUInt().toLong())

internal fun Settings?.toModel(languages: List<Language>) = WatchSettings(
    name = this?.device?.name,
    brightness = this?.display?.brightness,
    raiseToWake = this?.display?.raise_to_wake,
    screenTimeout = this?.display?.timeout_s,
    language = this?.locale?.language,
    automaticLanguage = this?.locale?.automatic,
    hour12 = this?.locale?.hour12,
    automaticTime = this?.time?.automatic,
    stepGoal = this?.goals?.steps,
    languages = languages,
)

/** A group without a value is left out, as an encoder of the watch's side would. */
internal fun SettingsChange.toSchema() = Settings(
    display = DisplaySettings(brightness = brightness, raise_to_wake = raiseToWake, timeout_s = screenTimeout)
        .takeIf { it != DisplaySettings() },
    locale = LocaleSettings(language, hour12, automaticLanguage).takeIf { it != LocaleSettings() },
    device = DeviceSettings(name).takeIf { it != DeviceSettings() },
    goals = GoalSettings(stepGoal).takeIf { it != GoalSettings() },
    time = TimeSettings(automaticTime).takeIf { it != TimeSettings() },
)

internal fun SessionEnd.toLinkException(): LinkException {
    val problem = when (this) {
        is SessionEnd.Lost -> (cause as? LinkException)?.problem ?: Problem.NOT_REACHED

        is SessionEnd.Closed -> when (reason) {
            CloseReason.FORGOTTEN, CloseReason.SECURITY -> Problem.KEY_REFUSED

            CloseReason.VERSION -> Problem.APP_TOO_OLD

            CloseReason.DONE, CloseReason.RESTART, CloseReason.OVERLOAD -> Problem.NOT_REACHED

            CloseReason.PROTOCOL, CloseReason.SEQUENCE, CloseReason.TOO_LONG, CloseReason.NO_HELLO ->
                Problem.FAILED
        }
    }
    return LinkException(problem, "session ended: $this", (this as? SessionEnd.Lost)?.cause)
}

internal fun SessionException.toLinkException(): LinkException = when (this) {
    is SessionEndedException -> end.toLinkException()

    is NoAnswerException -> LinkException(Problem.NOT_REACHED, "$message", this)

    is BadAnswerException -> LinkException(Problem.FAILED, "$message", this)

    is RefusedException -> {
        val no = status in setOf(Status.UNKNOWN, Status.INVALID, Status.DENIED, Status.NOT_FOUND)
        LinkException(if (no) Problem.REFUSED_BY_WATCH else Problem.FAILED, "$message", this)
    }

    is VersionException -> {
        // One that does not say which must be newer: there is none older than the first
        val older = theirs?.let { it < PROTOCOL_MAJOR } ?: false
        LinkException(if (older) Problem.WATCH_TOO_OLD else Problem.APP_TOO_OLD, "$message", this)
    }
}
