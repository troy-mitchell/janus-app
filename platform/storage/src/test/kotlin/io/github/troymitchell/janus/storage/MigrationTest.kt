// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.storage

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A history is kept for years, so every version ever released has to open in the current one. The
 * exported schemas in schemas/ are those versions. With a new one: export it, write the migration, and
 * nothing here changes.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        HistoryDatabase::class.java,
    )

    @Test
    fun `a database of every version opens and keeps its steps`() {
        for (version in 1..HistoryDatabase.VERSION) {
            val name = "from-$version.db"
            helper.createDatabase(name, version).use {
                it.execSQL(
                    "INSERT INTO steps (watch, start, `offset`, steps, day, hour) " +
                        "VALUES ('a', 1798081200, 0, 42, 20811, 3)",
                )
                it.execSQL("INSERT INTO cursor (watch, history, next) VALUES ('a', 7, 1798082100)")
            }
            helper.runMigrationsAndValidate(name, HistoryDatabase.VERSION, true).use { database ->
                database.query("SELECT steps FROM steps JOIN cursor USING (watch) WHERE next = 1798082100").use {
                    assertEquals(true, it.moveToFirst())
                    assertEquals(42, it.getInt(0))
                }
            }
        }
    }
}
