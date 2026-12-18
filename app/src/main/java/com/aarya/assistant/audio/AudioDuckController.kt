package com.aarya.assistant.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/**
 * Gently ducks active music (e.g., NepTune) while Aarya speaks through the neckband,
 * then restores full stereo volume immediately after the utterance completes.
 */
class AudioDuckController(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var activeRequest: AudioFocusRequest? = null

    fun requestDuck(onFocusLost: (() -> Unit)? = null): Boolean {
        abandonDuck()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                ) {
                    onFocusLost?.invoke()
                }
            }
            .build()

        val granted = audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (granted) {
            activeRequest = request
        }
        return granted
    }

    fun abandonDuck() {
        activeRequest?.let { req ->
            audioManager.abandonAudioFocusRequest(req)
            activeRequest = null
        }
    }
}
