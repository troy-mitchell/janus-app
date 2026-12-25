// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import io.github.troymitchell.janus.bluetooth.AndroidRadio
import io.github.troymitchell.janus.screens.BluetoothAccess
import io.github.troymitchell.janus.screens.BluetoothAccess.Answer
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel

/** What only an activity can ask the user for. Made with the activity, before it starts. */
internal class BluetoothQuestions(
    private val activity: ComponentActivity,
    private val onAnswered: () -> Unit,
) : BluetoothAccess {
    private val answered = Channel<Unit>(Channel.CONFLATED)
    private val turnedOn = Channel<Boolean>(Channel.CONFLATED)

    private val permissions = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // Also when the activity was made anew behind the dialog, and nobody waits any more
        onAnswered()
        answered.trySend(Unit)
    }
    private val adapter = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        onAnswered()
        turnedOn.trySend(it.resultCode == Activity.RESULT_OK)
    }
    private val notifications = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val allowed get() = AndroidRadio.PERMISSIONS.all { has(it) }
    private val explains get() = AndroidRadio.PERMISSIONS.any(activity::shouldShowRequestPermissionRationale)

    private val memory = activity.getSharedPreferences("questions", Context.MODE_PRIVATE)

    /** Whether the user has said no since they last allowed it. It outlives the process, as with Android. */
    private var refused
        get() = memory.getBoolean(REFUSED, false)
        set(value) = memory.edit { putBoolean(REFUSED, value) }

    override suspend fun allow(): Answer {
        if (allowed) return Answer.ALLOWED.also { refused = false }
        val explained = explains
        val since = SystemClock.elapsedRealtime()
        answered.tryReceive()
        permissions.launch(AndroidRadio.PERMISSIONS.toTypedArray())
        answered.receive()
        val after = (SystemClock.elapsedRealtime() - since).milliseconds
        val no = explained || explains
        return answer(allowed, no, refused, after).also { refused = !allowed && (refused || no) }
    }

    override suspend fun turnOn(): Boolean {
        turnedOn.tryReceive()
        try {
            adapter.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } catch (_: SecurityException) {
            return false
        }
        return turnedOn.receive()
    }

    private val app get() = Uri.fromParts("package", activity.packageName, null)

    override fun openSettings() = activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))

    override fun openNotifications() = open(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName),
    )

    override val openLanguage: (() -> Unit)? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        { open(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, app)) }
    } else {
        null
    }

    /** Android does not promise that every phone has [page]. That of the whole app leads on from there. */
    private fun open(page: Intent) = try {
        activity.startActivity(page)
    } catch (_: ActivityNotFoundException) {
        openSettings()
    }

    /** For the state of the connection and for the way to stop the ringing. Nothing depends on it. */
    fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !has(Manifest.permission.POST_NOTIFICATIONS)) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun has(permission: String) =
        ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED

    internal companion object {
        private const val REFUSED = "refused"

        /** Nobody reads a question and answers it in less. */
        private val READ = 1.seconds

        /**
         * Android does not say whether it has shown the question. After the first no it wants an
         * explanation before the next one ([explained]). If it wants none any more, and the user has said
         * no before ([refused]), it was not shown: they had said no for good. If this app has not seen a no,
         * because it was said in the system's settings, only an answer that came at once tells. A slow phone
         * takes seconds even for that, so the time alone is not enough.
         */
        fun answer(allowed: Boolean, explained: Boolean, refused: Boolean, after: Duration) = when {
            allowed -> Answer.ALLOWED
            !explained && (refused || after < READ) -> Answer.NOT_ASKED
            else -> Answer.DENIED
        }
    }
}
