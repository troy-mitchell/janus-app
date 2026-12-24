// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus.screens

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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.troy_y.janus.glass.control.BarAction
import org.troy_y.janus.glass.control.ConfirmSheet
import org.troy_y.janus.glass.control.Group
import org.troy_y.janus.glass.control.LinkRow
import org.troy_y.janus.glass.control.SwitchRow
import org.troy_y.janus.glass.control.Symbols
import org.troy_y.janus.glass.control.Text
import org.troy_y.janus.glass.theme.Janus
import org.troy_y.janus.glass.theme.Space
import org.troy_y.janus.model.Ability
import org.troy_y.janus.model.WatchSnapshot

@Composable
internal fun WatchScreen(
    watch: WatchSnapshot,
    condition: Condition,
    face: WatchFace,
    locating: Boolean,
    today: LocalDate,
    formats: Formats,
    actions: Actions,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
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
                locating && connected -> stringResource(R.string.watch_finding)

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
        Group {
            SwitchRow(
                stringResource(R.string.watch_keep),
                condition != Condition.Off,
                actions.connect,
                note = stringResource(R.string.watch_keep_note),
            )
            if (watch.settings != null || Ability.SETTINGS in watch.abilities) {
                LinkRow(stringResource(R.string.watch_settings), onSettings)
            }
            LinkRow(stringResource(R.string.watch_about), onAbout)
        }
        Group(Modifier.padding(top = Space.margin)) {
            LinkRow(stringResource(R.string.watch_unpair), { asking = true })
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

/** The main action of this place. Only a connected watch can be asked to make itself heard. */
@Composable
internal fun watchAction(
    watch: WatchSnapshot,
    condition: Condition,
    locating: Boolean,
    actions: Actions,
): BarAction? = when {
    condition == Condition.Off -> BarAction(stringResource(R.string.action_connect), Symbols.Watch) {
        actions.connect(true)
    }

    (condition != Condition.Connected && condition != Condition.Syncing) || Ability.LOCATE !in watch.abilities -> null

    locating -> BarAction(stringResource(R.string.action_stop), Symbols.Stop) { actions.locate(false) }

    else -> BarAction(stringResource(R.string.action_find), Symbols.Find) { actions.locate(true) }
}
