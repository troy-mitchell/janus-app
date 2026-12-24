// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.control.BarAction
import io.github.troymitchell.janus.glass.control.ConfirmSheet
import io.github.troymitchell.janus.glass.control.FactRow
import io.github.troymitchell.janus.glass.control.Group
import io.github.troymitchell.janus.glass.control.LinkRow
import io.github.troymitchell.janus.glass.control.SwitchRow
import io.github.troymitchell.janus.glass.control.Symbols
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.model.Ability
import io.github.troymitchell.janus.model.WatchSnapshot
import java.time.LocalDate

@Composable
internal fun WatchScreen(
    watch: WatchSnapshot,
    condition: Condition,
    face: WatchFace,
    today: LocalDate,
    formats: Formats,
    actions: Actions,
    onDetail: (Route) -> Unit,
    onNotifications: () -> Unit,
    onLanguage: (() -> Unit)?,
    onUnpair: () -> Unit,
) {
    val connected = condition == Condition.Connected || condition == Condition.Syncing
    var asking by remember { mutableStateOf(false) }
    Page(stringResource(R.string.place_watch), title = null) {
        val tall = (LocalWindowInfo.current.containerDpSize.height * .36f).coerceIn(210.dp, 330.dp)
        val spoken = if (face.steps == null) {
            stringResource(R.string.watch_picture, face.time)
        } else {
            stringResource(R.string.watch_picture_steps, face.time, face.steps)
        }
        WatchFigure(face, spoken, Modifier.align(Alignment.CenterHorizontally).height(tall), awake = connected)
        Column(
            Modifier.fillMaxWidth().padding(bottom = Space.small),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(watch.identity.name, Modifier.semantics { heading() }, Janus.type.title, align = TextAlign.Center)
            val battery = watch.battery
            val state = when {
                watch.locating && connected -> stringResource(R.string.watch_finding)

                connected && battery != null -> conditionName(condition) + stringResource(R.string.state_gap) +
                    batteryText(battery, formats)

                else -> conditionName(condition)
            }
            Text(state, color = Janus.colors.quiet, align = TextAlign.Center)
            if (condition is Condition.Searching) {
                Text(
                    stringResource(R.string.link_searching_note, formats.moment(condition.since, today)),
                    style = Janus.type.label,
                    color = Janus.colors.quiet,
                    align = TextAlign.Center,
                )
            }
        }
        if (condition.needsUser) Notice(condition, actions)
        Column(Modifier.padding(top = Space.small), verticalArrangement = Arrangement.spacedBy(Space.large)) {
            Group(title = stringResource(R.string.watch_group)) {
                if (mayHaveSettings(watch, connected)) {
                    LinkRow(
                        stringResource(R.string.watch_settings),
                        { onDetail(Route.SETTINGS) },
                        note = if (connected) null else stringResource(R.string.watch_settings_away),
                        enabled = connected,
                    )
                }
                LinkRow(stringResource(R.string.watch_about), { onDetail(Route.ABOUT) })
            }
            ThisApp(condition != Condition.Off, actions.connect, onNotifications, onLanguage, onDetail)
            Group {
                LinkRow(stringResource(R.string.watch_unpair), { asking = true })
            }
        }
    }
    ConfirmSheet(
        asking,
        stringResource(R.string.watch_unpair_title, watch.identity.name),
        stringResource(R.string.watch_unpair_text),
        stringResource(R.string.watch_unpair),
        stringResource(R.string.watch_unpair_keep),
        onConfirm = {
            asking = false
            onUnpair()
        },
        onClose = { asking = false },
    )
}

/** What belongs to the app and would be the same with another watch. */
@Composable
private fun ThisApp(
    keep: Boolean,
    onKeep: (Boolean) -> Unit,
    onNotifications: () -> Unit,
    onLanguage: (() -> Unit)?,
    onDetail: (Route) -> Unit,
) = Group(title = stringResource(R.string.this_app)) {
    val context = LocalContext.current
    val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
    SwitchRow(stringResource(R.string.watch_keep), keep, onKeep, note = stringResource(R.string.watch_keep_note))
    LinkRow(stringResource(R.string.this_app_notifications), onNotifications)
    if (onLanguage != null) LinkRow(stringResource(R.string.this_app_language), onLanguage)
    if (version != null) FactRow(stringResource(R.string.this_app_version), version)
    LinkRow(stringResource(R.string.this_app_privacy), { onDetail(Route.PRIVACY) })
    LinkRow(stringResource(R.string.this_app_licences), { onDetail(Route.LICENCES) })
}

/**
 * Whether the settings have their place on the page. After a restart the app does not know what the watch
 * can do until it is connected: only the watch's own word that it has none takes them away.
 */
internal fun mayHaveSettings(watch: WatchSnapshot, connected: Boolean): Boolean =
    watch.settings != null || Ability.SETTINGS in watch.abilities || (!connected && watch.abilities.isEmpty())

/** The main action of this place. Only a connected watch can be asked to make itself heard. */
@Composable
internal fun watchAction(
    watch: WatchSnapshot,
    condition: Condition,
    actions: Actions,
): BarAction? = when {
    condition == Condition.Off -> BarAction(stringResource(R.string.action_connect), Symbols.Watch) {
        actions.connect(true)
    }

    (condition != Condition.Connected && condition != Condition.Syncing) || Ability.LOCATE !in watch.abilities -> null

    watch.locating -> BarAction(stringResource(R.string.action_stop), Symbols.Stop) { actions.locate(false) }

    else -> BarAction(stringResource(R.string.action_find), Symbols.Find) { actions.locate(true) }
}
