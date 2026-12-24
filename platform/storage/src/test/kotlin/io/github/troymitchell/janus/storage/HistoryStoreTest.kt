// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.storage

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import io.github.troymitchell.janus.fakes.InMemoryHistoryStore
import io.github.troymitchell.janus.model.HistoryCursor
import io.github.troymitchell.janus.model.StepBucket
import io.github.troymitchell.janus.model.WatchId
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HistoryStoreTest {
    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        HistoryDatabase::class.java,
    ).build()
    private val store = RoomHistoryStore(database.history())
    private val watch = WatchId("a")
    private val day = LocalDate.of(2026, 12, 24)

    @After
    fun close() = database.close()

    private fun bucket(local: String, steps: Int, offset: ZoneOffset = ZoneOffset.UTC) =
        StepBucket(LocalDateTime.parse(local).toInstant(offset), offset, steps)

    private fun cursor(next: Long = 0, id: Long = 7) = HistoryCursor(id, Instant.ofEpochSecond(next))

    @Test
    fun `an empty store has no first day, and days and hours of 0`() = runTest {
        assertNull(store.cursor(watch))
        assertNull(store.firstDay().first())
        assertEquals(listOf(0, 0), store.days(day, day.plusDays(1)).first().map { it.steps })
        assertEquals((0..23).toList(), store.hours(day).first().map { it.hour })
    }

    @Test
    fun `a bucket belongs to the watch's local day and hour, not to the phone's`() = runTest {
        // The same evening, on a flight from London to Shanghai
        store.put(
            watch,
            listOf(
                bucket("2026-12-24T23:45", 10),
                bucket("2026-12-25T08:15", 200, ZoneOffset.ofHours(8)),
                bucket("2026-12-25T08:30", 5, ZoneOffset.ofHours(8)),
                bucket("2026-12-24T00:00", 1, ZoneOffset.ofHoursMinutes(-3, -30)),
            ),
            cursor(),
        )
        assertEquals(listOf(11, 205), store.days(day, day.plusDays(1)).first().map { it.steps })
        val hours = store.hours(day.plusDays(1)).first()
        assertEquals(205, hours[8].steps)
        assertEquals(205, hours.sumOf { it.steps })
        assertEquals(day, store.firstDay().first())
    }

    @Test
    fun `a bucket received again replaces the one before, and the cursor moves with it`() = runTest {
        store.put(watch, listOf(bucket("2026-12-24T10:00", 10)), cursor(100))
        store.put(watch, listOf(bucket("2026-12-24T10:00", 25)), cursor(200, id = 4_000_000_000))
        assertEquals(25, store.days(day, day).first().single().steps)
        assertEquals(cursor(200, id = 4_000_000_000), store.cursor(watch))
        store.put(watch, emptyList(), cursor(300))
        assertEquals(cursor(300), store.cursor(watch))
    }

    @Test
    fun `a page and its cursor are stored together or not at all`() = runTest {
        store.put(watch, listOf(bucket("2026-12-24T10:00", 10)), cursor(100))
        database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER full BEFORE UPDATE ON cursor BEGIN SELECT RAISE(ABORT, 'the disk is full'); END",
        )
        val failure = runCatching { store.put(watch, listOf(bucket("2026-12-24T11:00", 99)), cursor(200)) }
        assertEquals(true, failure.isFailure)
        assertEquals(10, store.days(day, day).first().single().steps)
        assertEquals(cursor(100), store.cursor(watch))
    }

    @Test
    fun `a cursor that goes back takes along what lies after it, of this watch and this history`() = runTest {
        fun at(time: String) = Instant.parse("2026-12-24T$time:00Z").epochSecond
        val other = WatchId("b")
        val page = listOf(
            bucket("2026-12-24T10:00", 1),
            bucket("2026-12-24T11:00", 20),
            bucket("2026-12-24T12:00", 300),
        )
        store.put(watch, page, cursor(at("12:15")))
        store.put(other, listOf(bucket("2026-12-24T12:00", 4_000)), cursor(at("12:15")))
        // Another history is no clock that went back: the phone keeps what the watch has lost
        store.put(watch, emptyList(), cursor(at("09:00"), id = 8))
        assertEquals(4_321, store.days(day, day).first().single().steps)

        store.put(watch, emptyList(), cursor(at("12:15"), id = 8))
        store.put(watch, listOf(bucket("2026-12-24T11:00", 50_000)), cursor(at("11:00"), id = 8))
        assertEquals(54_001, store.days(day, day).first().single().steps)
        assertEquals(cursor(at("11:00"), id = 8), store.cursor(watch))
    }

    @Test
    fun `two watches have their own cursors and one history`() = runTest {
        val other = WatchId("b")
        store.put(watch, listOf(bucket("2026-12-24T10:00", 10)), cursor(100))
        store.put(other, listOf(bucket("2026-12-24T10:00", 7)), cursor(200))
        assertEquals(17, store.days(day, day).first().single().steps)
        assertEquals(cursor(100), store.cursor(watch))
        assertEquals(cursor(200), store.cursor(other))
    }

    @Test
    fun `a screen hears of new steps, and only of those it shows`() = runTest {
        store.days(day, day).test {
            assertEquals(0, awaitItem().single().steps)
            store.put(watch, listOf(bucket("2026-12-20T10:00", 10)), cursor())
            store.put(watch, listOf(bucket("2026-12-24T10:00", 3)), cursor())
            assertEquals(3, awaitItem().single().steps)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `it answers as the rule in a few lines does`() = runTest {
        val random = Random(1)
        val rule = InMemoryHistoryStore()
        repeat(40) {
            val watch = WatchId("w${random.nextInt(2)}")
            val page = List(random.nextInt(30)) {
                val start = Instant.parse("2026-12-20T00:00:00Z") + Duration.ofMinutes(15L * random.nextInt(900))
                StepBucket(start, ZoneOffset.ofTotalSeconds(60 * random.nextInt(-840, 841)), random.nextInt(2000))
            }.distinctBy(StepBucket::start)
            // Often back, and now and then of another history
            val next = Instant.parse("2026-12-20T00:00:00Z").epochSecond + 900L * random.nextInt(900)
            val cursor = cursor(next, id = random.nextLong(2))
            store.put(watch, page, cursor)
            rule.put(watch, page, cursor)
        }
        val first = LocalDate.of(2026, 12, 18)
        val last = LocalDate.of(2027, 1, 2)
        assertEquals(rule.days(first, last).first(), store.days(first, last).first())
        assertEquals(rule.firstDay().first(), store.firstDay().first())
        generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.forEach {
            assertEquals(rule.hours(it).first(), store.hours(it).first())
        }
    }

    @Test
    fun `a year of a busy wearer is answered quickly enough to scroll`() = runTest {
        val start = Instant.parse("2026-01-01T00:00:00Z")
        val buckets = List(365 * 96) { StepBucket(start + Duration.ofMinutes(15L * it), ZoneOffset.UTC, 1) }
        store.put(watch, buckets, cursor())
        val year = store.days(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)).first()
        assertEquals(365, year.count { it.steps == 96 })
        val plan = database.openHelper.readableDatabase.query(
            "EXPLAIN QUERY PLAN SELECT day, SUM(steps) FROM steps WHERE day BETWEEN 1 AND 2 GROUP BY day",
        )
        plan.use {
            it.moveToFirst()
            assertEquals("SEARCH steps USING INDEX index_steps_day (day>? AND day<?)", it.getString(3))
        }
    }

    @Test
    fun `days in the wrong order are nothing`() = runTest {
        assertEquals(emptyList<Any>(), store.days(day, day.minusDays(1)).first())
    }
}
