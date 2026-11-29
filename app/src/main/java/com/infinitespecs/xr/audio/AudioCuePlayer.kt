package com.infinitespecs.xr.audio

import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log

/**
 * Plays a short tone for each [AgentCue]. Tones are brief and well below full
 * volume so the wearer keeps hearing their surroundings.
 */
class AudioCuePlayer {

    private val toneGenerator: ToneGenerator? = try {
        ToneGenerator(AudioManager.STREAM_NOTIFICATION, CUE_VOLUME)
    } catch (e: RuntimeException) {
        Log.w(TAG, "Audio cues unavailable", e)
        null
    }

    fun play(cue: AgentCue) {
        val tone = when (cue) {
            AgentCue.NEEDS_INPUT -> ToneGenerator.TONE_PROP_BEEP2
            AgentCue.FINISHED -> ToneGenerator.TONE_PROP_ACK
            AgentCue.ERROR -> ToneGenerator.TONE_PROP_NACK
        }
        toneGenerator?.startTone(tone, CUE_DURATION_MS)
    }

    fun release() {
        toneGenerator?.release()
    }

    private companion object {
        const val TAG = "AudioCuePlayer"

        /** Out of [ToneGenerator.MAX_VOLUME] (100). */
        const val CUE_VOLUME = 50
        const val CUE_DURATION_MS = 250
    }
}
