// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import io.github.troymitchell.janus.model.Charge
import io.github.troymitchell.janus.model.LinkException
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.StepBucket
import io.github.troymitchell.janus.model.WatchSettings
import io.github.troymitchell.janus.protocol.SessionEnd
import janus.companion.v1.Battery
import janus.companion.v1.Bucket
import janus.companion.v1.HeartRate
import janus.companion.v1.LocaleSettings
import janus.companion.v1.Settings
import janus.companion.v1.TimeSettings
import janus.companion.v1.Today
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class TranslationTest {
    @Test
    fun `a battery keeps to 0 to 100 and does not guess about its charger`() {
        val battery = Battery(percent = 130).toModel()
        assertEquals(100, battery.percent)
        assertEquals(Charge.UNKNOWN, battery.charge)
        assertNull(battery.externalPower)
    }

    @Test
    fun `a day that is no date is no today, and a heart that does not beat was not measured`() {
        assertNull(Today(day = 0).toModel())
        assertNull(Today(day = 20261332).toModel())
        assertNull(Today(day = -1).toModel())
        val today = Today(day = 20261224, heart = HeartRate(0, 5)).toModel()!!
        assertEquals(LocalDate.of(2026, 12, 24), today.day)
        assertNull(today.heart)
        assertNull(today.steps)
    }

    @Test
    fun `a bucket has the time and the offset the watch had`() {
        assertEquals(
            StepBucket(Instant.ofEpochSecond(1_798_093_800), ZoneOffset.ofHoursMinutes(-3, -30), 96),
            Bucket(1_798_093_800, 96, -210).toModel(),
        )
        // After 2038 a uint32 looks negative
        assertEquals(4_000_000_000L, Bucket(4_000_000_000L.toInt(), 1, 0).toModel().start.epochSecond)
        for (bad in listOf(Bucket(0, 1, 841), Bucket(0, 1, -841), Bucket(0, -1, 0))) {
            assertEquals(Problem.FAILED, assertThrows(LinkException::class.java) { bad.toModel() }.problem)
        }
    }

    @Test
    fun `only what is to change is sent`() {
        val settings = SettingsChange(screenTimeout = 0).toSchema()
        assertEquals(0, settings.display?.timeout_s)
        assertNull(settings.display?.brightness)
        assertNull(settings.locale)
        assertNull(settings.device)
        assertNull(settings.goals)
        assertNull(settings.time)
        assertEquals(WatchSettings(), Settings().toModel(emptyList()))
    }

    @Test
    fun `who sets the clock is on, off or no question of this watch`() {
        for (automatic in listOf(true, false)) {
            val schema = Settings(time = TimeSettings(automatic))
            assertEquals(WatchSettings(automaticTime = automatic), schema.toModel(emptyList()))
            assertEquals(schema, SettingsChange(automaticTime = automatic).toSchema())
        }
        assertNull(Settings(time = TimeSettings()).toModel(emptyList()).automaticTime)
    }

    @Test
    fun `whose language it is, is the phone's, the user's or no question of this watch`() {
        for (automatic in listOf(true, false)) {
            val schema = Settings(locale = LocaleSettings(language = "zh", automatic = automatic))
            assertEquals(
                WatchSettings(language = "zh", automaticLanguage = automatic),
                schema.toModel(emptyList()),
            )
            assertEquals(schema, SettingsChange(language = "zh", automaticLanguage = automatic).toSchema())
        }
        // Alone each of them means something else
        assertEquals(Settings(locale = LocaleSettings(language = "zh")), SettingsChange(language = "zh").toSchema())
        assertEquals(
            Settings(locale = LocaleSettings(automatic = true)),
            SettingsChange(automaticLanguage = true).toSchema(),
        )
        val without = Settings(locale = LocaleSettings(language = "zh")).toModel(emptyList())
        assertNull(without.automaticLanguage)
    }

    @Test
    fun `the radio's reason for a lost connection is kept`() {
        val refused = LinkException(Problem.KEY_REFUSED, "status 5")
        assertEquals(Problem.KEY_REFUSED, SessionEnd.Lost(refused).toLinkException().problem)
        assertEquals(Problem.NOT_REACHED, SessionEnd.Lost(null).toLinkException().problem)
    }
}
