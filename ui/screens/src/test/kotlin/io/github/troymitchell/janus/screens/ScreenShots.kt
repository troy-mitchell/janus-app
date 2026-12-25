// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.troymitchell.janus.glass.PHONE
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.picture
import io.github.troymitchell.janus.glass.theme.JanusTheme
import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.SyncState
import io.github.troymitchell.janus.model.WatchId
import java.time.ZonedDateTime
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What is different between two pictures of the same screen. */
internal data class Look(
    val name: String,
    val dark: Boolean = false,
    val language: String = "en",
    val font: Float = 1f,
    val size: String = "w411dp-h914dp",
    val quality: GlassQuality = GlassQuality.LENS,
    val rtl: Boolean = false,
)

private val Light = Look("light")
private val Dark = Look("dark", dark = true)
private val Chinese = Look("zh", language = "zh-rCN")
private val Large = Look("large", font = 2f)
private val Small = Look("small", size = "w360dp-h640dp")
private val Solid = Look("solid", quality = GlassQuality.SOLID)
private val SolidDark = Look("solid-dark", dark = true, quality = GlassQuality.SOLID)
private val FrostDark = Look("frost-dark", dark = true, quality = GlassQuality.FROST)
private val Rtl = Look("rtl", rtl = true)

/** Each screen as a user finds it, by the way a user takes. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class ScreenShots {
    @get:Rule
    val rule = createComposeRule()

    private fun shot(
        name: String,
        look: Look,
        center: PlayCenter,
        history: PlayHistory = PlayHistory(),
        now: ZonedDateTime = Now,
        act: () -> Unit = {
        },
    ) {
        RuntimeEnvironment.setQualifiers("+${look.language}-${look.size}")
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).versionName = "1.0.0"
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, look.font),
                LocalLayoutDirection provides if (look.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                JanusTheme(look.dark, look.quality, motion = true) {
                    JanusContent(center, history, PlayAccess()) { now }
                }
            }
        }
        rule.waitForIdle()
        act()
        rule.waitForIdle()
        rule.onRoot().picture("$name-${look.name}")
    }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
    }

    /** From today to the watch, and there on to the page behind [row]. */
    private fun open(look: Look, row: Int) {
        tap(if (look.language == "en") "Watch" else "手表")
        rule.reach(hasText(text(row))).performClick()
        rule.waitForIdle()
    }

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun today(look: Look) = shot("today", look, PlayCenter(Connected))

    @Test fun todayLight() = today(Light)

    @Test fun todayDark() = today(Dark)

    @Test fun todayChinese() = today(Chinese)

    @Test fun todayLarge() = today(Large)

    @Test fun todaySmall() = today(Small)

    @Test fun todaySolid() = today(Solid)

    @Test fun todayRtl() = today(Rtl)

    private fun activity(
        look: Look,
        name: String = if (look.language == "en") "Activity" else "活动",
    ) = shot("activity", look, PlayCenter(Connected)) { tap(name) }

    @Test fun activityLight() = activity(Light)

    @Test fun activityDark() = activity(Dark)

    @Test fun activityChinese() = activity(Chinese)

    @Test fun activityLarge() = activity(Large)

    @Test fun activitySmall() = activity(Small)

    @Test fun activityMonth() = shot("month", Dark, PlayCenter(Connected)) {
        tap("Activity")
        tap("Month")
    }

    private fun watch(look: Look) = shot("watch", look, PlayCenter(Connected)) {
        tap(
            if (look.language == "en") "Watch" else "手表",
        )
    }

    @Test fun watchLight() = watch(Light)

    @Test fun watchDark() = watch(Dark)

    @Test fun watchChinese() = watch(Chinese)

    @Test fun watchLarge() = watch(Large)

    @Test fun watchSmall() = watch(Small)

    /** The end of the watch's page. */
    private fun groups(look: Look) = shot("watch-groups", look, PlayCenter(Connected)) {
        tap(if (look.language == "en") "Watch" else "手表")
        rule.reach(hasText(text(R.string.watch_unpair)))
    }

    @Test fun groupsLight() = groups(Light)

    @Test fun groupsDark() = groups(Dark)

    @Test fun groupsChinese() = groups(Chinese)

    @Test fun groupsLarge() = groups(Large)

    @Test fun groupsSmall() = groups(Small)

    /** After a restart of the app, before the watch is connected. */
    private fun away(look: Look) = shot(
        "watch-away",
        look,
        PlayCenter(
            Connected.copy(
                link = LinkState.Searching(Now.minusMinutes(20).toInstant()),
                abilities = emptySet(),
                settings = null,
            ),
        ),
    ) {
        tap(if (look.language == "en") "Watch" else "手表")
        rule.reach(hasText(text(R.string.watch_about)))
    }

    @Test fun awayLight() = away(Light)

    @Test fun awayDark() = away(Dark)

    @Test fun awayChinese() = away(Chinese)

    @Test fun awayLarge() = away(Large)

    /** A watch that goes by the phone, and has its language. */
    private fun likePhone(look: Look) =
        Connected.copy(settings = Settings.copy(language = if (look.language == "en") "en" else "zh"))

    private fun settings(look: Look) = shot("settings", look, PlayCenter(likePhone(look))) {
        open(look, R.string.watch_settings)
    }

    @Test fun settingsLight() = settings(Light)

    @Test fun settingsDark() = settings(Dark)

    @Test fun settingsChinese() = settings(Chinese)

    @Test fun settingsLarge() = settings(Large)

    /** The user sets the watch's clock on the watch. */
    @Test fun ownTime() = shot(
        "settings-own-time",
        Dark,
        PlayCenter(Connected.copy(settings = Settings.copy(automaticTime = false))),
    ) { open(Dark, R.string.watch_settings) }

    /** The question for the language, while the watch speaks the phone's. */
    private fun language(look: Look) = shot("language", look, PlayCenter(likePhone(look))) {
        open(look, R.string.watch_settings)
        rule.reach(hasText(text(R.string.settings_language))).performClick()
    }

    @Test fun languageLight() = language(Light)

    @Test fun languageDark() = language(Dark)

    @Test fun languageChinese() = language(Chinese)

    @Test fun languageLarge() = language(Large)

    @Test fun goal() = shot("goal", Light, PlayCenter(Connected)) {
        tap("Watch")
        tap("Settings")
        tap("Daily goal")
    }

    @Test fun goalDark() = shot("goal", Dark, PlayCenter(Connected)) {
        tap("Watch")
        tap("Settings")
        tap("Daily goal")
    }

    @Test fun name() = shot("name", Light, PlayCenter(Connected)) {
        tap("Watch")
        tap("Settings")
        tap("Name")
        rule.mainClock.autoAdvance = false
    }

    @Test fun offline() {
        val center = PlayCenter(likePhone(Chinese))
        shot("offline", Chinese, center) {
            open(Chinese, R.string.watch_settings)
            center.radio.value = RadioState.OFF
        }
    }

    @Test fun timeout() = shot("timeout", Dark, PlayCenter(Connected)) {
        tap("Watch")
        tap("Settings")
        tap("Turns off after")
    }

    private fun about(look: Look) = shot("about", look, PlayCenter(Connected)) {
        open(look, R.string.watch_about)
    }

    @Test fun aboutLight() = about(Light)

    @Test fun aboutDark() = about(Dark)

    @Test fun aboutChinese() = about(Chinese)

    @Test fun aboutLarge() = about(Large)

    @Test fun aboutSmall() = about(Small)

    private fun privacy(look: Look) = shot("privacy", look, PlayCenter(Connected)) {
        open(look, R.string.this_app_privacy)
    }

    @Test fun privacyLight() = privacy(Light)

    @Test fun privacyDark() = privacy(Dark)

    @Test fun privacyChinese() = privacy(Chinese)

    @Test fun privacyLarge() = privacy(Large)

    @Test fun privacySmall() = privacy(Small)

    private fun licences(look: Look) = shot("licences", look, PlayCenter(Connected)) {
        open(look, R.string.this_app_licences)
    }

    @Test fun licencesLight() = licences(Light)

    @Test fun licencesDark() = licences(Dark)

    @Test fun licencesChinese() = licences(Chinese)

    @Test fun licencesLarge() = licences(Large)

    @Test fun licencesSmall() = licences(Small)

    /** One of them in full, with what its authors ask to be named for. */
    private fun licence(look: Look, work: String = "Kotlin") = shot(
        if (work == "Kotlin") "licence" else "licence-own",
        look,
        PlayCenter(Connected),
    ) {
        open(look, R.string.this_app_licences)
        rule.reach(hasText(work) and hasClickAction()).performClick()
    }

    @Test fun licenceLight() = licence(Light)

    @Test fun licenceDark() = licence(Dark)

    @Test fun licenceChinese() = licence(Chinese)

    @Test fun licenceLarge() = licence(Large)

    @Test fun licenceSmall() = licence(Small)

    @Test fun licenceOwn() = licence(Chinese, "Janus")

    @Test fun unpair() = shot("unpair", Light, PlayCenter(Connected)) {
        open(Light, R.string.watch_unpair)
    }

    private fun welcome(look: Look) = shot("welcome", look, PlayCenter(radio = RadioState.NOT_ALLOWED))

    @Test fun welcomeLight() = welcome(Light)

    @Test fun welcomeDark() = welcome(Dark)

    @Test fun welcomeChinese() = welcome(Chinese)

    @Test fun welcomeLarge() = welcome(Large)

    @Test fun welcomeSmall() = welcome(Small)

    @Test fun welcomeSolid() = welcome(SolidDark)

    @Test fun welcomeFrost() = welcome(FrostDark)

    private fun find(look: Look) = shot(
        "find",
        look,
        PlayCenter().apply {
            found.value = listOf(
                FoundWatch(WatchId("1"), "Ada's watch", -48, false),
                FoundWatch(WatchId("2"), "HK10 Pro Max+", -66, false),
                FoundWatch(WatchId("3"), "Janus 4F2A", -79, true),
            )
        },
    ) {
        tap(
            if (look.language == "en") "Find my watch" else "查找我的手表",
        )
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(2200)
    }

    @Test fun findLight() = find(Light)

    @Test fun findDark() = find(Dark)

    @Test fun findChinese() = find(Chinese)

    @Test fun findLarge() = find(Large)

    @Test fun findSmall() = find(Small)

    @Test fun findRtl() = find(Rtl)

    @Test fun lookingAround() = shot("find-empty", Dark, PlayCenter()) {
        tap("Find my watch")
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(2200)
    }

    private fun pairing(name: String, step: PairingStep, look: Look) = shot(
        name,
        look,
        PlayCenter().apply {
            found.value = listOf(FoundWatch(WatchId("1"), "Ada's watch", -48, false))
            steps = flow {
                emit(step)
                awaitCancellation()
            }
        },
    ) {
        tap(if (look.language == "en") "Find my watch" else "查找我的手表")
        // It may never come to rest
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Ada's watch").performClick()
        rule.mainClock.advanceTimeBy(1_700)
    }

    private fun comparing(look: Look) = pairing("compare", PairingStep.Comparing, look)

    @Test fun comparingLight() = comparing(Light)

    @Test fun comparingDark() = comparing(Dark)

    @Test fun comparingChinese() = comparing(Chinese)

    @Test fun comparingLarge() = comparing(Large)

    @Test fun comparingSmall() = comparing(Small)

    private fun settingUp(look: Look) = pairing("setting-up", PairingStep.SettingUp, look)

    @Test fun settingUpLight() = settingUp(Light)

    @Test fun settingUpDark() = settingUp(Dark)

    private fun paired(look: Look) = pairing("paired", PairingStep.Paired(Identity), look)

    @Test fun pairedLight() = paired(Light)

    @Test fun pairedDark() = paired(Dark)

    @Test fun pairedChinese() = paired(Chinese)

    private fun failed(look: Look) = pairing("failed", PairingStep.Failed(Problem.PAIRING_REFUSED), look)

    @Test fun failedLight() = failed(Light)

    @Test fun failedDark() = failed(Dark)

    @Test fun failedLarge() = failed(Large)

    @Test fun failedSmall() = failed(Small)

    @Test fun syncing() = shot("syncing", Dark, PlayCenter(Connected.copy(sync = SyncState.Running))) {
        rule.mainClock.autoAdvance = false
    }

    @Test fun reached() = shot(
        "reached",
        Light,
        PlayCenter(Connected.copy(today = Connected.today!!.copy(steps = 10480))),
    )

    @Test fun off() = shot(
        "off",
        Light,
        PlayCenter(Connected.copy(link = LinkState.Off, heardAt = Now.minusHours(3).toInstant())),
    )

    @Test fun searching() = shot(
        "searching",
        Dark,
        PlayCenter(
            Connected.copy(
                link = LinkState.Searching(Now.minusMinutes(20).toInstant()),
                heardAt = Now.minusMinutes(20).toInstant(),
            ),
        ),
    )

    @Test fun blocked() = shot(
        "blocked",
        Light,
        PlayCenter(
            Connected.copy(link = LinkState.Blocked(Problem.KEY_REFUSED), heardAt = Now.minusDays(1).toInstant()),
        ),
    )

    @Test fun bluetoothOff() = shot("bluetooth-off", Chinese, PlayCenter(Connected, RadioState.OFF))

    @Test fun activityEmpty() = shot("activity-empty", Dark, PlayCenter(Connected), PlayHistory(first = null)) {
        tap("Activity")
    }

    @Test fun empty() = shot("empty", Light, PlayCenter(Connected.copy(today = null)), PlayHistory(first = null))

    @Test fun ringing() = shot(
        "ring",
        Dark,
        PlayCenter(Connected).apply { ringUntil.value = Now.plusSeconds(30).toInstant() },
    ) { rule.mainClock.autoAdvance = false }
}
