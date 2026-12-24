// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.storage

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** A quarter of an hour of one watch. */
@Entity(tableName = "steps", primaryKeys = ["watch", "start"], indices = [Index("day")])
internal data class StepRow(
    val watch: String,
    /** Unix time in seconds. */
    val start: Long,
    /** The watch's local time less UTC then, in seconds. */
    val offset: Int,
    val steps: Int,
    /**
     * The watch's local day, counted from 1970, and the hour of it. They follow from [start] and
     * [offset] and are here because everything asked for is by them.
     */
    val day: Long,
    val hour: Int,
)

/** Up to where the copy of a watch's history is complete. */
@Entity(tableName = "cursor")
internal data class CursorRow(
    @PrimaryKey val watch: String,
    val history: Long,
    /** Unix time in seconds. */
    val next: Long,
)

internal data class StepsOfDay(val day: Long, val steps: Int)

internal data class StepsOfHour(val hour: Int, val steps: Int)

@Dao
internal interface HistoryDao {
    @Upsert
    suspend fun putSteps(rows: List<StepRow>)

    @Upsert
    suspend fun putCursor(cursor: CursorRow)

    @Query("DELETE FROM steps WHERE watch = :watch AND start >= :from")
    suspend fun dropSteps(watch: String, from: Long)

    /** All of it or nothing: a crash in between would lose a page for good. */
    @Transaction
    suspend fun put(rows: List<StepRow>, cursor: CursorRow) {
        val before = cursor(cursor.watch)
        if (before != null && before.history == cursor.history && cursor.next < before.next) {
            dropSteps(cursor.watch, cursor.next)
        }
        putSteps(rows)
        putCursor(cursor)
    }

    @Query("SELECT * FROM cursor WHERE watch = :watch")
    suspend fun cursor(watch: String): CursorRow?

    @Query("SELECT day, SUM(steps) AS steps FROM steps WHERE day BETWEEN :first AND :last GROUP BY day")
    fun days(first: Long, last: Long): Flow<List<StepsOfDay>>

    @Query("SELECT hour, SUM(steps) AS steps FROM steps WHERE day = :day GROUP BY hour")
    fun hours(day: Long): Flow<List<StepsOfHour>>

    @Query("SELECT MIN(day) FROM steps")
    fun firstDay(): Flow<Long?>
}

@Database(entities = [StepRow::class, CursorRow::class], version = HistoryDatabase.VERSION)
internal abstract class HistoryDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao

    companion object {
        const val VERSION = 1
        const val NAME = "history.db"
    }
}
