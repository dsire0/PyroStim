package com.example.pyro

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * 3D physics-coupled tactile haptics engine synchronized to speed-of-sound propagation delay.
 *
 * - Foreground bursts hit swiftly and sharply; deep distant sky bursts arrive after the exact
 *   same millisecond speed-of-sound delay as the 3D binaural audio boom with a rounder rumble.
 * - Includes dedicated tactile signatures for flick-up mortar launches, two-finger Grand Finale
 *   crescendo beats, and live overhead aircraft Doppler passes.
 */
class PyroHapticsEngine(context: Context) {
  private val mainHandler = Handler(Looper.getMainLooper())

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

  /** Triggers a depth-sculpted explosion haptic synced to the 3D speed-of-sound delay. */
  fun triggerExplosion(sig: AcousticSignature, zDepth: Float, isRapidBarrage: Boolean) {
    if (vibrator == null || !hasVibrator) return
    val delayMs = PyroAudioEngine.computeSpeedOfSoundDelayMs(zDepth, isRapidBarrage)
    if (delayMs <= 14L) {
      fireExplosionNow(sig, zDepth, isRapidBarrage)
    } else {
      mainHandler.postDelayed({ fireExplosionNow(sig, zDepth, isRapidBarrage) }, delayMs)
    }
  }

  private fun fireExplosionNow(sig: AcousticSignature, zDepth: Float, isRapidBarrage: Boolean) {
    val vib = vibrator ?: return
    if (!hasVibrator) return

    val now = SystemClock.uptimeMillis()
    val minGapMs =
      when {
        sig.isSalute -> 26L
        isRapidBarrage -> 64L
        else -> 34L
      }
    if (now - lastMainBurstMs < minGapMs) return
    lastMainBurstMs = now

    val e = sig.breakEnergy.coerceIn(0.05f, 1.0f)
    // Closer shells punch sharper and louder; distant shells arrive softer and slightly longer
    val depthScale = (1.14f - zDepth.coerceIn(0f, 1f) * 0.50f).coerceIn(0.52f, 1.06f)

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect =
          if (isRapidBarrage && !sig.isSalute) {
            val durationMs = (9L + (e * 13f).toLong()).coerceIn(9L, 22L)
            val amp =
              if (hasAmplitudeControl) ((55 + (e * 145f)) * depthScale).toInt().coerceIn(46, 220)
              else VibrationEffect.DEFAULT_AMPLITUDE
            VibrationEffect.createOneShot(durationMs, amp)
          } else {
            buildEnergyWaveform(sig, zDepth, depthScale)
          }
        vib.vibrate(effect)
      } else {
        val legacyMs =
          when {
            sig.isSalute -> 52L
            else -> (10L + (e * 28f * depthScale).toLong()).coerceIn(10L, 38L)
          }
        @Suppress("DEPRECATION")
        vib.vibrate(legacyMs)
      }
    } catch (_: Throwable) {}
  }

  /** Ground-level hollow mortar tube kick when flicking up an aimed rocket/shell. */
  fun triggerMortarThump(launchEnergy: Float) {
    val vib = vibrator ?: return
    if (!hasVibrator) return
    val e = launchEnergy.coerceIn(0.2f, 1.2f)
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect =
          if (!hasAmplitudeControl) {
            VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE)
          } else {
            val kickAmp = (125 + e * 95f).toInt().coerceIn(120, 235)
            val liftAmp = (48 + e * 38f).toInt().coerceIn(45, 95)
            VibrationEffect.createWaveform(
              longArrayOf(0L, 14L, 10L, 18L),
              intArrayOf(0, kickAmp, 0, liftAmp),
              -1,
            )
          }
        vib.vibrate(effect)
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(18L)
      }
    } catch (_: Throwable) {}
  }

  /** Escalating chest-thump beat during two-finger Grand Finale salvos. */
  fun triggerFinaleCrescendoPulse(isClimaxSalvo: Boolean) {
    val vib = vibrator ?: return
    if (!hasVibrator) return
    val now = SystemClock.uptimeMillis()
    if (!isClimaxSalvo && now - lastMainBurstMs < 52L) return
    lastMainBurstMs = now

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect =
          if (!hasAmplitudeControl) {
            VibrationEffect.createOneShot(if (isClimaxSalvo) 42L else 18L, VibrationEffect.DEFAULT_AMPLITUDE)
          } else if (isClimaxSalvo) {
            VibrationEffect.createWaveform(
              longArrayOf(0L, 28L, 12L, 34L, 14L, 22L),
              intArrayOf(0, 240, 0, 255, 0, 130),
              -1,
            )
          } else {
            VibrationEffect.createOneShot(16L, 145)
          }
        vib.vibrate(effect)
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(if (isClimaxSalvo) 40L else 16L)
      }
    } catch (_: Throwable) {}
  }

  fun triggerSubShellPop(subMass: Float, zDepth: Float) {
    if (vibrator == null || !hasVibrator) return
    val delayMs = PyroAudioEngine.computeSpeedOfSoundDelayMs(zDepth, isRapidBarrage = false)
    val task = Runnable {
      val vib = vibrator
      if (!hasVibrator) return@Runnable
      val now = SystemClock.uptimeMillis()
      if (now - lastMainBurstMs < 55L || now - lastMicroPopMs < 68L) return@Runnable
      lastMicroPopMs = now

      val m = subMass.coerceIn(0.1f, 1.0f)
      val depthScale = (1.10f - zDepth.coerceIn(0f, 1f) * 0.45f).coerceIn(0.55f, 1.0f)
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          val ms = (8L + (m * 8f).toLong()).coerceIn(8L, 16L)
          val amp =
            if (hasAmplitudeControl) ((52 + (m * 80f)) * depthScale).toInt().coerceIn(45, 145)
            else VibrationEffect.DEFAULT_AMPLITUDE
          vib.vibrate(VibrationEffect.createOneShot(ms, amp))
        } else {
          @Suppress("DEPRECATION")
          vib.vibrate(11L)
        }
      } catch (_: Throwable) {}
    }
    if (delayMs <= 14L) task.run() else mainHandler.postDelayed(task, delayMs)
  }

  fun triggerMicroPop(zDepth: Float = 0.45f) {
    if (vibrator == null || !hasVibrator) return
    val delayMs = PyroAudioEngine.computeSpeedOfSoundDelayMs(zDepth, isRapidBarrage = true)
    val task = Runnable {
      val vib = vibrator
      if (!hasVibrator) return@Runnable
      val now = SystemClock.uptimeMillis()
      if (now - lastMainBurstMs < 82L || now - lastMicroPopMs < 90L) return@Runnable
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
    if (delayMs <= 14L) task.run() else mainHandler.postDelayed(task, delayMs)
  }

  /** Subtle entry cue when an American aircraft formation launches into the sky. */
  fun triggerFlybyRumble(era: AircraftEra, formationSize: Int) {
    val vib = vibrator ?: return
    if (!hasVibrator) return
    val boost = (1.0f + (formationSize - 1) * 0.14f).coerceAtMost(1.28f)
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val amp =
          if (hasAmplitudeControl) {
            val base =
              when (era) {
                AircraftEra.WWI_BIPLANE -> 56
                AircraftEra.HELICOPTER -> 78
                AircraftEra.WWII_PISTON -> 74
                AircraftEra.COLD_WAR_JET,
                AircraftEra.MODERN_STEALTH -> 86
              }
            (base * boost).toInt().coerceIn(48, 125)
          } else {
            VibrationEffect.DEFAULT_AMPLITUDE
          }
        vib.vibrate(VibrationEffect.createOneShot(18L, amp))
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(18L)
      }
    } catch (_: Throwable) {}
  }

  /** Dramatic chest-rumble wave synced right when the lead aircraft crosses overhead center at peak Doppler. */
  fun triggerAircraftOverheadPass(era: AircraftEra, formationSize: Int) {
    val vib = vibrator ?: return
    if (!hasVibrator) return
    val boost = (1.0f + (formationSize - 1) * 0.16f).coerceAtMost(1.34f)

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect =
          if (!hasAmplitudeControl) {
            VibrationEffect.createOneShot(44L, VibrationEffect.DEFAULT_AMPLITUDE)
          } else {
            when (era) {
              AircraftEra.WWI_BIPLANE ->
                VibrationEffect.createWaveform(
                  longArrayOf(0L, 16L, 34L, 18L, 34L, 16L),
                  intArrayOf(
                    0,
                    (68 * boost).toInt().coerceIn(55, 130),
                    0,
                    (92 * boost).toInt().coerceIn(68, 160),
                    0,
                    (64 * boost).toInt().coerceIn(50, 120),
                  ),
                  -1,
                )
              AircraftEra.WWII_PISTON ->
                VibrationEffect.createWaveform(
                  longArrayOf(0L, 28L, 16L, 42L, 18L, 26L),
                  intArrayOf(
                    0,
                    (96 * boost).toInt().coerceIn(75, 175),
                    0,
                    (148 * boost).toInt().coerceIn(105, 220),
                    0,
                    (82 * boost).toInt().coerceIn(60, 145),
                  ),
                  -1,
                )
              AircraftEra.HELICOPTER ->
                // Iconic rhythmic helicopter rotor-slap ("wop-wop-wop-wop") overhead pulse
                VibrationEffect.createWaveform(
                  longArrayOf(0L, 18L, 42L, 22L, 42L, 24L, 42L, 18L),
                  intArrayOf(
                    0,
                    (110 * boost).toInt().coerceIn(85, 185),
                    0,
                    (165 * boost).toInt().coerceIn(120, 235),
                    0,
                    (145 * boost).toInt().coerceIn(105, 220),
                    0,
                    (92 * boost).toInt().coerceIn(68, 155),
                  ),
                  -1,
                )
              AircraftEra.COLD_WAR_JET,
              AircraftEra.MODERN_STEALTH ->
                VibrationEffect.createWaveform(
                  longArrayOf(0L, 24L, 10L, 54L, 14L, 36L),
                  intArrayOf(
                    0,
                    (112 * boost).toInt().coerceIn(85, 195),
                    0,
                    (185 * boost).toInt().coerceIn(135, 250),
                    0,
                    (94 * boost).toInt().coerceIn(68, 165),
                  ),
                  -1,
                )
            }
          }
        vib.vibrate(effect)
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(40L)
      }
    } catch (_: Throwable) {}
  }

  /** Distinct crisp tactile click when cycling Luminous OLED -> 8-Bit Retro -> 16-Bit Retro. */
  fun triggerModeSwitch(mode: PresentationMode) {
    val vib = vibrator ?: return
    if (!hasVibrator) return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect =
          if (!hasAmplitudeControl) {
            VibrationEffect.createOneShot(14L, VibrationEffect.DEFAULT_AMPLITUDE)
          } else {
            when (mode) {
              PresentationMode.RETRO_8BIT ->
                // Crisp stepped arcade double-tick entering 8-bit mode
                VibrationEffect.createWaveform(
                  longArrayOf(0L, 10L, 28L, 12L),
                  intArrayOf(0, 140, 0, 210),
                  -1,
                )
              PresentationMode.RETRO_16BIT ->
                // Punchy 3-step synth chord pulse entering 16-bit mode
                VibrationEffect.createWaveform(
                  longArrayOf(0L, 10L, 22L, 12L, 22L, 18L),
                  intArrayOf(0, 125, 0, 175, 0, 235),
                  -1,
                )
              PresentationMode.PIXEL_ALCHEMY ->
                // Crunchy alchemical spark-pop + resonant confirmation pulse entering Alchemy mode
                VibrationEffect.createWaveform(
                  longArrayOf(0L, 8L, 16L, 8L, 20L, 22L),
                  intArrayOf(0, 115, 0, 165, 0, 225),
                  -1,
                )
              PresentationMode.LUMINOUS_OLED ->
                // Smooth warm single confirmation pulse returning to Luminous OLED
                VibrationEffect.createOneShot(18L, 130)
            }
          }
        vib.vibrate(effect)
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(14L)
      }
    } catch (_: Throwable) {}
  }

  /** Crisp granular tactile pop when gunpowder or volatile gas cooks off in a chain reaction. */
  fun triggerAlchemyChainPop(count: Int) {
    val vib = vibrator ?: return
    if (!hasVibrator || count <= 0) return
    val now = SystemClock.uptimeMillis()
    if (now - lastMicroPopMs < 58L) return
    lastMicroPopMs = now
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val intensity = (count / 6f).coerceIn(0.25f, 1.0f)
        val ms = (8L + (intensity * 10f).toLong()).coerceIn(8L, 18L)
        val amp =
          if (hasAmplitudeControl) (75 + (intensity * 125f)).toInt().coerceIn(72, 205)
          else VibrationEffect.DEFAULT_AMPLITUDE
        vib.vibrate(VibrationEffect.createOneShot(ms, amp))
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(10L)
      }
    } catch (_: Throwable) {}
  }

  /** Crisp impact tick when fireworks strike an aircraft, or shuddering pulse on spinout entry. */
  fun triggerAircraftHit(enteredSpinout: Boolean) {
    val vib = vibrator ?: return
    if (!hasVibrator) return
    val now = SystemClock.uptimeMillis()
    if (!enteredSpinout && now - lastMicroPopMs < 55L) return
    lastMicroPopMs = now
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect =
          if (!hasAmplitudeControl) {
            VibrationEffect.createOneShot(if (enteredSpinout) 38L else 12L, VibrationEffect.DEFAULT_AMPLITUDE)
          } else if (enteredSpinout) {
            VibrationEffect.createWaveform(
              longArrayOf(0L, 18L, 20L, 26L, 16L, 20L),
              intArrayOf(0, 175, 0, 215, 0, 145),
              -1,
            )
          } else {
            VibrationEffect.createOneShot(12L, 140)
          }
        vib.vibrate(effect)
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(if (enteredSpinout) 36L else 12L)
      }
    } catch (_: Throwable) {}
  }

  /** Deep resonant chest thump when an airborne 3D aircraft detonates mid-air. */
  fun triggerAircraftDestroyed() {
    val vib = vibrator ?: return
    if (!hasVibrator) return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect =
          if (!hasAmplitudeControl) {
            VibrationEffect.createOneShot(72L, VibrationEffect.DEFAULT_AMPLITUDE)
          } else {
            VibrationEffect.createWaveform(
              longArrayOf(0L, 38L, 14L, 58L, 18L, 32L),
              intArrayOf(0, 248, 0, 210, 0, 118),
              -1,
            )
          }
        vib.vibrate(effect)
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(68L)
      }
    } catch (_: Throwable) {}
  }

  /** Smooth gravitational pull rumble when triggering Top-Left Void Sweep in Pixel Alchemy mode. */
  fun triggerVoidSweep() {
    val vib = vibrator ?: return
    if (!hasVibrator) return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect =
          if (!hasAmplitudeControl) {
            VibrationEffect.createOneShot(46L, VibrationEffect.DEFAULT_AMPLITUDE)
          } else {
            VibrationEffect.createWaveform(
              longArrayOf(0L, 24L, 18L, 38L, 18L, 26L),
              intArrayOf(0, 95, 0, 175, 0, 75),
              -1,
            )
          }
        vib.vibrate(effect)
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(46L)
      }
    } catch (_: Throwable) {}
  }

  fun cancel() {
    mainHandler.removeCallbacksAndMessages(null)
    runCatching { vibrator?.cancel() }
  }

  private fun buildEnergyWaveform(
    sig: AcousticSignature,
    zDepth: Float,
    depthScale: Float,
  ): VibrationEffect {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
      throw IllegalStateException("Requires API 26+")
    }
    val e = sig.breakEnergy.coerceIn(0.05f, 1.0f)
    val tailStretchMs = (zDepth.coerceIn(0f, 1f) * 10f).toLong()

    if (!hasAmplitudeControl) {
      val ms = if (sig.isSalute) 48L else (10L + (e * 26f).toLong()).coerceIn(10L, 36L)
      return VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
    }

    if (sig.isSalute) {
      return VibrationEffect.createWaveform(
        longArrayOf(0L, 34L, 12L, 28L + tailStretchMs, 14L, 20L),
        intArrayOf(
          0,
          (255 * depthScale).toInt().coerceIn(160, 255),
          0,
          (175 * depthScale).toInt().coerceIn(100, 220),
          0,
          (90 * depthScale).toInt().coerceIn(55, 130),
        ),
        -1,
      )
    }

    if (sig.kineticLayer == KineticAcousticLayer.HUMMER_SPIN) {
      val amp = ((72 + sig.shellMass * 68f) * depthScale).toInt().coerceIn(55, 160)
      return VibrationEffect.createWaveform(
        longArrayOf(0L, 9L, 12L, 9L, 12L, 9L),
        intArrayOf(0, amp, 0, (amp * 0.85f).toInt(), 0, (amp * 0.68f).toInt()),
        -1,
      )
    }
    if (sig.kineticLayer == KineticAcousticLayer.WHISTLE_SWARM) {
      val amp = ((78 + sig.shellMass * 72f) * depthScale).toInt().coerceIn(60, 168)
      return VibrationEffect.createWaveform(
        longArrayOf(0L, 10L, 15L, 11L),
        intArrayOf(0, amp, 0, (amp * 0.72f).toInt()),
        -1,
      )
    }

    if (e < 0.34f) {
      val ms = (9L + (e * 18f).toLong()).coerceIn(9L, 16L)
      val amp = ((52 + e * 175f) * depthScale).toInt().coerceIn(44, 124)
      return VibrationEffect.createOneShot(ms, amp)
    }

    val punchMs = (14L + (e * 16f).toLong()).coerceIn(14L, 30L)
    val tailMs = (10L + (e * 14f).toLong() + tailStretchMs).coerceIn(10L, 32L)
    val punchAmp = ((108 + e * 145f) * depthScale).toInt().coerceIn(85, 253)
    val tailAmp = ((40 + e * 82f) * depthScale).toInt().coerceIn(36, 130)
    return VibrationEffect.createWaveform(
      longArrayOf(0L, punchMs, 10L, tailMs),
      intArrayOf(0, punchAmp, 0, tailAmp),
      -1,
    )
  }
}
