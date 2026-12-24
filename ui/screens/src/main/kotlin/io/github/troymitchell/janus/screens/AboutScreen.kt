// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.troymitchell.janus.glass.control.FactRow
import io.github.troymitchell.janus.glass.control.Group
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.model.WatchSnapshot
import java.time.LocalDate

/** What the watch says of itself. */
@Composable
internal fun AboutScreen(
    watch: WatchSnapshot,
    today: LocalDate,
    formats: Formats,
) = Page(stringResource(R.string.watch_about)) {
    Group(Modifier.padding(top = Space.small), title = watch.identity.name) {
        FactRow(stringResource(R.string.about_model), watch.identity.model)
        FactRow(stringResource(R.string.about_firmware), watch.identity.firmware)
        watch.identity.serial?.let { FactRow(stringResource(R.string.about_serial), it) }
        FactRow(
            stringResource(R.string.about_synced),
            watch.syncedAt?.let { formats.moment(it, today) } ?: stringResource(R.string.about_never),
        )
    }
}

/** What the app keeps, where, and how it goes. */
@Composable
internal fun PrivacyScreen() = Page(stringResource(R.string.this_app_privacy)) {
    Group(Modifier.padding(top = Space.small)) {
        Passage(R.string.privacy_here, R.string.privacy_here_text)
        Passage(R.string.privacy_kept, R.string.privacy_kept_text)
        Passage(R.string.privacy_gone, R.string.privacy_gone_text)
    }
}

/** The app, and what of others is in it. */
@Composable
internal fun LicencesScreen() = Page(stringResource(R.string.this_app_licences)) {
    Group(Modifier.padding(top = Space.small)) {
        Passage(R.string.licence_janus, R.string.licence_janus_text)
        Passage(R.string.licence_font, R.string.licence_font_text)
        Passage(R.string.licence_libraries, R.string.licence_libraries_text)
    }
}

@Composable
private fun Passage(@StringRes title: Int, @StringRes text: Int) = Column(
    Modifier.fillMaxWidth().padding(Space.margin),
    verticalArrangement = Arrangement.spacedBy(Space.hair),
) {
    Text(stringResource(title), Modifier.semantics { heading() }, Janus.type.headline)
    Text(stringResource(text), color = Janus.colors.quiet)
}
