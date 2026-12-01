package com.example.eta.ui.theme

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Stable

/**
 * What the phone does under the finger, in four words.
 *
 * Strength follows importance, and the frequent is the quiet: a [tick] is for the
 * small, repeated gestures (a stepper, a picker), [confirm] for a task ticked off,
 * [reject] for an action that was refused, [celebrate] for the rare moment — a
 * day settled, a reward earned. Nothing here vibrates on its own; every call
 * answers something the user did.
 *
 * [tick], [confirm] and [reject] go through the view's haptic feedback and so
 * obey the phone's own "touch feedback" setting. [celebrate] is a real vibration
 * pattern and obeys only [enabled] (the switch in the settings), which silences
 * all four.
 */
@Stable
class EtaHaptics(
    private val view: View,
    private val enabled: Boolean,
) {
    fun tick() = perform(
        if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK
        else HapticFeedbackConstants.CLOCK_TICK,
    )

    fun confirm() = perform(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.VIRTUAL_KEY,
    )

    fun reject() = perform(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT
        else HapticFeedbackConstants.LONG_PRESS,
    )

    /**
     * Two rising pulses and a long fade: a small fanfare. Below API 26 there is no
     * amplitude control, so it falls back to [confirm].
     */
    fun celebrate() {
        if (!enabled) return
        val vibrator = vibratorOf(view.context)
        if (Build.VERSION.SDK_INT < 26 || vibrator == null || !vibrator.hasAmplitudeControl()) {
            confirm()
            return
        }
        val timings = longArrayOf(0, 28, 60, 40, 50, 120)
        val amplitudes = intArrayOf(0, 110, 0, 180, 0, 90)
        vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    private fun perform(constant: Int) {
        if (enabled) view.performHapticFeedback(constant)
    }

    private fun vibratorOf(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
}
