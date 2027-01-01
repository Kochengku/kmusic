package com.kmusic.app.player

import android.media.audiofx.LoudnessEnhancer
import android.util.Log

/** Seven decibels, close to twice as loud to the ear. */
private const val GAIN = 700

/**
 * Lifts sound above its recording. Android's enhancer holds the peaks, so loud parts do not crackle.
 * Null where a phone does not offer it; the music then simply keeps its own loudness.
 */
fun louder(audioSession: Int): LoudnessEnhancer? = runCatching { LoudnessEnhancer(audioSession).apply { setTargetGain(GAIN); enabled = true } }
    .onSuccess { Log.i("Kmusic", "Louder by $GAIN mB") }.onFailure { Log.w("Kmusic", "No louder sound here", it) }.getOrNull()
