package com.example.pyro

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 28-voice 44.1 kHz True 3D Binaural Pyrotechnic Audio Mixer backed by in-memory PCM stems and
 * streaming stereo AudioTrack.
 *
 * Spatializes every firework detonation, sub-shell, crossette split, Dragon-Egg crackle storm,
 * whistle, and hummer in 3D space (x, y, z):
 * - Interaural Time Difference (ITD) fractional ear delay (~0.62 ms max)
 * - Contralateral acoustic head-shadow low-pass filtering + natural outdoor ILD
 * - Sky-elevation pinna clarity cue (overhead zenith vs. low horizon)
 * - 3D depth atmospheric air-absorption & stereo-decorrelated lakefront reflection bloom
 */
class PyroAudioEngine(@Suppress("UNUSED_PARAMETER") context: Context) {
  companion object {
    private const val SAMPLE_RATE = PyroAudioSynth.SAMPLE_RATE
    private const val MAX_VOICES = 28
    private const val CHUNK_FRAMES = 512
    private const val MAX_ITD_SAMPLES = 27.5f // ~0.625 ms spherical-head ITD at 44.1 kHz
    private const val REFL_BUF_SIZE = 4096 // ~92 ms stereo-decorrelated outdoor sky reflection
    private const val DRAIN_SILENT_CHUNKS = 5
  }

  private class SpatialVoice {
    var active: Boolean = false
    var samples: ShortArray = EMPTY_PCM
    var pos: Double = 0.0
    var rate: Double = 1.0
    var volume: Double = 0.0
    var priority: Int = 1

    // 3D Binaural ear timing, ILD, head-shadow, elevation, and distance-absorption coefficients
    var delayLeftSamples: Double = 0.0
    var delayRightSamples: Double = 0.0
    var gainL: Double = 0.85
    var gainR: Double = 0.85
    var shadowAlphaL: Double = 1.0
    var shadowAlphaR: Double = 1.0
    var airAlpha: Double = 1.0
    var elevBright: Double = 0.0
    var reflSend: Double = 0.24

    // Per-voice filter states
    var airLp: Double = 0.0
    var elevHp: Double = 0.0
    var prevElevIn: Double = 0.0
    var shadowLpL: Double = 0.0
    var shadowLpR: Double = 0.0
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val rng = Random(System.nanoTime())
  private val mixLock = Object()

  private val voices = Array(MAX_VOICES) { SpatialVoice() }
  private val reflBufL = DoubleArray(REFL_BUF_SIZE)
  private val reflBufR = DoubleArray(REFL_BUF_SIZE)
  private var reflWrite = 0
  private var reflLpL = 0.0
  private var reflLpR = 0.0
  private var silentDrainRemaining = 0

  @Volatile private var smallAerialPcm: ShortArray? = null
  @Volatile private var softSkyPcm: ShortArray? = null
  @Volatile private var mediumBoomPcm: ShortArray? = null
  @Volatile private var heavyBoomPcm: ShortArray? = null
  @Volatile private var saluteReportPcm: ShortArray? = null
  @Volatile private var metallicFlitterPcm: ShortArray? = null
  @Volatile private var charcoalRainPcm: ShortArray? = null
  @Volatile private var whistleScreamerPcm: ShortArray? = null
  @Volatile private var hummerBuzzPcm: ShortArray? = null
  @Volatile private var crackleStormPcm: ShortArray? = null
  @Volatile private var crossetteSnapPcm: ShortArray? = null

  @Volatile private var activeVoiceCount: Int = 0
  @Volatile private var isReleased: Boolean = false
  @Volatile private var isPaused: Boolean = false

  private var lastCrackleMs: Long = 0L
  private var lastCrossetteMs: Long = 0L
  private var lastSubBreakMs: Long = 0L

  private var audioTrack: AudioTrack? = null
  private val audioThread: Thread

  init {
    scope.launch { synthesizeStems() }
    audioThread =
      Thread({ runMixerLoop() }, "PyroFireworks3DAudio").apply {
        isDaemon = true
        start()
      }
  }

  private fun synthesizeStems() {
    try {
      // Core aerial breaks synthesize first so immediate taps are audible within milliseconds
      mediumBoomPcm = PyroAudioSynth.synthMediumAerialBoom()
      heavyBoomPcm = PyroAudioSynth.synthHeavyFestivalBoom()
      smallAerialPcm = PyroAudioSynth.synthSmallAerialBreak()
      softSkyPcm = PyroAudioSynth.synthSoftSkyBreak()
      saluteReportPcm = PyroAudioSynth.synthSaluteReport()
      crackleStormPcm = PyroAudioSynth.synthGranularCrackleStorm()
      crossetteSnapPcm = PyroAudioSynth.synthCrossetteAerialSnap()
      metallicFlitterPcm = PyroAudioSynth.synthMetallicFlitter()
      charcoalRainPcm = PyroAudioSynth.synthCharcoalRainWash()
      whistleScreamerPcm = PyroAudioSynth.synthWhistleScreamer()
      hummerBuzzPcm = PyroAudioSynth.synthHummerBuzz()
    } catch (_: Throwable) {
      // Stay gracefully silent if initialization fails
    }
  }

  /** Plays a modular firework detonation localized in full 3D sky coordinates (xNorm, yNorm, zDepth). */
  fun playShellDetonation(
    xNorm: Float,
    yNorm: Float,
    zDepth: Float,
    sig: AcousticSignature,
    isRapidBarrage: Boolean,
  ) {
    if (isReleased || isPaused) return

    val barrageAtten = if (isRapidBarrage) 0.56f else 1.0f
    val jitter = (rng.nextFloat() - 0.5f) * 0.08f
    val basePitch = (1.24f - sig.shellMass * 0.46f + jitter).coerceIn(0.74f, 1.32f)

    // 1. Primary Lakefront Aerial Break Composition in 3D Space
    if (sig.isSalute) {
      saluteReportPcm?.let { pcm ->
        play3D(
          pcm = pcm,
          xNorm = xNorm,
          yNorm = yNorm,
          zDepth = (zDepth * 0.7f).coerceIn(0f, 1f),
          volume = (0.98f * barrageAtten).coerceIn(0.28f, 1.0f),
          priority = 4,
          rate = (0.94f + jitter).coerceIn(0.86f, 1.04f),
        )
      }
    } else {
      val e = sig.breakEnergy
      val masterVol = (0.44f + 0.54f * e) * barrageAtten

      if (sig.isSoftBreak) {
        softSkyPcm?.let { pcm ->
          play3D(pcm, xNorm, yNorm, zDepth, (masterVol * 0.94f).coerceIn(0.20f, 0.85f), 2, basePitch)
        }
        if (e < 0.28f) {
          smallAerialPcm?.let { pcm ->
            play3D(pcm, xNorm, yNorm, zDepth, masterVol * 0.48f, 1, (basePitch * 1.04f).coerceAtMost(1.32f))
          }
        }
      } else {
        val smallWeight =
          when {
            e <= 0.20f -> 1.0f
            e < 0.36f -> 1.0f - (e - 0.20f) / 0.16f
            else -> 0.0f
          }
        val medWeight =
          when {
            e < 0.18f -> 0.0f
            e < 0.34f -> (e - 0.18f) / 0.16f
            e <= 0.62f -> 1.0f
            e < 0.86f -> 1.0f - (e - 0.62f) / 0.24f * 0.72f
            else -> 0.28f
          }
        val heavyWeight =
          when {
            e <= 0.48f -> 0.0f
            e < 0.76f -> (e - 0.48f) / 0.28f
            else -> 1.0f
          }

        if (smallWeight > 0.05f) {
          smallAerialPcm?.let { pcm ->
            play3D(pcm, xNorm, yNorm, zDepth, masterVol * smallWeight * 0.92f, 2, (basePitch * 1.03f).coerceAtMost(1.32f))
          }
        }
        if (medWeight > 0.05f) {
          mediumBoomPcm?.let { pcm ->
            play3D(pcm, xNorm, yNorm, zDepth, masterVol * medWeight * 0.95f, 2, basePitch)
          }
        }
        if (heavyWeight > 0.05f) {
          heavyBoomPcm?.let { pcm ->
            play3D(pcm, xNorm, yNorm, zDepth, masterVol * heavyWeight * 0.98f, 3, (basePitch * 0.95f).coerceIn(0.74f, 1.06f))
          }
        }
      }
    }

    // 2. Material-Coupled Sparkle & Rain Texture Layer
    if (!isRapidBarrage || rng.nextFloat() < 0.42f) {
      val texVol = (0.16f + 0.42f * sig.trailDensity) * barrageAtten
      when (sig.materialTexture) {
        MaterialAcousticTexture.METALLIC_FLITTER -> {
          metallicFlitterPcm?.let { pcm ->
            val pitch = (1.14f - sig.shellMass * 0.24f + jitter).coerceIn(0.86f, 1.28f)
            play3D(pcm, xNorm, yNorm, zDepth, texVol * 0.84f, 1, pitch)
          }
        }
        MaterialAcousticTexture.CHARCOAL_CURTAIN -> {
          charcoalRainPcm?.let { pcm ->
            val pitch = (1.10f - sig.shellMass * 0.26f + jitter).coerceIn(0.80f, 1.20f)
            play3D(pcm, xNorm, yNorm, zDepth, texVol * 0.92f, 1, pitch)
          }
        }
        MaterialAcousticTexture.STROBE_SHIMMER -> {
          if (sig.shellMass > 0.25f) {
            metallicFlitterPcm?.let { pcm ->
              play3D(pcm, xNorm, yNorm, zDepth, texVol * 0.46f, 1, 1.18f)
            }
          }
        }
        MaterialAcousticTexture.CRACKLE_PRIMED -> {
          if (sig.shellMass > 0.22f) {
            crackleStormPcm?.let { pcm ->
              play3D(pcm, xNorm, yNorm, zDepth, texVol * 0.65f, 1, 1.05f + jitter)
            }
          }
        }
        MaterialAcousticTexture.CLEAN_SALT -> Unit
      }
    }

    // 3. Kinetic Structure Layer (Whistles / Hummers / Ghost Whoosh)
    when (sig.kineticLayer) {
      KineticAcousticLayer.WHISTLE_SWARM -> {
        whistleScreamerPcm?.let { pcm ->
          val wVol = (0.30f + 0.40f * sig.shellMass) * barrageAtten
          val wPitch = (1.16f - sig.shellMass * 0.28f + jitter).coerceIn(0.84f, 1.28f)
          play3D(pcm, xNorm, yNorm, zDepth, wVol, 2, wPitch)
        }
      }
      KineticAcousticLayer.HUMMER_SPIN -> {
        hummerBuzzPcm?.let { pcm ->
          val hVol = (0.32f + 0.40f * sig.shellMass) * barrageAtten
          val hPitch = (1.16f - sig.shellMass * 0.26f + jitter).coerceIn(0.82f, 1.26f)
          play3D(pcm, xNorm, yNorm, zDepth, hVol, 2, hPitch)
        }
      }
      KineticAcousticLayer.GHOST_WHOOSH -> {
        charcoalRainPcm?.let { pcm ->
          play3D(pcm, xNorm, yNorm, zDepth, 0.28f * barrageAtten, 1, 1.16f)
        }
      }
      KineticAcousticLayer.LEAF_FLUTTER,
      KineticAcousticLayer.NONE -> Unit
    }
  }

  fun playSubShellBreak(xNorm: Float, yNorm: Float, zDepth: Float, subMass: Float) {
    if (isReleased || isPaused) return
    val now = SystemClock.uptimeMillis()
    if (now - lastSubBreakMs < 40L) return
    lastSubBreakMs = now

    val clamped = subMass.coerceIn(0.12f, 1.0f)
    val pitch = (1.22f - clamped * 0.34f + (rng.nextFloat() - 0.5f) * 0.10f).coerceIn(0.86f, 1.30f)
    val vol = (0.30f + 0.40f * clamped).coerceIn(0.22f, 0.72f)
    val pcm = if (clamped < 0.44f) smallAerialPcm else mediumBoomPcm
    if (pcm != null) {
      play3D(pcm, xNorm, yNorm, zDepth, vol, 1, pitch)
    }
  }

  fun playCrackle(xNorm: Float, yNorm: Float, zDepth: Float, intensity: Float) {
    if (isReleased || isPaused) return
    val pcm = crackleStormPcm ?: return
    val now = SystemClock.uptimeMillis()
    if (now - lastCrackleMs < 135L) return
    lastCrackleMs = now

    val vol = (0.36f + 0.34f * intensity).coerceIn(0.24f, 0.74f)
    val pitch = 0.88f + rng.nextFloat() * 0.28f
    play3D(pcm, xNorm, yNorm, zDepth, vol, 2, pitch)
  }

  fun playCrossetteSplit(xNorm: Float, yNorm: Float, zDepth: Float, intensity: Float) {
    if (isReleased || isPaused) return
    val pcm = crossetteSnapPcm ?: return
    val now = SystemClock.uptimeMillis()
    if (now - lastCrossetteMs < 56L) return
    lastCrossetteMs = now

    val vol = (0.34f + 0.28f * intensity).coerceIn(0.22f, 0.68f)
    val pitch = 0.90f + rng.nextFloat() * 0.26f
    play3D(pcm, xNorm, yNorm, zDepth, vol, 1, pitch)
  }

  fun pause() {
    isPaused = true
    synchronized(mixLock) {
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
    synchronized(mixLock) {
      if (activeVoiceCount > 0) {
        mixLock.notifyAll()
      }
    }
  }

  fun release() {
    if (isReleased) return
    isReleased = true
    isPaused = true
    scope.cancel()
    synchronized(mixLock) {
      for (v in voices) v.active = false
      activeVoiceCount = 0
      mixLock.notifyAll()
    }
    runCatching { audioThread.join(250L) }
    releaseTrack()
  }

  /** Allocates a 3D binaural voice from the 28-voice pool with ITD, head-shadow, elevation, and depth. */
  private fun play3D(
    pcm: ShortArray,
    xNorm: Float,
    yNorm: Float,
    zDepth: Float,
    volume: Float,
    priority: Int,
    rate: Float,
  ) {
    if (pcm.isEmpty() || isReleased || isPaused) return

    val cx = xNorm.coerceIn(0f, 1f)
    val cy = yNorm.coerceIn(0f, 1f)
    val cz = zDepth.coerceIn(0f, 1f)

    // 3D Spherical Listener Geometry
    val azX = (cx - 0.5f) * 2.0f // -1 left .. +1 right
    val elevY = (1.0f - cy).coerceIn(0.05f, 0.98f) // 0 horizon .. 1 overhead zenith
    val fwdZ = 0.48f + cz * 0.85f
    val dist3D = sqrt(azX * azX + elevY * elevY * 0.35f + fwdZ * fwdZ).coerceAtLeast(0.35f)
    val sinAz = (azX / sqrt(azX * azX + fwdZ * fwdZ)).coerceIn(-0.96f, 0.96f)
    val absAz = abs(sinAz)

    // Woodworth ITD (near ear = 0 delay, far ear = up to 27.5 samples / 0.625 ms)
    val itdSamples = (absAz * MAX_ITD_SAMPLES).toDouble()
    val delayL = if (sinAz > 0f) itdSamples else 0.0
    val delayR = if (sinAz < 0f) itdSamples else 0.0

    // Contralateral head-shadow low-pass + realistic outdoor diffraction ILD
    val shadowAlphaL = if (sinAz > 0f) (1.0 - absAz * 0.78).coerceIn(0.20, 1.0) else 1.0
    val shadowAlphaR = if (sinAz < 0f) (1.0 - absAz * 0.78).coerceIn(0.20, 1.0) else 1.0
    val gainL = if (sinAz > 0f) (1.0 - absAz * 0.62) else (0.94 + absAz * 0.12)
    val gainR = if (sinAz < 0f) (1.0 - absAz * 0.62) else (0.94 + absAz * 0.12)

    // 3D distance attenuation, atmospheric air-absorption, and outdoor lakefront reflection mix
    val distAtten = (0.76f / (dist3D + 0.12f)).coerceIn(0.45f, 1.10f)
    val airAlpha = (1.0 - cz * 0.52).coerceIn(0.38, 1.0)
    val elevBright = ((elevY - 0.42f) * 0.28f).toDouble()
    val reflSend = (0.18 + cz * 0.28).coerceIn(0.18, 0.46)

    synchronized(mixLock) {
      // Pick first idle slot, or steal lowest-priority oldest voice
      var target: SpatialVoice? = null
      for (v in voices) {
        if (!v.active) {
          target = v
          break
        }
      }
      if (target == null) {
        var bestVictim = voices[0]
        for (i in 1 until MAX_VOICES) {
          val candidate = voices[i]
          if (
            candidate.priority < bestVictim.priority ||
              (candidate.priority == bestVictim.priority && candidate.pos > bestVictim.pos)
          ) {
            bestVictim = candidate
          }
        }
        target = bestVictim
      }

      target.active = true
      target.samples = pcm
      target.pos = 0.0
      target.rate = rate.toDouble().coerceIn(0.55, 1.65)
      target.volume = (volume * distAtten).toDouble().coerceIn(0.02, 1.05)
      target.priority = priority
      target.delayLeftSamples = delayL
      target.delayRightSamples = delayR
      target.gainL = gainL
      target.gainR = gainR
      target.shadowAlphaL = shadowAlphaL
      target.shadowAlphaR = shadowAlphaR
      target.airAlpha = airAlpha
      target.elevBright = elevBright
      target.reflSend = reflSend
      target.airLp = 0.0
      target.elevHp = 0.0
      target.prevElevIn = 0.0
      target.shadowLpL = 0.0
      target.shadowLpR = 0.0

      activeVoiceCount = countActiveLocked()
      mixLock.notifyAll()
    }
  }

  private fun runMixerLoop() {
    runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
    val pcmBuffer = ShortArray(CHUNK_FRAMES * 2)

    while (!isReleased) {
      synchronized(mixLock) {
        while (!isReleased && (isPaused || (activeVoiceCount <= 0 && silentDrainRemaining <= 0))) {
          pauseTrackCleanlyLocked()
          try {
            mixLock.wait(250L)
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

      val hasActiveAudio = mixStereoChunk3D(pcmBuffer)
      if (hasActiveAudio) {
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

  private fun mixStereoChunk3D(out: ShortArray): Boolean {
    var anyActive = false

    synchronized(mixLock) {
      for (frame in 0 until CHUNK_FRAMES) {
        var dryL = 0.0
        var dryR = 0.0
        var sendL = 0.0
        var sendR = 0.0

        for (vi in 0 until MAX_VOICES) {
          val v = voices[vi]
          if (!v.active) continue

          val buf = v.samples
          val len = buf.size
          val maxPos = len + MAX_ITD_SAMPLES.toDouble()
          if (v.pos >= maxPos) {
            v.active = false
            continue
          }
          anyActive = true

          // Sample both ears directly from PCM at fractional ITD offset (zero extra delay memory!)
          val rawL = sampleLinear(buf, v.pos - v.delayLeftSamples)
          val rawR = sampleLinear(buf, v.pos - v.delayRightSamples)
          v.pos += v.rate

          // 3D depth atmospheric air-absorption & overhead elevation clarity
          val monoApprox = (rawL + rawR) * 0.5
          v.airLp += v.airAlpha * (monoApprox - v.airLp)
          val depthDelta = v.airLp - monoApprox

          val dL = rawL + depthDelta
          val dR = rawR + depthDelta

          v.elevHp = 0.84 * (v.elevHp + monoApprox - v.prevElevIn)
          v.prevElevIn = monoApprox
          val elevAccent = v.elevHp * v.elevBright

          // Contralateral head-shadow low-pass per ear
          v.shadowLpL += v.shadowAlphaL * ((dL + elevAccent) - v.shadowLpL)
          v.shadowLpR += v.shadowAlphaR * ((dR + elevAccent) - v.shadowLpR)

          val earL = v.shadowLpL * v.gainL * v.volume
          val earR = v.shadowLpR * v.gainR * v.volume

          dryL += earL
          dryR += earR
          // Cross-ear outdoor lakefront 3D early sky reflection
          sendL += earR * v.reflSend
          sendR += earL * v.reflSend
        }

        // Stereo-decorrelated lakefront 3D sky reflection (29 ms L / 43 ms R)
        reflBufL[reflWrite] = sendL
        reflBufR[reflWrite] = sendR
        val tapL = reflBufL[(reflWrite - 1279 + REFL_BUF_SIZE) % REFL_BUF_SIZE]
        val tapR = reflBufR[(reflWrite - 1889 + REFL_BUF_SIZE) % REFL_BUF_SIZE]
        reflWrite = (reflWrite + 1) % REFL_BUF_SIZE

        reflLpL += 0.14 * (tapL - reflLpL)
        reflLpR += 0.14 * (tapR - reflLpR)

        val mixL = dryL + reflLpL * 0.42
        val mixR = dryR + reflLpR * 0.42

        out[frame * 2] = (tanh(mixL * 0.92) * 31000.0).toInt().coerceIn(-32767, 32767).toShort()
        out[frame * 2 + 1] = (tanh(mixR * 0.92) * 31000.0).toInt().coerceIn(-32767, 32767).toShort()
      }

      activeVoiceCount = countActiveLocked()
    }

    return anyActive
  }

  private fun sampleLinear(buf: ShortArray, pos: Double): Double {
    if (pos < 0.0) return 0.0
    val idx = pos.toInt()
    if (idx >= buf.size) return 0.0
    val s0 = buf[idx].toDouble() / 32768.0
    val nextIdx = idx + 1
    if (nextIdx >= buf.size) return s0 * (1.0 - (pos - idx))
    val s1 = buf[nextIdx].toDouble() / 32768.0
    return s0 + (s1 - s0) * (pos - idx)
  }

  private fun countActiveLocked(): Int {
    var n = 0
    for (v in voices) {
      if (v.active) n++
    }
    return n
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

private val EMPTY_PCM = ShortArray(0)
