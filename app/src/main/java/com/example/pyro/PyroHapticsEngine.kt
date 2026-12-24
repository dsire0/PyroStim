package com.example.pyro

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Physics-coupled tactile haptics engine deriving vibration amplitude, duration, and multi-stage
 * envelopes directly from each shell's AcousticSignature (breakEnergy, shellMass, kineticLayer, and
 * isSalute)—so tiny bursts deliver a feather-light tap while massive shells deliver a deep boom.
 */
class PyroHapticsEngine(context: Context) {
  private val vibrator: Vibrator? =
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
      } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
      }
    } catch (_: Throwable) {
      null
    }

  private val hasVibrator: Boolean =
    try {
      vibrator?.hasVibrator() == true
    } catch (_: Throwable) {
      false
    }

  private val hasAmplitudeControl: Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
      try {
        vibrator?.hasAmplitudeControl() == true
      } catch (_: Throwable) {
        false
      }

  private var lastMainBurstMs: Long = 0L
  private var lastMicroPopMs: Long = 0L

  fun triggerExplosion(sig: AcousticSignature, isRapidBarrage: Boolean) {
    val vib = vibrator ?: return
    if (!hasVibrator) return

    val now = SystemClock.uptimeMillis()
    val minGapMs =
      when {
        sig.isSalute -> 28L
        isRapidBarrage -> 68L
        else -> 36L
      }
    if (now - lastMainBurstMs < minGapMs) return
    lastMainBurstMs = now

    val e = sig.breakEnergy.coerceIn(0.05f, 1.0f)
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect =
          if (isRapidBarrage && !sig.isSalute) {
            // Crisp rhythmic pulse continuously scaled by actual breakEnergy
            val durationMs = (9L + (e * 13f).toLong()).coerceIn(9L, 22L)
            val amp =
              if (hasAmplitudeControl) (55 + (e * 145f).toInt()).coerceIn(50, 210)
              else VibrationEffect.DEFAULT_AMPLITUDE
            VibrationEffect.createOneShot(durationMs, amp)
          } else {
            buildEnergyWaveform(sig)
          }
        vib.vibrate(effect)
      } else {
        val legacyMs =
          when {
            sig.isSalute -> 52L
            else -> (10L + (e * 28f).toLong()).coerceIn(10L, 38L)
          }
        @Suppress("DEPRECATION")
        vib.vibrate(legacyMs)
      }
    } catch (_: Throwable) {
      // Ignore hardware vibration errors
    }
  }

  fun triggerSubShellPop(subMass: Float) {
    val vib = vibrator ?: return
    if (!hasVibrator) return
    val now = SystemClock.uptimeMillis()
    if (now - lastMainBurstMs < 55L || now - lastMicroPopMs < 68L) return
    lastMicroPopMs = now

    val m = subMass.coerceIn(0.1f, 1.0f)
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val ms = (8L + (m * 8f).toLong()).coerceIn(8L, 16L)
        val amp =
          if (hasAmplitudeControl) (52 + (m * 80f).toInt()).coerceIn(50, 140)
          else VibrationEffect.DEFAULT_AMPLITUDE
        vib.vibrate(VibrationEffect.createOneShot(ms, amp))
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(11L)
      }
    } catch (_: Throwable) {}
  }

  fun triggerMicroPop() {
    val vib = vibrator ?: return
    if (!hasVibrator) return
    val now = SystemClock.uptimeMillis()
    if (now - lastMainBurstMs < 82L || now - lastMicroPopMs < 90L) return
    lastMicroPopMs = now

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val amp = if (hasAmplitudeControl) 52 else VibrationEffect.DEFAULT_AMPLITUDE
        vib.vibrate(VibrationEffect.createOneShot(8L, amp))
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(8L)
      }
    } catch (_: Throwable) {}
  }

  /** Subtle era-tuned tactile rumble wave as an American aircraft formation sweeps across the sky. */
  fun triggerFlybyRumble(era: AircraftEra, formationSize: Int) {
    val vib = vibrator ?: return
    if (!hasVibrator) return
    val boost = (1.0f + (formationSize - 1) * 0.15f).coerceAtMost(1.30f)

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect =
          if (!hasAmplitudeControl) {
            VibrationEffect.createOneShot(36L, VibrationEffect.DEFAULT_AMPLITUDE)
          } else {
            when (era) {
              AircraftEra.WWI_BIPLANE ->
                VibrationEffect.createWaveform(
                  longArrayOf(0L, 14L, 38L, 16L, 38L, 14L),
                  intArrayOf(
                    0,
                    (62 * boost).toInt().coerceIn(50, 120),
                    0,
                    (82 * boost).toInt().coerceIn(60, 145),
                    0,
                    (58 * boost).toInt().coerceIn(45, 110),
                  ),
                  -1,
                )
              AircraftEra.WWII_PISTON ->
                VibrationEffect.createWaveform(
                  longArrayOf(0L, 26L, 18L, 34L, 20L, 22L),
                  intArrayOf(
                    0,
                    (82 * boost).toInt().coerceIn(65, 150),
                    0,
                    (118 * boost).toInt().coerceIn(85, 185),
                    0,
                    (68 * boost).toInt().coerceIn(50, 125),
                  ),
                  -1,
                )
              AircraftEra.COLD_WAR_JET,
              AircraftEra.MODERN_STEALTH ->
                VibrationEffect.createWaveform(
                  longArrayOf(0L, 24L, 12L, 42L, 14L, 28L),
                  intArrayOf(
                    0,
                    (88 * boost).toInt().coerceIn(70, 165),
                    0,
                    (152 * boost).toInt().coerceIn(105, 225),
                    0,
                    (74 * boost).toInt().coerceIn(55, 140),
                  ),
                  -1,
                )
            }
          }
        vib.vibrate(effect)
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(34L)
      }
    } catch (_: Throwable) {}
  }

  fun cancel() {
    runCatching { vibrator?.cancel() }
  }

  private fun buildEnergyWaveform(sig: AcousticSignature): VibrationEffect {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
      throw IllegalStateException("Requires API 26+")
    }
    val e = sig.breakEnergy.coerceIn(0.05f, 1.0f)

    if (!hasAmplitudeControl) {
      val ms = if (sig.isSalute) 48L else (10L + (e * 26f).toLong()).coerceIn(10L, 36L)
      return VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
    }

    if (sig.isSalute) {
      // Maximum-impact 3-stage shockwave + thunder roll
      return VibrationEffect.createWaveform(
        longArrayOf(0L, 34L, 12L, 28L, 14L, 18L),
        intArrayOf(0, 255, 0, 165, 0, 85),
        -1,
      )
    }

    // Kinetic flutter signatures for Bees/Spinners and Fish
    if (sig.kineticLayer == KineticAcousticLayer.HUMMER_SPIN) {
      val amp = (72 + (sig.shellMass * 68f).toInt()).coerceIn(65, 150)
      return VibrationEffect.createWaveform(
        longArrayOf(0L, 9L, 12L, 9L, 12L, 9L),
        intArrayOf(0, amp, 0, (amp * 0.85f).toInt(), 0, (amp * 0.68f).toInt()),
        -1,
      )
    }
    if (sig.kineticLayer == KineticAcousticLayer.WHISTLE_SWARM) {
      val amp = (78 + (sig.shellMass * 72f).toInt()).coerceIn(70, 160)
      return VibrationEffect.createWaveform(
        longArrayOf(0L, 10L, 15L, 11L),
        intArrayOf(0, amp, 0, (amp * 0.72f).toInt()),
        -1,
      )
    }

    // Continuous physical break energy curve:
    // Tiny/soft shells (< 0.34): crisp single feather-tap with no rumble tail
    if (e < 0.34f) {
      val ms = (9L + (e * 18f).toLong()).coerceIn(9L, 15L)
      val amp = (52 + (e * 175f).toInt()).coerceIn(50, 118)
      return VibrationEffect.createOneShot(ms, amp)
    }

    // Medium to Massive shells (>= 0.34): sharp initial break + proportional rumble tail
    val punchMs = (14L + (e * 16f).toLong()).coerceIn(14L, 30L)
    val tailMs = (10L + (e * 14f).toLong()).coerceIn(10L, 24L)
    val punchAmp = (105 + (e * 148f).toInt()).coerceIn(110, 253)
    val tailAmp = (38 + (e * 82f).toInt()).coerceIn(38, 125)
    return VibrationEffect.createWaveform(
      longArrayOf(0L, punchMs, 10L, tailMs),
      intArrayOf(0, punchAmp, 0, tailAmp),
      -1,
    )
  }
}
