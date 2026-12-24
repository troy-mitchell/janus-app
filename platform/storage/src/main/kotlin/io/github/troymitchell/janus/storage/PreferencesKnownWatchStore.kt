// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.troymitchell.janus.model.Battery
import io.github.troymitchell.janus.model.Charge
import io.github.troymitchell.janus.model.HeartRate
import io.github.troymitchell.janus.model.KnownWatch
import io.github.troymitchell.janus.model.KnownWatchStore
import io.github.troymitchell.janus.model.Today
import io.github.troymitchell.janus.model.WatchId
import io.github.troymitchell.janus.model.WatchIdentity
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.first

/** The known watch and what it said last, one preference for each value. An absent one is null. */
internal class PreferencesKnownWatchStore(
    private val store: DataStore<Preferences>,
) : KnownWatchStore {
    override suspend fun load(): KnownWatch? = store.data.first().toKnownWatch()

    override suspend fun save(watch: KnownWatch?) {
        store.edit { preferences ->
            preferences.clear()
            if (watch != null) preferences.write(watch)
        }
    }
}

private object Keys {
    val id = stringPreferencesKey("watch.id")
    val name = stringPreferencesKey("watch.name")
    val model = stringPreferencesKey("watch.model")
    val firmware = stringPreferencesKey("watch.firmware")
    val serial = stringPreferencesKey("watch.serial")
    val keepConnected = booleanPreferencesKey("keep_connected")
    val syncedAt = longPreferencesKey("synced_at")
    val batteryPercent = intPreferencesKey("battery.percent")
    val batteryCharge = stringPreferencesKey("battery.charge")
    val batteryPower = booleanPreferencesKey("battery.external_power")
    val day = longPreferencesKey("today.day")
    val steps = intPreferencesKey("today.steps")
    val stepGoal = intPreferencesKey("today.step_goal")
    val distance = intPreferencesKey("today.distance_m")
    val active = intPreferencesKey("today.active_kcal")
    val heart = intPreferencesKey("today.heart_bpm")
    val heartAt = longPreferencesKey("today.heart_at")
}

private fun Preferences.toKnownWatch(): KnownWatch? {
    val id = this[Keys.id] ?: return null
    val identity = WatchIdentity(
        id = WatchId(id),
        name = this[Keys.name].orEmpty(),
        model = this[Keys.model].orEmpty(),
        firmware = this[Keys.firmware].orEmpty(),
        serial = this[Keys.serial],
    )
    val battery = this[Keys.batteryPercent]?.let { percent ->
        val charge = Charge.entries.firstOrNull { it.name == this[Keys.batteryCharge] }
        Battery(percent, charge ?: Charge.UNKNOWN, this[Keys.batteryPower])
    }
    val heart = this[Keys.heart]?.let { bpm ->
        this[Keys.heartAt]?.let { HeartRate(bpm, Instant.ofEpochSecond(it)) }
    }
    val today = this[Keys.day]?.let {
        Today(
            day = LocalDate.ofEpochDay(it),
            steps = this[Keys.steps],
            stepGoal = this[Keys.stepGoal],
            distanceMeters = this[Keys.distance],
            activeKcal = this[Keys.active],
            heart = heart,
        )
    }
    return KnownWatch(
        identity = identity,
        keepConnected = this[Keys.keepConnected] ?: true,
        syncedAt = this[Keys.syncedAt]?.let(Instant::ofEpochMilli),
        battery = battery,
        today = today,
    )
}

private fun MutablePreferences.write(watch: KnownWatch) {
    fun <T : Any> put(key: Preferences.Key<T>, value: T?) {
        if (value != null) this[key] = value
    }
    with(watch.identity) {
        put(Keys.id, id.value)
        put(Keys.name, name)
        put(Keys.model, model)
        put(Keys.firmware, firmware)
        put(Keys.serial, serial)
    }
    put(Keys.keepConnected, watch.keepConnected)
    put(Keys.syncedAt, watch.syncedAt?.toEpochMilli())
    put(Keys.batteryPercent, watch.battery?.percent)
    put(Keys.batteryCharge, watch.battery?.charge?.name)
    put(Keys.batteryPower, watch.battery?.externalPower)
    put(Keys.day, watch.today?.day?.toEpochDay())
    put(Keys.steps, watch.today?.steps)
    put(Keys.stepGoal, watch.today?.stepGoal)
    put(Keys.distance, watch.today?.distanceMeters)
    put(Keys.active, watch.today?.activeKcal)
    put(Keys.heart, watch.today?.heart?.bpm)
    put(Keys.heartAt, watch.today?.heart?.at?.epochSecond)
}
