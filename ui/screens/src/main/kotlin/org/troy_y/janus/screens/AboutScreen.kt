// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import org.troy_y.janus.glass.control.FactRow
import org.troy_y.janus.glass.control.Group
import org.troy_y.janus.glass.control.Text
import org.troy_y.janus.glass.theme.Janus
import org.troy_y.janus.glass.theme.Space
import org.troy_y.janus.model.WatchSnapshot

@Composable
internal fun AboutScreen(
    watch: WatchSnapshot,
    today: LocalDate,
    formats: Formats,
) = Page(stringResource(R.string.watch_about)) {
    val context = LocalContext.current
    val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
    Column(Modifier.padding(top = Space.small), verticalArrangement = Arrangement.spacedBy(Space.large)) {
        Group(title = watch.identity.name) {
            FactRow(stringResource(R.string.about_model), watch.identity.model)
            FactRow(stringResource(R.string.about_firmware), watch.identity.firmware)
            watch.identity.serial?.let { FactRow(stringResource(R.string.about_serial), it) }
            FactRow(
                stringResource(R.string.about_synced),
                watch.syncedAt?.let { formats.moment(it, today) } ?: stringResource(R.string.about_never),
            )
        }
        Group(title = stringResource(R.string.about_app)) {
            if (version != null) FactRow(stringResource(R.string.about_version), version)
            Column(
                Modifier.fillMaxWidth().padding(Space.margin),
                verticalArrangement = Arrangement.spacedBy(Space.small),
            ) {
                Text(stringResource(R.string.about_private))
                Text(stringResource(R.string.about_licence), style = Janus.type.label, color = Janus.colors.quiet)
                Text(stringResource(R.string.about_font), style = Janus.type.label, color = Janus.colors.quiet)
            }
        }
    }
}
