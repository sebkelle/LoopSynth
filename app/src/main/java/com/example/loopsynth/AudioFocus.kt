package com.example.loopsynth

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/**
 * Hält andere Musik-Apps während der Wiedergabe an und meldet Unterbrechungen wie Anrufe.
 *
 * @param onLoss Wiedergabe anhalten; true, wenn die Unterbrechung nur vorübergehend ist.
 * @param onGain Eine vorübergehende Unterbrechung ist vorbei.
 */
class AudioFocus(context: Context, onLoss: (temporary: Boolean) -> Unit, onGain: () -> Unit) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .setOnAudioFocusChangeListener { change ->
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> onLoss(false)
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> onLoss(true)
                AudioManager.AUDIOFOCUS_GAIN -> onGain()
                // Bei LOSS_TRANSIENT_CAN_DUCK senkt Android die Lautstärke selbst ab
            }
        }
        .build()

    /** false, wenn gerade nichts abgespielt werden darf, etwa während eines Anrufs. */
    fun request(): Boolean = audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

    fun abandon() {
        audioManager.abandonAudioFocusRequest(request)
    }
}
