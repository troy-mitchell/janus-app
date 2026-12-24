// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus.storage

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import org.troy_y.janus.model.HistoryStore
import org.troy_y.janus.model.KnownWatchStore

/** What outlives the process. One object per process: neither store may be opened twice. */
class Storage(context: Context) {
    val history: HistoryStore = RoomHistoryStore(
        // Without a migration this fails. Nothing here ever drops a history to go on
        Room.databaseBuilder(context, HistoryDatabase::class.java, HistoryDatabase.NAME).build().history(),
    )

    val known: KnownWatchStore = PreferencesKnownWatchStore(
        PreferenceDataStoreFactory.create(
            // To pair again is a small price. The history is in the other file
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            produceFile = { context.preferencesDataStoreFile("watch") },
        ),
    )
}
