package com.example.pyro

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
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
  var formationSize: Int = 1
  var dopplerRatio: Float = 1.0f
  var proximityGain: Float = 0.0f
  var azimuthSin: Float = 0.0f // -1.0 = hard left, 0.0 = front/overhead, +1.0 = hard right
  var elevationNorm: Float = 0.5f // 0.0 = low horizon, 1.0 = high overhead zenith
  var distance3D: Float = 0.5f // 3D slant distance from listener
  var brightness: Float = 0.5f // 0..1 atmospheric air-absorption openness
  var rearExhaust: Float = 0.0f // 0..1 rear-hemisphere exhaust cone emphasis
  var voiceId: Int = 0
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

    // Latched chunk targets
    var targetActive: Boolean = false
    var targetDoppler: Double = 1.0
    var targetGain: Double = 0.0
    var targetAzimuth: Double = 0.0
    var targetElev: Double = 0.5
    var targetDist: Double = 0.5
    var targetBright: Double = 0.5
    var targetRear: Double = 0.0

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

    var rngState: Int = if (seed == 0) 0x51A7F3 else seed

    fun nextWhite(): Double {
      var x = rngState
      x = x xor (x shl 13)
      x = x xor (x ushr 17)
      x = x xor (x shl 5)
      rngState = x
      return (x.toDouble() / 2147483648.0)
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
          dst.formationSize = src.formationSize
          dst.dopplerRatio = src.dopplerRatio
          dst.proximityGain = src.proximityGain
          dst.azimuthSin = src.azimuthSin
          dst.elevationNorm = src.elevationNorm
          dst.distance3D = src.distance3D
          dst.brightness = src.brightness
          dst.rearExhaust = src.rearExhaust
          dst.voiceId = src.voiceId
          anyActive = true
        } else {
          dst.active = false
          dst.proximityGain = 0f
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
          v.targetDoppler = src.dopplerRatio.toDouble().coerceIn(0.62, 1.48)
          v.targetGain = (src.proximityGain.toDouble() * formScale).coerceIn(0.0, 1.0)
          v.targetAzimuth = src.azimuthSin.toDouble().coerceIn(-0.96, 0.96)
          v.targetElev = src.elevationNorm.toDouble().coerceIn(0.05, 0.98)
          v.targetDist = src.distance3D.toDouble().coerceIn(0.14, 2.0)
          v.targetBright = src.brightness.toDouble().coerceIn(0.08, 1.0)
          v.targetRear = src.rearExhaust.toDouble().coerceIn(0.0, 1.0)

          if (isNewVoice) {
            v.assignedVoiceId = src.voiceId
            v.curDoppler = v.targetDoppler
            v.curAzimuth = v.targetAzimuth
            v.curElev = v.targetElev
            v.curDist = v.targetDist
            v.curBright = v.targetBright
            v.curRear = v.targetRear
            if (v.curGain < 0.002) {
              v.resetFilters()
            }
          }
        } else {
          v.targetActive = false
          v.targetGain = 0.0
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

        // Era-calibrated engine combustion parameters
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
          AircraftEra.MODERN_STEALTH -> {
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

        val white = v.nextWhite()
        val doppler = v.curDoppler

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
        val monoSource = (v.hpClean + v.elevHp * (v.curElev - 0.35) * 0.26) * v.curGain

        // 4. Full 3D Binaural ITD (Interaural Time Difference) + Contralateral Head-Shadow ILD
        v.itdBuf[v.itdWrite] = monoSource
        val az = v.curAzimuth // -1 left .. +1 right
        val absAz = abs(az)
        val itdDelay = absAz * MAX_ITD_SAMPLES
        val delayL = if (az > 0.0) itdDelay else 0.0
        val delayR = if (az < 0.0) itdDelay else 0.0

        val rawEarL = readFractional(v.itdBuf, v.itdWrite, delayL)
        val rawEarR = readFractional(v.itdBuf, v.itdWrite, delayR)
        v.itdWrite = (v.itdWrite + 1) % ITD_BUF_SIZE

        // Head shadow darkens high frequencies on the contralateral (far) ear realistically
        val alphaL = if (az > 0.0) (1.0 - absAz * 0.80).coerceIn(0.18, 1.0) else 1.0
        val alphaR = if (az < 0.0) (1.0 - absAz * 0.80).coerceIn(0.18, 1.0) else 1.0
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
        val reflAmt = (0.16 + (v.curDist * 0.24)).coerceIn(0.16, 0.42)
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

      val mixL = dryL + reflLpL * 0.55
      val mixR = dryR + reflLpR * 0.55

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
