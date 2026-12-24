// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.app.Activity
import android.content.IntentSender
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.github.troymitchell.janus.bluetooth.SystemDialogs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

/** Shows the system's dialogs over the activity that is open. Belongs to the process. */
internal class ActivityDialogs : SystemDialogs {
    private val answers = Channel<Boolean>(Channel.CONFLATED)
    private var launcher: ActivityResultLauncher<IntentSenderRequest>? = null

    /** Before the activity starts. A turned phone brings a new one, which gets the old one's answer. */
    fun attach(activity: ComponentActivity) {
        val mine = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            answers.trySend(it.resultCode == Activity.RESULT_OK)
        }
        launcher = mine
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (launcher === mine) launcher = null
                // Closed by its user, and the dialog with it
                if (!activity.isChangingConfigurations) answers.trySend(false)
            }
        })
    }

    override suspend fun show(dialog: IntentSender): Boolean = withContext(Dispatchers.Main) {
        val open = launcher ?: return@withContext false
        answers.tryReceive()
        open.launch(IntentSenderRequest.Builder(dialog).build())
        answers.receive()
    }
}
