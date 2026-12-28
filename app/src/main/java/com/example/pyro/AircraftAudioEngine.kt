package com.example.pyro

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Live per-frame 3D spatial & acoustic telemetry published by the flight simulation for each active
 * aircraft voice. Pre-allocated to avoid any allocations on the 60–120 fps render loop.
 */
class AircraftAudioTelemetry {
  var active: Boolean = false
  var era: AircraftEra = AircraftEra.WWII_PISTON
  var engineCount: Int = 1
  var rotorBladeCount: Int = 0
  var formationSize: Int = 1
  var dopplerRatio: Float = 1.0f
  var proximityGain: Float = 0.0f
  var azimuthSin: Float = 0.0f // -1.0 = hard left, 0.0 = front/overhead, +1.0 = hard right
  var elevationNorm: Float = 0.5f // 0.0 = low horizon, 1.0 = high overhead zenith
  var distance3D: Float = 0.5f // 3D slant distance from listener
  var brightness: Float = 0.5f // 0..1 atmospheric air-absorption openness
  var rearExhaust: Float = 0.0f // 0..1 rear-hemisphere exhaust cone emphasis
  var voiceId: Int = 0
  var spinoutProgress: Float = 0.0f // 0..1 uncontrolled 3D spinout sputter & pitch-drop cue
  var damageRatio: Float = 0.0f // 0..1 progressive hull damage roughness
}

/**
 * Real-time 44.1 kHz 3D Binaural Stereo AudioTrack synthesizer for American aircraft flybys.
 *
 * Synthesizes each aircraft live from:
 * 1. A deep low-frequency rumble base (40–180 Hz turbulent low-pass floor + Doppler sub-body),
 * 2. A gritty, modulated harmonic combustion hum (phase-integrated low-mid saw/harmonic cluster
 *    driven through asymmetric saturation & firing-stroke/combustion-flutter AM+FM), and
 * 3. True 3D binaural HRTF spatialization: continuous fractional ITD (Interaural Time Difference)
 *    delay lines, contralateral acoustic head-shadow low-pass filtering + ILD, vertical sky
 *    elevation pinna cues, and stereo-decorrelated outdoor lakefront ground reflections.
 */
class AircraftAudioEngine {
  companion object {
    const val SAMPLE_RATE = 44100
    const val MAX_VOICES = 6
    private const val CHUNK_FRAMES = 512
    private const val ITD_BUF_SIZE = 48
    private const val MAX_ITD_SAMPLES = 27.5 // ~0.625 ms Woodworth interaural time difference
    private const val REFL_BUF_SIZE = 2048 // ~46 ms outdoor lakefront reflection buffer
    private const val DRAIN_SILENT_CHUNKS = 5 // ~58 ms clean hardware drain before parking
    private const val TWO_PI = PI * 2.0
  }

  private class VoiceDspState(seed: Int) {
    var assignedVoiceId: Int = -1
    var era: AircraftEra = AircraftEra.WWII_PISTON
    var engineCount: Int = 1
    var rotorBladeCount: Int = 0

    // Continuous oscillators (strictly phase-integrated for artifact-free Doppler sweeps)
    var humPhase: Double = 0.0
    var modPhase: Double = 0.0
    var subPhase: Double = 0.0
    var cycleRough: Double = 1.0

    // Per-sample smoothed 3D spatial & acoustic parameters (zero zipper noise)
    var curDoppler: Double = 1.0
    var curGain: Double = 0.0
    var curAzimuth: Double = 0.0
    var curElev: Double = 0.5
    var curDist: Double = 0.5
    var curBright: Double = 0.5
    var curRear: Double = 0.0
    var curSpinout: Double = 0.0
    var sputterPhase: Double = 0.0

    // Latched chunk targets
    var targetActive: Boolean = false
    var targetDoppler: Double = 1.0
    var targetGain: Double = 0.0
    var targetAzimuth: Double = 0.0
    var targetElev: Double = 0.5
    var targetDist: Double = 0.5
    var targetBright: Double = 0.5
    var targetRear: Double = 0.0
    var targetSpinout: Double = 0.0

    // Per-voice combustion & 3D binaural HRTF filter states
    var lpRumble1: Double = 0.0
    var lpRumble2: Double = 0.0
    var lpJitter: Double = 0.0
    var lpAir1: Double = 0.0
    var lpAir2: Double = 0.0
    var hpClean: Double = 0.0
    var prevRaw: Double = 0.0
    var elevHp: Double = 0.0
    var prevElevIn: Double = 0.0

    // Fractional ITD ring buffer & contralateral head-shadow ear filters
    val itdBuf = DoubleArray(ITD_BUF_SIZE)
    var itdWrite: Int = 0
    var shadowL: Double = 0.0
    var shadowR: Double = 0.0

    // Authentic 8-bit retro LFSR & stepped pulse oscillators for RETRO_8BIT mode
    var lfsrReg: Int = if (seed == 0) 0x5A3D else (seed and 0x7FFF).coerceAtLeast(1)
    var lfsrCounter: Int = 0
    var lfsrHeld: Double = 1.0

    var rngState: Int = if (seed == 0) 0x51A7F3 else seed

    fun nextWhite(): Double {
      var x = rngState
      x = x xor (x shl 13)
      x = x xor (x ushr 17)
      x = x xor (x shl 5)
      rngState = x
      return (x.toDouble() / 2147483648.0)
    }

    fun nextRetroLfsr(periodSamples: Int, shortMode: Boolean): Double {
      lfsrCounter--
      if (lfsrCounter <= 0) {
        lfsrCounter = periodSamples.coerceAtLeast(1)
        val tapBit = if (shortMode) (lfsrReg shr 6) and 1 else (lfsrReg shr 1) and 1
        val fb = (lfsrReg and 1) xor tapBit
        lfsrReg = (lfsrReg ushr 1) or (fb shl 14)
        lfsrHeld = if ((lfsrReg and 1) == 0) 1.0 else -1.0
      }
      return lfsrHeld
    }

    fun resetFilters() {
      lpRumble1 = 0.0
      lpRumble2 = 0.0
      lpJitter = 0.0
      lpAir1 = 0.0
      lpAir2 = 0.0
      hpClean = 0.0
      prevRaw = 0.0
      elevHp = 0.0
      prevElevIn = 0.0
      shadowL = 0.0
      shadowR = 0.0
      itdBuf.fill(0.0)
      itdWrite = 0
      cycleRough = 1.0
    }
  }

  @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
  private val telemetryLock = Object()
  private val sharedSlots = Array(MAX_VOICES) { AircraftAudioTelemetry() }
  private val dspVoices = Array(MAX_VOICES) { idx -> VoiceDspState(0x13579B + idx * 7919) }

  // Shared 3D outdoor lakefront sky/water reflection delay lines (decorrelated L/R)
  private val reflBufL = DoubleArray(REFL_BUF_SIZE)
  private val reflBufR = DoubleArray(REFL_BUF_SIZE)
  private var reflWrite = 0
  private var reflLpL = 0.0
  private var reflLpR = 0.0
  private var silentDrainRemaining = 0

  @Volatile private var presentationMode: PresentationMode = PresentationMode.LUMINOUS_OLED
  @Volatile private var hasAnyActiveSlot: Boolean = false
  @Volatile private var isPaused: Boolean = false
  @Volatile private var isReleased: Boolean = false

  private var audioTrack: AudioTrack? = null
  private val audioThread: Thread

  init {
    audioThread =
      Thread({ runAudioLoop() }, "PyroAircraftAudio3D").apply {
        isDaemon = true
        start()
      }
  }

  /** Switches live aircraft flyby synthesis between realistic combustion and 8-bit chiptune arcade DSP. */
  fun setPresentationMode(mode: PresentationMode) {
    presentationMode = mode
  }

  /**
   * Publishes up to [MAX_VOICES] live 3D aircraft telemetry snapshots from the visual frame loop.
   */
  fun syncTelemetry(activeCount: Int, sourceSlots: Array<AircraftAudioTelemetry>) {
    if (isReleased) return
    synchronized(telemetryLock) {
      var anyActive = false
      for (i in 0 until MAX_VOICES) {
        val dst = sharedSlots[i]
        val src = sourceSlots[i]
        if (activeCount > 0 && src.active) {
          dst.active = true
          dst.era = src.era
          dst.engineCount = src.engineCount
          dst.rotorBladeCount = src.rotorBladeCount
          dst.formationSize = src.formationSize
          dst.dopplerRatio = src.dopplerRatio
          dst.proximityGain = src.proximityGain
          dst.azimuthSin = src.azimuthSin
          dst.elevationNorm = src.elevationNorm
          dst.distance3D = src.distance3D
          dst.brightness = src.brightness
          dst.rearExhaust = src.rearExhaust
          dst.voiceId = src.voiceId
          dst.spinoutProgress = src.spinoutProgress
          dst.damageRatio = src.damageRatio
          anyActive = true
        } else {
          dst.active = false
          dst.proximityGain = 0f
          dst.spinoutProgress = 0f
          dst.damageRatio = 0f
        }
      }
      hasAnyActiveSlot = anyActive
      if (hasAnyActiveSlot && !isPaused) {
        telemetryLock.notifyAll()
      }
    }
  }

  fun silenceAll() {
    if (isReleased) return
    synchronized(telemetryLock) {
      for (i in 0 until MAX_VOICES) {
        sharedSlots[i].active = false
        sharedSlots[i].proximityGain = 0f
      }
      hasAnyActiveSlot = false
    }
  }

  fun pause() {
    isPaused = true
    synchronized(telemetryLock) {
      runCatching {
        audioTrack?.let { track ->
          if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
            track.pause()
            track.flush()
          }
        }
      }
    }
  }

  fun resume() {
    if (isReleased) return
    isPaused = false
    synchronized(telemetryLock) {
      if (hasAnyActiveSlot) {
        telemetryLock.notifyAll()
      }
    }
  }

  fun release() {
    if (isReleased) return
    isReleased = true
    isPaused = true
    synchronized(telemetryLock) {
      hasAnyActiveSlot = false
      telemetryLock.notifyAll()
    }
    runCatching { audioThread.join(250L) }
    releaseTrack()
  }

  private fun runAudioLoop() {
    runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
    val pcmBuffer = ShortArray(CHUNK_FRAMES * 2)

    while (!isReleased) {
      synchronized(telemetryLock) {
        while (!isReleased && (isPaused || (!hasAnyActiveSlot && silentDrainRemaining <= 0))) {
          var anyTailAudible = false
          if (!isPaused) {
            for (v in dspVoices) {
              if (v.curGain > 0.0006) {
                anyTailAudible = true
                break
              }
            }
          }
          if (anyTailAudible) {
            silentDrainRemaining = DRAIN_SILENT_CHUNKS
            break
          }

          pauseTrackCleanlyLocked()
          try {
            telemetryLock.wait(250L)
          } catch (_: InterruptedException) {
            if (isReleased) return
          }
        }
      }

      if (isReleased) break
      if (isPaused) continue

      val track = ensureTrackReady() ?: break
      if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
        runCatching { track.play() }
      }

      latchTargets()
      val renderedAudio = renderStereoChunk3D(pcmBuffer)
      if (renderedAudio) {
        silentDrainRemaining = DRAIN_SILENT_CHUNKS
      } else if (silentDrainRemaining > 0) {
        silentDrainRemaining--
      }

      val written =
        runCatching { track.write(pcmBuffer, 0, pcmBuffer.size, AudioTrack.WRITE_BLOCKING) }
          .getOrDefault(-1)
      if (written < 0) {
        releaseTrack()
      }
    }

    releaseTrack()
  }

  private fun latchTargets() {
    synchronized(telemetryLock) {
      for (i in 0 until MAX_VOICES) {
        val src = sharedSlots[i]
        val v = dspVoices[i]
        if (src.active) {
          val isNewVoice = v.assignedVoiceId != src.voiceId
          val formScale =
            when {
              src.formationSize >= 3 -> 0.62
              src.formationSize == 2 -> 0.78
              else -> 1.0
            }

          v.targetActive = true
          v.era = src.era
          v.engineCount = src.engineCount
          v.rotorBladeCount = src.rotorBladeCount
          v.targetDoppler = src.dopplerRatio.toDouble().coerceIn(0.40, 1.48)
          v.targetGain = (src.proximityGain.toDouble() * formScale).coerceIn(0.0, 1.0)
          v.targetAzimuth = src.azimuthSin.toDouble().coerceIn(-0.96, 0.96)
          v.targetElev = src.elevationNorm.toDouble().coerceIn(0.05, 0.98)
          v.targetDist = src.distance3D.toDouble().coerceIn(0.14, 2.0)
          v.targetBright = src.brightness.toDouble().coerceIn(0.08, 1.0)
          v.targetRear = src.rearExhaust.toDouble().coerceIn(0.0, 1.0)
          v.targetSpinout = src.spinoutProgress.toDouble().coerceIn(0.0, 1.0)

          if (isNewVoice) {
            v.assignedVoiceId = src.voiceId
            v.curDoppler = v.targetDoppler
            v.curAzimuth = v.targetAzimuth
            v.curElev = v.targetElev
            v.curDist = v.targetDist
            v.curBright = v.targetBright
            v.curRear = v.targetRear
            v.curSpinout = v.targetSpinout
            if (v.curGain < 0.002) {
              v.resetFilters()
            }
          }
        } else {
          v.targetActive = false
          v.targetGain = 0.0
          v.targetSpinout = 0.0
        }
      }
    }
  }

  /** Renders 512 stereo frames with live combustion DSP + full 3D binaural HRTF spatialization. */
  private fun renderStereoChunk3D(out: ShortArray): Boolean {
    var anySignal = false

    for (frame in 0 until CHUNK_FRAMES) {
      var dryL = 0.0
      var dryR = 0.0
      var reflSendL = 0.0
      var reflSendR = 0.0

      for (vi in 0 until MAX_VOICES) {
        val v = dspVoices[vi]
        if (!v.targetActive && v.curGain < 0.0005) {
          v.curGain = 0.0
          continue
        }

        // Smooth every 3D spatial & acoustic parameter per sample (zero stepping or clicks)
        v.curDoppler += (v.targetDoppler - v.curDoppler) * 0.0032
        val gainRate = if (v.targetGain > v.curGain) 0.0040 else 0.0024
        v.curGain += (v.targetGain - v.curGain) * gainRate
        v.curAzimuth += (v.targetAzimuth - v.curAzimuth) * 0.0038
        v.curElev += (v.targetElev - v.curElev) * 0.0030
        v.curDist += (v.targetDist - v.curDist) * 0.0030
        v.curBright += (v.targetBright - v.curBright) * 0.0032
        v.curRear += (v.targetRear - v.curRear) * 0.0032

        if (v.curGain < 0.0004) continue
        anySignal = true

        val mode = presentationMode
        val monoSource: Double

        when (mode) {
          PresentationMode.RETRO_8BIT -> {
            // Authentic 8-Bit Arcade Chiptune Aircraft & Helicopter DSP (NES pulse + triangle + LFSR)
            val doppler = v.curDoppler
            val isJet = v.era == AircraftEra.COLD_WAR_JET || v.era == AircraftEra.MODERN_STEALTH
            val isHeli = v.era == AircraftEra.HELICOPTER
            val engineScale =
              when {
                v.engineCount >= 4 -> 0.82
                v.engineCount == 2 -> 0.94
                else -> 1.0
              }

            if (isHeli) {
              // Classic Choplifter / Desert Strike NES stepped rotor "CHUG-CHUG-CHUG"
              val bladeHz =
                (when {
                  v.rotorBladeCount <= 2 -> 11.4
                  v.rotorBladeCount >= 6 -> 18.5
                  else -> 16.0
                } * doppler).coerceIn(7.0, 28.0)
              v.modPhase = (v.modPhase + bladeHz / SAMPLE_RATE) % 1.0
              val slapEnv = if (v.modPhase < 0.34) (1.0 - v.modPhase / 0.34) else 0.08

              val thumpHz = (floor((82.0 * doppler) / 4.0) * 4.0).coerceIn(44.0, 140.0)
              v.subPhase = (v.subPhase + thumpHz / SAMPLE_RATE) % 1.0
              val triStep = (v.subPhase * 32.0).toInt().coerceIn(0, 31)
              val tri = ((if (triStep < 16) 15 - triStep else triStep - 16) / 7.5) - 1.0

              val whineHz = (floor((440.0 * doppler) / 12.0) * 12.0).coerceIn(220.0, 760.0)
              v.humPhase = (v.humPhase + whineHz / SAMPLE_RATE) % 1.0
              val turbine = if (v.humPhase < 0.125) 0.14 else -0.14

              val noisePeriod = (20.0 / doppler).toInt().coerceIn(8, 42)
              val chopNoise = v.nextRetroLfsr(noisePeriod, shortMode = false)
              val rawHeli = (chopNoise * 0.58 + tri * 0.56) * slapEnv + turbine * v.curBright
              val stepped = floor(rawHeli.coerceIn(-1.0, 1.0) * 15.0 + 0.5) / 15.0
              monoSource = stepped * v.curGain * 0.92
            } else {
              val rawBaseHz =
                when (v.era) {
                  AircraftEra.WWI_BIPLANE -> 68.0 * engineScale * doppler
                  AircraftEra.WWII_PISTON -> 96.0 * engineScale * doppler
                  AircraftEra.COLD_WAR_JET -> 260.0 * engineScale * doppler
                  AircraftEra.MODERN_STEALTH -> 310.0 * engineScale * doppler
                  AircraftEra.HELICOPTER -> 82.0 * doppler
                }
              val steppedHz = (floor(rawBaseHz / 6.0) * 6.0).coerceIn(36.0, 560.0)
              v.humPhase = (v.humPhase + steppedHz / SAMPLE_RATE) % 1.0

              val chopHz =
                when (v.era) {
                  AircraftEra.WWI_BIPLANE -> 19.0 * doppler
                  AircraftEra.WWII_PISTON -> 31.0 * doppler
                  AircraftEra.COLD_WAR_JET -> 48.0 * doppler
                  AircraftEra.MODERN_STEALTH -> 56.0 * doppler
                  AircraftEra.HELICOPTER -> 15.0 * doppler
                }.coerceIn(10.0, 95.0)
              v.modPhase = (v.modPhase + chopHz / SAMPLE_RATE) % 1.0

              val subHz = (steppedHz * (if (isJet) 0.25 else 0.50)).coerceIn(32.0, 140.0)
              v.subPhase = (v.subPhase + subHz / SAMPLE_RATE) % 1.0
              val triStep = (v.subPhase * 32.0).toInt().coerceIn(0, 31)
              val tri = ((if (triStep < 16) 15 - triStep else triStep - 16) / 7.5) - 1.0

              val duty = if (isJet) 0.125 else 0.25
              val pulse = if (v.humPhase < duty) 1.0 else -1.0
              val chopGate = if (v.modPhase < 0.55) 1.0 else 0.42

              val noisePeriod =
                when (v.era) {
                  AircraftEra.WWI_BIPLANE -> (36.0 / doppler).toInt().coerceIn(14, 60)
                  AircraftEra.WWII_PISTON -> (24.0 / doppler).toInt().coerceIn(10, 44)
                  AircraftEra.COLD_WAR_JET -> (12.0 / doppler * (1.25 - 0.55 * v.curBright)).toInt().coerceIn(4, 28)
                  AircraftEra.MODERN_STEALTH -> (10.0 / doppler * (1.25 - 0.55 * v.curBright)).toInt().coerceIn(3, 24)
                  AircraftEra.HELICOPTER -> 18
                }
              val lfsrNoise = v.nextRetroLfsr(noisePeriod, shortMode = v.era == AircraftEra.WWI_BIPLANE)

              val rawRetro =
                if (isJet) {
                  lfsrNoise * (0.44 + 0.28 * v.curRear) + pulse * 0.22 * v.curBright + tri * 0.36
                } else {
                  (pulse * 0.38 + lfsrNoise * 0.28) * chopGate + tri * 0.44
                }
              val steppedRetro = floor(rawRetro.coerceIn(-1.0, 1.0) * 15.0 + 0.5) / 15.0
              monoSource = steppedRetro * v.curGain * 0.86
            }
          }

          PresentationMode.RETRO_16BIT -> {
            // Authentic 16-Bit Sega Genesis YM2612 FM + SNES Warm-Filtered Arcade Flyby DSP
            val doppler = v.curDoppler
            val white = v.nextWhite()
            val isJet = v.era == AircraftEra.COLD_WAR_JET || v.era == AircraftEra.MODERN_STEALTH
            val isHeli = v.era == AircraftEra.HELICOPTER

            if (isHeli) {
              // Desert Strike / Jungle Strike 16-Bit FM rotor-slap + warm SNES downwash
              val bladeHz =
                (when {
                  v.rotorBladeCount <= 2 -> 11.4
                  v.rotorBladeCount >= 6 -> 18.8
                  else -> 16.2
                } * doppler).coerceIn(7.0, 29.0)
              v.modPhase = (v.modPhase + bladeHz / SAMPLE_RATE) % 1.0
              val bladePulse = exp(-v.modPhase * 6.8) * (1.0 - exp(-v.modPhase * 65.0)) * 1.45

              val carrierHz = (76.0 * doppler).coerceIn(40.0, 145.0)
              v.humPhase = (v.humPhase + carrierHz / SAMPLE_RATE) % 1.0
              val fmThump =
                sin(TWO_PI * v.humPhase + (2.4 * bladePulse) * sin(TWO_PI * v.humPhase * 1.5))

              val whineHz = (490.0 * doppler).coerceIn(260.0, 820.0)
              v.subPhase = (v.subPhase + whineHz / SAMPLE_RATE) % 1.0
              val fmTurbine = sin(TWO_PI * v.subPhase + 0.85 * sin(TWO_PI * v.subPhase * 2.0)) * 0.16 * v.curBright

              v.lpRumble1 += (0.08 + 0.12 * v.curBright) * (white - v.lpRumble1)
              val raw16 = (fmThump * 0.62 + v.lpRumble1 * 1.85) * (0.22 + 0.88 * bladePulse) + fmTurbine
              val warm16 = floor(tanh(raw16 * 1.25) * 127.0 + 0.5) / 127.0
              monoSource = warm16 * v.curGain * 0.90
            } else {
              val baseHz =
                when (v.era) {
                  AircraftEra.WWI_BIPLANE -> 64.0 * doppler
                  AircraftEra.WWII_PISTON -> 88.0 * doppler
                  AircraftEra.COLD_WAR_JET -> 190.0 * doppler
                  AircraftEra.MODERN_STEALTH -> 225.0 * doppler
                  AircraftEra.HELICOPTER -> 76.0 * doppler
                }.coerceIn(36.0, 460.0)
              v.humPhase = (v.humPhase + baseHz / SAMPLE_RATE) % 1.0
              val modHz = (if (isJet) 46.0 else 28.0) * doppler
              v.modPhase = (v.modPhase + modHz / SAMPLE_RATE) % 1.0
              val fmDepth = if (isJet) 2.2 + 1.1 * v.curBright else 2.8
              val fmVoice =
                sin(TWO_PI * v.humPhase + fmDepth * sin(TWO_PI * v.humPhase * (if (isJet) 2.5 else 1.5)))
              val amPulse = 0.72 + 0.28 * sin(TWO_PI * v.modPhase)

              val cut = (if (isJet) 0.14 else 0.07) * (0.45 + 0.95 * v.curBright)
              v.lpRumble1 += cut.coerceIn(0.02, 0.28) * (white - v.lpRumble1)
              v.lpRumble2 += (cut * 0.72).coerceIn(0.015, 0.20) * (v.lpRumble1 - v.lpRumble2)

              val raw16 =
                if (isJet) {
                  v.lpRumble2 * 2.8 * (0.85 + 0.65 * v.curRear) + fmVoice * 0.34 * v.curBright
                } else {
                  fmVoice * amPulse * 0.58 + v.lpRumble2 * 2.0
                }
              val warm16 = floor(tanh(raw16 * 1.18) * 127.0 + 0.5) / 127.0
              monoSource = warm16 * v.curGain * 0.88
            }
          }

          PresentationMode.PIXEL_ALCHEMY -> {
            // Noita-inspired dry, crunchy, tactile mechanical foley for helicopters & planes
            val white = v.nextWhite()
            val doppler = v.curDoppler
            val isJet = v.era == AircraftEra.COLD_WAR_JET || v.era == AircraftEra.MODERN_STEALTH

            if (v.era == AircraftEra.HELICOPTER) {
              val bladeHz =
                (when {
                  v.rotorBladeCount <= 2 -> 11.5
                  v.rotorBladeCount >= 6 -> 19.0
                  else -> 16.0
                } * doppler).coerceIn(7.0, 29.0)
              v.modPhase = (v.modPhase + bladeHz / SAMPLE_RATE) % 1.0
              val chop = exp(-v.modPhase * 9.5) * (1.0 - exp(-v.modPhase * 95.0)) * 1.95

              val woodyHz = (62.0 * doppler).coerceIn(34.0, 110.0)
              v.subPhase = (v.subPhase + woodyHz / SAMPLE_RATE) % 1.0
              val thump = sin(TWO_PI * v.subPhase + 0.55 * chop * sin(TWO_PI * v.subPhase * 2.0)) * chop * 0.72

              v.lpAir1 += (0.16 * (0.5 + 0.75 * v.curBright)).coerceIn(0.06, 0.28) * (white - v.lpAir1)
              val dryWash = v.lpAir1 * (0.45 + 1.85 * chop)
              val grit = (white - v.lpAir1) * chop * 0.22
              monoSource = tanh((thump + dryWash + grit) * 1.18) * v.curGain * 0.92
            } else {
              val baseHz =
                when (v.era) {
                  AircraftEra.WWI_BIPLANE -> 56.0 * doppler
                  AircraftEra.WWII_PISTON -> 82.0 * doppler
                  AircraftEra.COLD_WAR_JET -> 175.0 * doppler
                  AircraftEra.MODERN_STEALTH -> 210.0 * doppler
                  AircraftEra.HELICOPTER -> 62.0 * doppler
                }.coerceIn(32.0, 420.0)
              v.humPhase = (v.humPhase + baseHz / SAMPLE_RATE) % 1.0
              val chugHz = (if (isJet) 44.0 else 24.0) * doppler
              v.modPhase = (v.modPhase + chugHz / SAMPLE_RATE) % 1.0

              val rumbleCut = (if (isJet) 0.18 else 0.09) * (0.50 + 0.80 * v.curBright)
              v.lpRumble1 += rumbleCut.coerceIn(0.03, 0.30) * (white - v.lpRumble1)
              v.lpAir1 += 0.36 * (white - v.lpAir1)

              val motor = sin(TWO_PI * v.humPhase + 1.45 * sin(TWO_PI * v.humPhase * 1.5))
              val chug = 0.62 + 0.38 * sin(TWO_PI * v.modPhase)
              val rawFoley =
                if (isJet) {
                  v.lpRumble1 * 2.65 * (0.85 + 0.65 * v.curRear) +
                    (white - v.lpAir1) * 0.24 * v.curBright +
                    motor * 0.24 * v.curBright
                } else {
                  motor * chug * 0.56 + v.lpRumble1 * 2.15 + (white - v.lpAir1) * 0.12 * chug
                }
              monoSource = tanh(rawFoley * 1.12) * v.curGain * 0.88
            }
          }

          PresentationMode.LUMINOUS_OLED -> {
            val white = v.nextWhite()
            val doppler = v.curDoppler

            if (v.era == AircraftEra.HELICOPTER) {
              // Authentic 3D Helicopter BVI (Blade-Vortex Interaction) "WOP-WOP-WOP" + Turboshaft Whine
              val bladePassHz =
                (when {
                  v.rotorBladeCount <= 2 -> 11.2 // Iconic heavy UH-1 Huey 2-blade wop-wop-wop!
                  v.rotorBladeCount >= 6 -> 19.2 // CH-47 Chinook heavy tandem dual-rotor throb
                  else -> 16.4 // AH-64 Apache / UH-60 Black Hawk crisp 4-blade chop
                } * doppler).coerceIn(7.0, 30.0)

              v.modPhase += bladePassHz / SAMPLE_RATE
              if (v.modPhase >= 1.0) {
                v.modPhase -= 1.0
                val r = v.nextWhite() * 0.5 + 0.5
                v.cycleRough = 0.86 + r * 0.28
              }

              // Sharp asymmetric blade-slap envelope: fast pressure slam + hollow trailing air whoosh
              val slapImpulse = exp(-v.modPhase * 8.2) * (1.0 - exp(-v.modPhase * 92.0)) * 1.85 * v.cycleRough
              val secondaryWash = exp(-v.modPhase * 3.4) * 0.45

              // Low-frequency rotor air-displacement thump (42-115 Hz)
              val thumpCut = (0.030 * (0.65 + 0.75 * v.curBright)).coerceIn(0.018, 0.08)
              v.lpRumble1 += thumpCut * (white - v.lpRumble1)
              v.lpRumble2 += (thumpCut * 0.65) * (v.lpRumble1 - v.lpRumble2)

              val chestSubHz = (48.0 * doppler).coerceIn(28.0, 82.0)
              v.subPhase = (v.subPhase + chestSubHz / SAMPLE_RATE) % 1.0
              val chestBoom = sin(v.subPhase * TWO_PI) * slapImpulse * 0.78

              // Mid-band crisp aerodynamic blade-slap transient (160-420 Hz)
              val slapAirCut = (0.14 * (0.45 + 0.85 * v.curBright)).coerceIn(0.05, 0.25)
              v.lpAir1 += slapAirCut * (white - v.lpAir1)
              val slapCrack = v.lpAir1 * slapImpulse * 2.85

              // Continuous background turboshaft jet-engine whine (subtle realistic mechanical core)
              val turbineHz = (410.0 * doppler).coerceIn(220.0, 680.0)
              v.humPhase = (v.humPhase + turbineHz / SAMPLE_RATE) % 1.0
              val turboshaft =
                (sin(v.humPhase * TWO_PI) * 0.14 + sin(v.humPhase * TWO_PI * 2.0) * 0.06) *
                  (0.35 + 0.65 * v.curBright)

              val downwashFloor = v.lpRumble2 * 3.6 * (0.35 + secondaryWash)
              val rawHeli = tanh((chestBoom + slapCrack + downwashFloor) * 1.15) * 1.12 + turboshaft
              v.hpClean = 0.994 * (v.hpClean + rawHeli - v.prevRaw)
              v.prevRaw = rawHeli

              v.elevHp = 0.84 * (v.elevHp + v.hpClean - v.prevElevIn)
              v.prevElevIn = v.hpClean
              monoSource = (v.hpClean + v.elevHp * (v.curElev - 0.35) * 0.24) * v.curGain
            } else {
              // Era-calibrated realistic fixed-wing engine combustion parameters
              val engineDepthScale =
                when {
                  v.engineCount >= 4 -> 0.80
                  v.engineCount == 2 -> 0.93
                  else -> 1.00
                }
              val isJet = v.era == AircraftEra.COLD_WAR_JET || v.era == AircraftEra.MODERN_STEALTH

              val baseHumHz: Double
              val modRateHz: Double
              val modDepth: Double
              val fmDepth: Double
              val gritDrive: Double
              val rumbleGain: Double
              val humGain: Double
              val rumbleCutoffBase: Double
              val airCutoffBase: Double

              when (v.era) {
                AircraftEra.WWI_BIPLANE -> {
                  baseHumHz = 56.0 * engineDepthScale
                  modRateHz = 21.5
                  modDepth = 0.64
                  fmDepth = 0.055
                  gritDrive = 2.55
                  rumbleGain = 0.88
                  humGain = 0.74
                  rumbleCutoffBase = 0.025
                  airCutoffBase = 0.095
                }
                AircraftEra.WWII_PISTON -> {
                  baseHumHz = 76.0 * engineDepthScale
                  modRateHz = if (v.engineCount >= 4) 30.0 else 36.5
                  modDepth = 0.56
                  fmDepth = 0.048
                  gritDrive = 3.15
                  rumbleGain = 1.10
                  humGain = 0.88
                  rumbleCutoffBase = 0.030
                  airCutoffBase = 0.135
                }
                AircraftEra.COLD_WAR_JET -> {
                  baseHumHz = 104.0 * engineDepthScale
                  modRateHz = 52.0
                  modDepth = 0.42
                  fmDepth = 0.068
                  gritDrive = 3.45
                  rumbleGain = 1.40
                  humGain = 0.64
                  rumbleCutoffBase = 0.036
                  airCutoffBase = 0.175
                }
                AircraftEra.MODERN_STEALTH,
                AircraftEra.HELICOPTER -> {
                  baseHumHz = 118.0 * engineDepthScale
                  modRateHz = 62.0
                  modDepth = 0.38
                  fmDepth = 0.075
                  gritDrive = 3.65
                  rumbleGain = 1.50
                  humGain = 0.60
                  rumbleCutoffBase = 0.040
                  airCutoffBase = 0.200
                }
              }

              // 1. Low-Frequency Rumble Base (40–180 Hz turbulent rumble + Doppler sub-foundation)
              val rumbleCut = (rumbleCutoffBase * (0.60 + 0.90 * v.curBright)).coerceIn(0.014, 0.11)
              v.lpRumble1 += rumbleCut * (white - v.lpRumble1)
              v.lpRumble2 += (rumbleCut * 0.68) * (v.lpRumble1 - v.lpRumble2)

              val subFreq = (baseHumHz * 0.50 * doppler).coerceIn(26.0, 95.0)
              v.subPhase = (v.subPhase + subFreq / SAMPLE_RATE) % 1.0
              val subBody = sin(v.subPhase * TWO_PI)

              val rearRumbleBoost = 1.0 + v.curRear * (if (isJet) 0.90 else 0.36)
              val rumbleBase = tanh((v.lpRumble2 * 4.4 + subBody * 0.48) * rearRumbleBoost) * rumbleGain

              // 2. Gritty, Modulated Harmonic Combustion Hum
              val modFreq = (modRateHz * doppler).coerceIn(10.0, 110.0)
              v.modPhase += modFreq / SAMPLE_RATE
              if (v.modPhase >= 1.0) {
                v.modPhase -= 1.0
                val wRand = v.nextWhite() * 0.5 + 0.5
                v.cycleRough =
                  if (v.era == AircraftEra.WWI_BIPLANE && wRand < 0.08) 0.46 else (0.84 + wRand * 0.32)
              }
              val firePulse = exp(-v.modPhase * 4.6) * (1.0 - exp(-v.modPhase * 46.0))
              val amMod = (1.0 - modDepth) + modDepth * (firePulse * 1.48) * v.cycleRough

              v.lpJitter += 0.024 * (white - v.lpJitter)
              val instHumHz =
                (baseHumHz * doppler * (1.0 + fmDepth * v.lpJitter * 2.2)).coerceIn(32.0, 210.0)
              v.humPhase = (v.humPhase + instHumHz / SAMPLE_RATE) % 1.0
              val p = v.humPhase * TWO_PI
              val saw = 2.0 * v.humPhase - 1.0

              val harmonicCore =
                sin(p) * 0.48 +
                  sin(p * 2.0) * 0.36 +
                  sin(p * 3.0) * 0.22 +
                  sin(p * 4.0) * 0.11 +
                  saw * 0.36

              val gritInput = (harmonicCore + v.lpRumble1 * 0.62) * gritDrive
              val grittyHum = (tanh(gritInput + 0.26) - 0.254) * amMod

              val airCut = (airCutoffBase * (0.26 + 0.94 * v.curBright)).coerceIn(0.020, 0.26)
              v.lpAir1 += airCut * (grittyHum - v.lpAir1)
              v.lpAir2 += (airCut * 0.78) * (v.lpAir1 - v.lpAir2)
              val combustionHum = v.lpAir2 * humGain * (0.86 + 0.42 * v.curRear)

              val jetAfterburnerGrit =
                if (isJet) {
                  val shockGrit = (v.lpRumble1 * v.lpRumble1 * v.lpRumble1) * 5.2
                  shockGrit * (0.25 + 0.75 * v.curRear) * v.curBright
                } else {
                  0.0
                }

              val raw = rumbleBase + combustionHum + jetAfterburnerGrit
              v.hpClean = 0.995 * (v.hpClean + raw - v.prevRaw)
              v.prevRaw = raw

              // 3. Elevation Pinna Cue (subtle overhead air clarity vs. grounded low-horizon warmth)
              v.elevHp = 0.84 * (v.elevHp + v.hpClean - v.prevElevIn)
              v.prevElevIn = v.hpClean
              monoSource = (v.hpClean + v.elevHp * (v.curElev - 0.35) * 0.26) * v.curGain
            }
          }
        }

        // Spinout engine sputter & descending stall-whine modulation right before mid-air breakup
        v.curSpinout += (v.targetSpinout - v.curSpinout) * 0.0035
        val monoOut =
          if (v.curSpinout > 0.01) {
            val sputterHz = 7.5 + v.curSpinout * 11.5
            v.sputterPhase = (v.sputterPhase + TWO_PI * sputterHz / SAMPLE_RATE) % TWO_PI
            val cough = if (sin(v.sputterPhase) > -0.15) 1.0 else (1.0 - v.curSpinout * 0.72)
            val whineHz = 460.0 - v.curSpinout * 270.0
            val whine = sin(v.humPhase * (whineHz / 110.0)) * 0.22 * v.curSpinout * v.curGain
            monoSource * cough + whine
          } else {
            monoSource
          }

        // 4. Full 3D Binaural ITD (Interaural Time Difference) + Contralateral Head-Shadow ILD
        v.itdBuf[v.itdWrite] = monoOut
        val az = v.curAzimuth // -1 left .. +1 right
        val absAz = abs(az)
        val itdDelay = absAz * MAX_ITD_SAMPLES
        val delayL = if (az > 0.0) itdDelay else 0.0
        val delayR = if (az < 0.0) itdDelay else 0.0

        val rawEarL = readFractional(v.itdBuf, v.itdWrite, delayL)
        val rawEarR = readFractional(v.itdBuf, v.itdWrite, delayR)
        v.itdWrite = (v.itdWrite + 1) % ITD_BUF_SIZE

        // Head shadow darkens high frequencies on the contralateral (far) ear realistically
        val shadowStrength =
          when (mode) {
            PresentationMode.RETRO_8BIT -> 0.45
            PresentationMode.RETRO_16BIT -> 0.62
            PresentationMode.PIXEL_ALCHEMY -> 0.56
            PresentationMode.LUMINOUS_OLED -> 0.80
          }
        val alphaL = if (az > 0.0) (1.0 - absAz * shadowStrength).coerceIn(0.18, 1.0) else 1.0
        val alphaR = if (az < 0.0) (1.0 - absAz * shadowStrength).coerceIn(0.18, 1.0) else 1.0
        v.shadowL += alphaL * (rawEarL - v.shadowL)
        v.shadowR += alphaR * (rawEarR - v.shadowR)

        // Realistic outdoor ILD (diffraction keeps far ear audible at ~0.34 minimum, never hollow)
        val gainL = if (az > 0.0) (1.0 - absAz * 0.66) else (0.92 + absAz * 0.14)
        val gainR = if (az < 0.0) (1.0 - absAz * 0.66) else (0.92 + absAz * 0.14)

        val earL = v.shadowL * gainL
        val earR = v.shadowR * gainR
        dryL += earL
        dryR += earR

        // Send cross-decorrelated outdoor sky/water reflection proportional to 3D distance
        val reflAmt =
          when (mode) {
            PresentationMode.RETRO_8BIT -> 0.05
            PresentationMode.RETRO_16BIT -> (0.11 + v.curDist * 0.14).coerceIn(0.11, 0.26)
            PresentationMode.PIXEL_ALCHEMY -> (0.09 + v.curDist * 0.12).coerceIn(0.09, 0.22)
            PresentationMode.LUMINOUS_OLED -> (0.16 + v.curDist * 0.24).coerceIn(0.16, 0.42)
          }
        reflSendL += earR * reflAmt
        reflSendR += earL * reflAmt
      }

      // 5. Outdoor Lakefront 3D Early Ground/Water Reflection (decorrelated 16ms L / 24ms R taps)
      reflBufL[reflWrite] = reflSendL
      reflBufR[reflWrite] = reflSendR
      val tapL = reflBufL[(reflWrite - 709 + REFL_BUF_SIZE) % REFL_BUF_SIZE]
      val tapR = reflBufR[(reflWrite - 1063 + REFL_BUF_SIZE) % REFL_BUF_SIZE]
      reflWrite = (reflWrite + 1) % REFL_BUF_SIZE

      reflLpL += 0.11 * (tapL - reflLpL)
      reflLpR += 0.11 * (tapR - reflLpR)

      val reflWet =
        when (presentationMode) {
          PresentationMode.RETRO_8BIT -> 0.15
          PresentationMode.RETRO_16BIT -> 0.34
          PresentationMode.PIXEL_ALCHEMY -> 0.28
          PresentationMode.LUMINOUS_OLED -> 0.55
        }
      val mixL = dryL + reflLpL * reflWet
      val mixR = dryR + reflLpR * reflWet

      val sampleL = (tanh(mixL * 0.90) * 30200.0).toInt().coerceIn(-32767, 32767).toShort()
      val sampleR = (tanh(mixR * 0.90) * 30200.0).toInt().coerceIn(-32767, 32767).toShort()
      out[frame * 2] = sampleL
      out[frame * 2 + 1] = sampleR
    }
    return anySignal
  }

  private fun readFractional(buf: DoubleArray, writeIdx: Int, delaySamples: Double): Double {
    if (delaySamples <= 0.001) return buf[writeIdx]
    val intDelay = delaySamples.toInt()
    val frac = delaySamples - intDelay
    val idx0 = (writeIdx - intDelay + ITD_BUF_SIZE) % ITD_BUF_SIZE
    val idx1 = (idx0 - 1 + ITD_BUF_SIZE) % ITD_BUF_SIZE
    return buf[idx0] + (buf[idx1] - buf[idx0]) * frac
  }

  private fun ensureTrackReady(): AudioTrack? {
    val existing = audioTrack
    if (existing != null && existing.state == AudioTrack.STATE_INITIALIZED) {
      return existing
    }
    releaseTrack()
    return try {
      val minBytes =
        AudioTrack.getMinBufferSize(
          SAMPLE_RATE,
          AudioFormat.CHANNEL_OUT_STEREO,
          AudioFormat.ENCODING_PCM_16BIT,
        )
      if (minBytes <= 0) return null
      val bufferBytes = maxOf(minBytes, CHUNK_FRAMES * 4 * 4)

      val track =
        AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_GAME)
              .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
              .build(),
          )
          .setAudioFormat(
            AudioFormat.Builder()
              .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
              .setSampleRate(SAMPLE_RATE)
              .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
              .build(),
          )
          .setBufferSizeInBytes(bufferBytes)
          .setTransferMode(AudioTrack.MODE_STREAM)
          .build()

      if (track.state != AudioTrack.STATE_INITIALIZED) {
        track.release()
        null
      } else {
        audioTrack = track
        track
      }
    } catch (_: Throwable) {
      null
    }
  }

  private fun pauseTrackCleanlyLocked() {
    runCatching {
      audioTrack?.let { track ->
        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
          track.pause()
        }
      }
    }
  }

  private fun releaseTrack() {
    runCatching {
      audioTrack?.let { track ->
        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
          track.pause()
          track.flush()
        }
        track.release()
      }
    }
    audioTrack = null
  }
}
