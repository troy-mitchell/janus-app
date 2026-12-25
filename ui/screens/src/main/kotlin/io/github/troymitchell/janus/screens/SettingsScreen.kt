// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.control.ButtonKind
import io.github.troymitchell.janus.glass.control.Card
import io.github.troymitchell.janus.glass.control.ChoiceRow
import io.github.troymitchell.janus.glass.control.Dial
import io.github.troymitchell.janus.glass.control.Field
import io.github.troymitchell.janus.glass.control.GlassSheet
import io.github.troymitchell.janus.glass.control.Group
import io.github.troymitchell.janus.glass.control.LinkRow
import io.github.troymitchell.janus.glass.control.Slider
import io.github.troymitchell.janus.glass.control.SolidButton
import io.github.troymitchell.janus.glass.control.SwitchRow
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.WatchSettings

/** Which question is open in a sheet. */
internal enum class Question { TIMEOUT, LANGUAGE, GOAL, NAME }

/** Seconds one can choose from, besides what the watch has already. */
private val Timeouts = listOf(0, 5, 10, 15, 30, 60)

/** The steps of a day one can aim for here. The protocol allows 100 to 100,000. */
private val Goals = 1_000..40_000
private const val GOAL_STEP = 500

/** The protocol's longest name, in bytes of UTF-8. */
private const val LONGEST_NAME = 31

/**
 * What this watch lets one change, and nothing else. A value moves when the watch has confirmed it;
 * [wish] is what is still on the way.
 */
@Composable
internal fun SettingsScreen(
    settings: WatchSettings?,
    wish: SettingsChange,
    connected: Boolean,
    formats: Formats,
    onChange: (SettingsChange) -> Unit,
) {
    var question by remember { mutableStateOf<Question?>(null) }
    Page(stringResource(R.string.watch_settings)) {
        if (settings == null) {
            Card(Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_none), color = Janus.colors.quiet) }
            return@Page
        }
        if (!connected) {
            Card(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.settings_offline), color = Janus.colors.quiet)
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(Space.large),
            modifier = Modifier.padding(top = Space.small),
        ) {
            ScreenGroup(settings, wish, connected, formats, onChange) { question = it }
            TimeGroup(settings, wish, connected, onChange) { question = it }
            YouGroup(settings, wish, connected, formats) { question = it }
        }
    }
    if (settings != null) Questions(question, settings, formats, onChange) { question = null }
}

@Composable
private fun ScreenGroup(
    settings: WatchSettings,
    wish: SettingsChange,
    connected: Boolean,
    formats: Formats,
    onChange: (SettingsChange) -> Unit,
    onAsk: (Question) -> Unit,
) {
    if (settings.brightness == null && settings.raiseToWake == null && settings.screenTimeout == null) return
    Group(title = stringResource(R.string.settings_screen)) {
        settings.brightness?.let {
            Brightness(it, wish.brightness, connected, formats) { value ->
                onChange(SettingsChange(brightness = value))
            }
        }
        settings.raiseToWake?.let {
            SwitchRow(stringResource(R.string.settings_raise), it, { on ->
                onChange(SettingsChange(raiseToWake = on))
            }, note = stringResource(R.string.settings_raise_note), wish = wish.raiseToWake, enabled = connected)
        }
        settings.screenTimeout?.let {
            LinkRow(
                stringResource(R.string.settings_timeout),
                { onAsk(Question.TIMEOUT) },
                value = timeout(
                    wish.screenTimeout ?: it,
                    formats,
                ),
                waiting = wish.screenTimeout != null,
                enabled = connected,
            )
        }
    }
}

@Composable
private fun TimeGroup(
    settings: WatchSettings,
    wish: SettingsChange,
    connected: Boolean,
    onChange: (SettingsChange) -> Unit,
    onAsk: (Question) -> Unit,
) {
    if (settings.automaticTime == null && settings.hour12 == null && settings.language == null) return
    Group(title = stringResource(R.string.settings_time)) {
        settings.automaticTime?.let {
            SwitchRow(stringResource(R.string.settings_automatic), it, { on ->
                onChange(SettingsChange(automaticTime = on))
            }, note = stringResource(R.string.settings_automatic_note), wish = wish.automaticTime, enabled = connected)
        }
        settings.hour12?.let {
            SwitchRow(stringResource(R.string.settings_24h), !it, { on ->
                onChange(SettingsChange(hour12 = !on))
            }, wish = wish.hour12?.not(), enabled = connected)
        }
        settings.language?.let { code ->
            val shown = wish.language ?: code
            val automatic = wish.automaticLanguage ?: settings.automaticLanguage
            LinkRow(
                stringResource(R.string.settings_language),
                { onAsk(Question.LANGUAGE) },
                value = settings.languages.firstOrNull { it.code == shown }?.name ?: shown,
                note = if (automatic == true) stringResource(R.string.settings_language_phone) else null,
                waiting = wish.language != null || wish.automaticLanguage != null,
                enabled = connected && settings.languages.isNotEmpty(),
            )
        }
    }
}

@Composable
private fun YouGroup(
    settings: WatchSettings,
    wish: SettingsChange,
    connected: Boolean,
    formats: Formats,
    onAsk: (Question) -> Unit,
) {
    if (settings.stepGoal == null && settings.name == null) return
    Group(title = stringResource(R.string.settings_you)) {
        settings.stepGoal?.let {
            LinkRow(stringResource(R.string.settings_goal), {
                onAsk(Question.GOAL)
            }, value = formats.number(wish.stepGoal ?: it), waiting = wish.stepGoal != null, enabled = connected)
        }
        settings.name?.let {
            LinkRow(
                stringResource(R.string.settings_name),
                { onAsk(Question.NAME) },
                value = wish.name ?: it,
                waiting = wish.name != null,
                enabled = connected,
            )
        }
    }
}

@Composable
private fun timeout(seconds: Int, formats: Formats) = if (seconds == 0) {
    stringResource(R.string.settings_timeout_auto)
} else {
    formats.seconds(seconds)
}

@Composable
private fun Brightness(value: Int, wish: Int?, enabled: Boolean, formats: Formats, onChange: (Int) -> Unit) {
    var moving by remember { mutableStateOf<Int?>(null) }
    val name = stringResource(R.string.settings_brightness)
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.margin).padding(top = 14.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), color = if (enabled) Janus.colors.ink else Janus.colors.quiet)
            Text(
                formats.percent(moving ?: wish ?: value),
                color = if (moving != null) Janus.colors.ink else Janus.colors.quiet,
            )
        }
        Slider(value, 5..100, 5, name, formats::percent, onChange, wish = wish, enabled = enabled, onMove = {
            moving = it
        })
    }
}

/** One sheet for each question. The answer goes to the watch, and the sheet away. */
@Composable
private fun Questions(
    question: Question?,
    settings: WatchSettings,
    formats: Formats,
    onChange: (SettingsChange) -> Unit,
    onClose: () -> Unit,
) {
    fun answer(change: SettingsChange?) {
        if (change != null) onChange(change)
        onClose()
    }
    GlassSheet(question == Question.TIMEOUT, stringResource(R.string.settings_timeout), onClose) {
        val now = settings.screenTimeout ?: 0
        Choices {
            (Timeouts + now).distinct().sorted().forEach { seconds ->
                val note = if (seconds == 0) stringResource(R.string.settings_timeout_auto_note) else null
                ChoiceRow(timeout(seconds, formats), seconds == now, {
                    answer(
                        SettingsChange(screenTimeout = seconds).takeIf {
                            seconds !=
                                now
                        },
                    )
                }, note = note)
            }
        }
    }
    GlassSheet(question == Question.LANGUAGE, stringResource(R.string.settings_language), onClose) {
        val automatic = settings.automaticLanguage
        Choices {
            if (automatic != null) {
                ChoiceRow(stringResource(R.string.settings_language_phone), automatic, {
                    answer(SettingsChange(automaticLanguage = true).takeIf { !automatic })
                }, note = stringResource(R.string.settings_language_phone_note))
            }
            settings.languages.forEach {
                val chosen = automatic != true && it.code == settings.language
                ChoiceRow(it.name, chosen, {
                    // The language alone would be the phone's. A watch that knows no difference is told none
                    val byHand = if (automatic != null) false else null
                    answer(SettingsChange(language = it.code, automaticLanguage = byHand).takeIf { !chosen })
                })
            }
        }
    }
    GlassSheet(question == Question.GOAL, stringResource(R.string.settings_goal), onClose) {
        val now = settings.stepGoal ?: Goals.first
        var goal by remember { mutableIntStateOf(now.coerceIn(Goals)) }
        Column(Modifier.padding(horizontal = Space.margin), verticalArrangement = Arrangement.spacedBy(Space.medium)) {
            Dial(
                goal, Goals, GOAL_STEP, stringResource(R.string.settings_goal), formats::number, { goal = it },
                Modifier.padding(top = Space.margin, bottom = Space.card),
                stringResource(R.string.settings_goal_unit), major = 2_000,
            )
            SolidButton(stringResource(R.string.settings_set), {
                answer(
                    SettingsChange(stepGoal = goal).takeIf {
                        goal !=
                            now
                    },
                )
            }, Modifier.fillMaxWidth(), kind = ButtonKind.MAIN)
        }
    }
    GlassSheet(question == Question.NAME, stringResource(R.string.settings_name), onClose) {
        val now = settings.name.orEmpty()
        val text = rememberTextFieldState(now)
        val name = text.text.toString().trim()
        val done = { if (name.isNotEmpty()) answer(SettingsChange(name = name).takeIf { name != now }) }
        Column(Modifier.padding(horizontal = Space.margin), verticalArrangement = Arrangement.spacedBy(Space.medium)) {
            Field(text, stringResource(R.string.settings_name), {
                it.toString().encodeToByteArray().size <= LONGEST_NAME &&
                    it.none(Char::isISOControl)
            }, done)
            Text(
                stringResource(R.string.settings_name_note),
                Modifier.padding(horizontal = Space.hair),
                Janus.type.label,
                Janus.colors.quietOnGlass,
            )
            SolidButton(
                stringResource(R.string.settings_set),
                done,
                Modifier.fillMaxWidth(),
                kind = ButtonKind.MAIN,
                enabled = name.isNotEmpty(),
            )
        }
    }
}

@Composable
private fun Choices(
    content: @Composable () -> Unit,
) = Group(Modifier.padding(horizontal = Space.small), color = Janus.colors.well.copy(alpha = .05f), content = content)
