// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.storage

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import io.github.troymitchell.janus.model.Battery
import io.github.troymitchell.janus.model.Charge
import io.github.troymitchell.janus.model.HeartRate
import io.github.troymitchell.janus.model.KnownWatch
import io.github.troymitchell.janus.model.Today
import io.github.troymitchell.janus.model.WatchId
import io.github.troymitchell.janus.model.WatchIdentity
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KnownWatchStoreTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val file get() = File(folder.root, "watch.preferences_pb")

    private val full = KnownWatch(
        identity = WatchIdentity(WatchId("a"), "Janus", "Model", "1.0", "S-1"),
        keepConnected = false,
        syncedAt = Instant.ofEpochMilli(1_798_094_700_123),
        battery = Battery(57, Charge.CHARGING, externalPower = true),
        today = Today(LocalDate.of(2026, 12, 24), 0, 8000, 12, 34, HeartRate(60, Instant.ofEpochSecond(1_798_094_400))),
    )
    private val bare = KnownWatch(
        identity = WatchIdentity(WatchId("b"), "", "", "", null),
        keepConnected = true,
        syncedAt = null,
        battery = null,
        today = null,
    )

    /** Open the file as a new process would, and let go of it afterwards. */
    private suspend fun <T> TestScope.opened(use: suspend (PreferencesKnownWatchStore) -> T): T {
        val job = Job(coroutineContext.job)
        val store = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = CoroutineScope(coroutineContext + job),
        ) { file }
        return use(PreferencesKnownWatchStore(store)).also { job.cancelAndJoin() }
    }

    @Test
    fun `nothing is known at first`() = runTest { assertNull(opened { it.load() }) }

    @Test
    fun `everything comes back after a restart, and what was not there is still not`() = runTest {
        for (watch in listOf(full, bare, full.copy(today = Today(LocalDate.of(2026, 1, 1))))) {
            opened { it.save(watch) }
            assertEquals(watch, opened { it.load() })
        }
        opened { it.save(null) }
        assertNull(opened { it.load() })
    }

    @Test
    fun `a file that cannot be read is no watch and no crash`() = runTest {
        opened { it.save(full) }
        file.writeBytes(byteArrayOf(-1, 2, 3))
        assertNull(opened { it.load() })
        opened { it.save(bare) }
        assertEquals(bare, opened { it.load() })
    }
}
