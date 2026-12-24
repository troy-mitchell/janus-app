// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** The alarm tone and the vibration of this phone. Both go through the user's settings for alarms. */
internal class AndroidAlarm(private val context: Context) : Alarm {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val vibrator: Vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val asAlarm: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(asAlarm)
        .setOnAudioFocusChangeListener { }
        .build()
    private var tone: Ringtone? = null

    override fun start() {
        vibrate()
        // Music pauses. Refused during a call: whoever speaks into the phone has found it
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        tone = tone().also {
            it?.audioAttributes = asAlarm
            it?.isLooping = true
            it?.play()
        }
    }

    override fun stop() {
        vibrator.cancel()
        tone?.stop()
        tone = null
        audio.abandonAudioFocusRequest(focus)
    }

    /** The user's own alarm tone. If there is none, the one for calls. */
    private fun tone(): Ringtone? = sequenceOf(RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE)
        .mapNotNull { RingtoneManager.getActualDefaultRingtoneUri(context, it) }
        .firstNotNullOfOrNull { RingtoneManager.getRingtone(context, it) }

    private fun vibrate() {
        val pulse = VibrationEffect.createWaveform(longArrayOf(0, 400, 600), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(pulse, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            // The only way there to say what it is for
            @Suppress("DEPRECATION")
            vibrator.vibrate(pulse, asAlarm)
        }
    }
}
