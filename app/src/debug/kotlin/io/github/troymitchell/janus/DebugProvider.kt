// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.WatchId
import io.github.troymitchell.janus.model.WatchSnapshot
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * The watch center for a script on the other end of adb:
 * `content call --uri content://io.github.troymitchell.janus.debug --method state`, where the authority is the
 * id of the debug build. A call begins the work and returns at once. What came of it is in the next answer to
 * `state`.
 */
internal class DebugProvider : ContentProvider() {
    private val graph get() = requireNotNull(context).janus.graph
    private val scope: CoroutineScope get() = requireNotNull(context).janus.scope

    private var looking: Job? = null
    private var pairing: Job? = null

    @Volatile
    private var found: List<FoundWatch> = emptyList()

    @Volatile
    private var step: PairingStep? = null

    @Volatile
    private var outcome: String? = null

    @Volatile
    private var days: JSONArray? = null

    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val center = graph.center
        when (method) {
            "state" -> Unit

            "look" -> {
                looking?.cancel()
                found = emptyList()
                looking = if (arg == "off") null else scope.launch { center.nearby().collect { found = it } }
            }

            "pair" -> {
                pairing?.cancel()
                step = null
                pairing = scope.launch { center.pair(WatchId(requireNotNull(arg))).collect { step = it } }
            }

            "give-up" -> pairing?.cancel()

            "sync" -> tell { center.sync() }

            "locate" -> tell { center.locate(arg != "off") }

            "brightness" -> tell { center.change(SettingsChange(brightness = requireNotNull(arg).toInt())) }

            "automatic-time" -> tell { center.change(SettingsChange(automaticTime = arg != "off")) }

            // As the sheet does: "phone" for the phone's, or the code of the one that the user wants
            "language" -> tell {
                val chosen = requireNotNull(arg)
                center.change(
                    if (chosen == "phone") {
                        SettingsChange(automaticLanguage = true)
                    } else {
                        SettingsChange(language = chosen, automaticLanguage = false)
                    },
                )
            }

            "keep" -> center.keepConnected(arg != "off")

            "forget" -> tell { center.forget() }

            "stop-ringing" -> center.stopRinging()

            "history" -> scope.launch { days = read() }

            else -> throw IllegalArgumentException("no method $method")
        }
        return Bundle().apply { putString("json", state().toString()) }
    }

    private fun tell(work: suspend () -> Outcome) {
        outcome = null
        scope.launch {
            outcome = when (val it = work()) {
                is Outcome.Failed -> it.problem.name
                Outcome.Done -> "DONE"
            }
        }
    }

    private suspend fun read() = JSONArray().apply {
        val today = LocalDate.now()
        graph.history.days(today.minusDays(400), today.plusDays(1)).first().forEach {
            put(JSONObject().put("day", it.day.toString()).put("steps", it.steps))
        }
    }

    private fun state() = JSONObject()
        .put("radio", graph.center.radio.value.name)
        .put("watch", graph.center.watch.value?.let(::json))
        .put("ringing", graph.center.ringUntil.value != null)
        .put("pairing", step?.let { (it as? PairingStep.Failed)?.problem?.name ?: it.title })
        .put("outcome", outcome)
        .put("days", days)
        .put(
            "nearby",
            JSONArray().apply {
                found.forEach { put(JSONObject().put("id", it.id.value).put("name", it.name).put("paired", it.paired)) }
            },
        )

    /** simpleName is another one in an optimised build. */
    private val Any.title get() = javaClass.name.substringAfterLast('$')

    private fun json(watch: WatchSnapshot) = JSONObject()
        .put("id", watch.identity.id.value)
        .put("name", watch.identity.name)
        .put("link", watch.link.title)
        .put("problem", (watch.link as? LinkState.Blocked)?.reason?.name)
        .put("battery", watch.battery?.percent)
        .put("steps", watch.today?.steps)
        .put("brightness", watch.settings?.brightness)
        .put("automaticTime", watch.settings?.automaticTime)
        .put("language", watch.settings?.language)
        .put("automaticLanguage", watch.settings?.automaticLanguage)
        .put("locating", watch.locating)
        .put("synced", watch.syncedAt?.toString())
        .put("sync", watch.sync.title)

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
