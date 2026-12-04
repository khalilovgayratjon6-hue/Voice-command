package com.voicecommand.app.core

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Distinct tactile cues so the state is recognisable without looking at the screen. */
class Haptics(context: Context) {

    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }

    fun wake() = play(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))

    fun captured() = play(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))

    fun error() = play(VibrationEffect.createWaveform(longArrayOf(0, 40, 80, 40), -1))

    private fun play(effect: VibrationEffect) {
        vibrator?.takeIf { it.hasVibrator() }?.vibrate(effect)
    }
}
