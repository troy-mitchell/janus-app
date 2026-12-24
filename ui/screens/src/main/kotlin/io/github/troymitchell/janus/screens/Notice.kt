// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.control.BarAction
import io.github.troymitchell.janus.glass.control.ButtonKind
import io.github.troymitchell.janus.glass.control.Card
import io.github.troymitchell.janus.glass.control.SolidButton
import io.github.troymitchell.janus.glass.control.Status
import io.github.troymitchell.janus.glass.control.Symbol
import io.github.troymitchell.janus.glass.control.Symbols
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.model.Battery
import io.github.troymitchell.janus.model.Charge
import io.github.troymitchell.janus.model.Problem

/** What a user can do from the places. */
internal class Actions(
    val sync: () -> Unit,
    val connect: (Boolean) -> Unit,
    /** Pair with the known watch again. */
    val pairAgain: () -> Unit,
    val allow: () -> Unit,
    val turnOn: () -> Unit,
    val locate: (Boolean) -> Unit,
    val activity: () -> Unit,
)

/** The card that says why nothing moves, and has the one button that changes it. */
@Composable
internal fun Notice(condition: Condition, actions: Actions, modifier: Modifier = Modifier) {
    val symbol: ImageVector
    val title: String
    val text: String
    var button: Pair<Int, () -> Unit>? = null
    when (condition) {
        Condition.NotAllowed -> {
            symbol = Symbols.Bluetooth
            title = stringResource(R.string.link_not_allowed)
            text = stringResource(R.string.link_not_allowed_text)
            button = R.string.link_allow to actions.allow
        }

        Condition.BluetoothOff -> {
            symbol = Symbols.Bluetooth
            title = stringResource(R.string.link_bluetooth_off)
            text = stringResource(R.string.link_bluetooth_off_text)
            button = R.string.welcome_turn_on to actions.turnOn
        }

        Condition.Off -> {
            symbol = Symbols.Off
            title = stringResource(R.string.link_off_title)
            text = stringResource(R.string.link_off_text)
        }

        is Condition.Blocked -> {
            symbol =
                if (condition.problem == Problem.APP_TOO_OLD || condition.problem == Problem.WATCH_TOO_OLD) {
                    Symbols.Update
                } else {
                    Symbols.Warning
                }
            title = stringResource(condition.problem.words.title)
            text = stringResource(condition.problem.words.text)
            button = when {
                condition.problem == Problem.KEY_REFUSED || condition.problem == Problem.PAIRING_REFUSED ->
                    R.string.action_pair to
                        actions.pairAgain

                condition.problem.canRetry -> R.string.pair_again to { actions.connect(true) }

                else -> null
            }
        }

        else -> return
    }
    Card(modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.card)) {
            Symbol(
                symbol,
                null,
                Modifier.padding(top = 1.dp),
                24.dp,
                if (condition == Condition.Off) Janus.colors.ink else Janus.colors.warning,
            )
            Column(verticalArrangement = Arrangement.spacedBy(Space.hair)) {
                Text(title, style = Janus.type.headline)
                Text(text, color = Janus.colors.quiet)
            }
        }
        button?.let { (label, action) ->
            SolidButton(
                stringResource(label),
                action,
                Modifier.fillMaxWidth().padding(top = Space.medium),
                kind = ButtonKind.MAIN,
            )
        }
    }
}

@Composable
internal fun conditionName(condition: Condition): String = stringResource(
    when (condition) {
        Condition.NotAllowed -> R.string.link_not_allowed
        Condition.BluetoothOff -> R.string.link_bluetooth_off
        Condition.Off -> R.string.link_off
        is Condition.Searching -> R.string.link_searching
        Condition.Connecting -> R.string.link_connecting
        Condition.Connected -> R.string.link_connected
        Condition.Syncing -> R.string.link_syncing
        is Condition.Blocked -> R.string.link_blocked
    },
)

@Composable
internal fun batteryText(battery: Battery, formats: Formats): String = when (battery.charge) {
    Charge.FULL -> stringResource(R.string.watch_full)
    Charge.CHARGING -> stringResource(R.string.watch_charging, formats.percent(battery.percent))
    else -> stringResource(R.string.watch_battery, formats.percent(battery.percent))
}

/** The state in the capsule. The battery only while it is true: an hour later it is not. */
@Composable
internal fun status(condition: Condition, battery: Battery?, formats: Formats): Status {
    val name = conditionName(condition)
    val shown = battery?.takeIf { condition == Condition.Connected }
    return Status(
        text = name,
        spoken = if (shown == null) {
            name
        } else {
            stringResource(R.string.link_battery, name, formats.percent(shown.percent))
        },
        symbol = when (condition) {
            Condition.NotAllowed, Condition.BluetoothOff -> Symbols.Bluetooth
            Condition.Off -> Symbols.Off
            Condition.Syncing -> Symbols.Sync
            is Condition.Blocked -> Symbols.Warning
            else -> Symbols.Watch
        },
        battery = shown?.percent,
        batteryText = shown?.let { formats.percent(it.percent) },
        charging = shown?.charge == Charge.CHARGING,
        alert = condition.needsUser && condition != Condition.Off,
        busy = condition == Condition.Syncing,
    )
}

/** The main action of Today. */
@Composable
internal fun todayAction(condition: Condition, actions: Actions): BarAction? = when (condition) {
    Condition.Off -> BarAction(stringResource(R.string.action_connect), Symbols.Watch) { actions.connect(true) }

    Condition.Connected, is Condition.Searching, Condition.Connecting -> BarAction(
        stringResource(R.string.action_sync),
        Symbols.Sync,
        onClick = actions.sync,
    )

    Condition.Syncing -> BarAction(
        stringResource(R.string.action_sync),
        Symbols.Sync,
        busy = conditionName(condition),
    ) {
    }

    // The card above has the button, with the words it needs
    Condition.NotAllowed, Condition.BluetoothOff, is Condition.Blocked -> null
}
