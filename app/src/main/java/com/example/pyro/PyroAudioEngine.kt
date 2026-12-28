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

    /**
     * Physical speed-of-sound flash-to-boom propagation delay derived from 3D sky depth (zDepth).
     * Foreground shells boom nearly instantaneously (~14 ms); deep distant shells arrive ~155 ms
     * after the visual flash, shared identically by audio and haptic engines.
     */
    fun computeSpeedOfSoundDelayMs(zDepth: Float, isRapidBarrage: Boolean): Long {
      val clamped = zDepth.coerceIn(0.05f, 1.0f)
      return if (isRapidBarrage) {
        (8f + clamped * 36f).toLong()
      } else {
        (14f + clamped * clamped * 165f).toLong()
      }
    }
  }

  private class SpatialVoice {
    var active: Boolean = false
    var samples: ShortArray = EMPTY_PCM
    var pos: Double = 0.0
    var rate: Double = 1.0
    var volume: Double = 0.0
    var priority: Int = 1
    var startDelaySamples: Int = 0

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
  @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
  private val mixLock = Object()

  private val voices = Array(MAX_VOICES) { SpatialVoice() }
  private val reflBufL = DoubleArray(REFL_BUF_SIZE)
  private val reflBufR = DoubleArray(REFL_BUF_SIZE)
  private var reflWrite = 0
  private var reflLpL = 0.0
  private var reflLpR = 0.0
  private var silentDrainRemaining = 0

  private class StemBank {
    @Volatile var smallAerial: ShortArray? = null
    @Volatile var softSky: ShortArray? = null
    @Volatile var mediumBoom: ShortArray? = null
    @Volatile var heavyBoom: ShortArray? = null
    @Volatile var saluteReport: ShortArray? = null
    @Volatile var metallicFlitter: ShortArray? = null
    @Volatile var charcoalRain: ShortArray? = null
    @Volatile var whistleScreamer: ShortArray? = null
    @Volatile var hummerBuzz: ShortArray? = null
    @Volatile var crackleStorm: ShortArray? = null
    @Volatile var crossetteSnap: ShortArray? = null
    @Volatile var mortarThump: ShortArray? = null
    @Volatile var risingWhoosh: ShortArray? = null
  }

  private val realisticBank = StemBank()
  private val retroBank = StemBank()
  private val retro16Bank = StemBank()
  private val alchemyBank = StemBank()
  @Volatile private var retroModeChimePcm: ShortArray? = null
  @Volatile private var retro16ModeChimePcm: ShortArray? = null
  @Volatile private var alchemyModeChimePcm: ShortArray? = null
  @Volatile private var luminousModeChimePcm: ShortArray? = null
  @Volatile private var alchemyVoidSweepPcm: ShortArray? = null
  @Volatile private var alchemyChainPopPcm: ShortArray? = null
  @Volatile private var alchemySteamHissPcm: ShortArray? = null
  @Volatile private var alchemyAcidFizzPcm: ShortArray? = null
  @Volatile private var alchemyFireCracklePcm: ShortArray? = null
  @Volatile private var alchemyLiquidSplashPcm: ShortArray? = null

  @Volatile private var presentationMode: PresentationMode = PresentationMode.LUMINOUS_OLED
  @Volatile private var activeVoiceCount: Int = 0
  @Volatile private var isReleased: Boolean = false
  @Volatile private var isPaused: Boolean = false

  private var lastCrackleMs: Long = 0L
  private var lastCrossetteMs: Long = 0L
  private var lastSubBreakMs: Long = 0L
  private var lastChainPopMs: Long = 0L
  private var lastSteamHissMs: Long = 0L
  private var lastAcidFizzMs: Long = 0L
  private var lastFireCrackleMs: Long = 0L
  private var lastSplashMs: Long = 0L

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

  /** Cleanly switches the active audio stem bank and spatial acoustic character to match [mode]. */
  fun setPresentationMode(mode: PresentationMode) {
    if (presentationMode == mode) return
    presentationMode = mode
    synchronized(mixLock) {
      for (v in voices) {
        v.active = false
      }
      reflBufL.fill(0.0)
      reflBufR.fill(0.0)
      reflLpL = 0.0
      reflLpR = 0.0
      activeVoiceCount = 0
    }
  }

  /** Plays a localized mode-switch stinger originating from the top-right corner trigger. */
  fun playModeSwitchChime(mode: PresentationMode) {
    if (isReleased || isPaused) return
    val pcm =
      when (mode) {
        PresentationMode.RETRO_8BIT -> retroModeChimePcm
        PresentationMode.RETRO_16BIT -> retro16ModeChimePcm
        PresentationMode.PIXEL_ALCHEMY -> alchemyModeChimePcm
        PresentationMode.LUMINOUS_OLED -> luminousModeChimePcm
      } ?: return
    play3D(
      pcm = pcm,
      xNorm = 0.80f,
      yNorm = 0.14f,
      zDepth = 0.16f,
      volume = 0.78f,
      priority = 5,
      rate = 1.0f,
      delayMs = 0L,
    )
  }

  /** Plays the dark gravitational Void Sweep whoosh when clearing Pixel Alchemy mode. */
  fun playVoidSweep() {
    if (isReleased || isPaused) return
    val pcm = alchemyVoidSweepPcm ?: return
    play3D(
      pcm = pcm,
      xNorm = 0.50f,
      yNorm = 0.45f,
      zDepth = 0.22f,
      volume = 0.88f,
      priority = 5,
      rate = 1.0f,
      delayMs = 0L,
    )
  }

  /** Plays throttled stereo-panned granular foley driven live by cellular chemical reactions. */
  fun playAlchemyReactions(telemetry: AlchemyReactionTelemetry) {
    if (isReleased || isPaused || presentationMode != PresentationMode.PIXEL_ALCHEMY) return
    val now = SystemClock.uptimeMillis()

    if (telemetry.chainPopCount > 0 && now - lastChainPopMs >= 58L) {
      lastChainPopMs = now
      val xNorm = (telemetry.chainPopXSum / telemetry.chainPopCount).coerceIn(0.05f, 0.95f)
      val intensity = (telemetry.chainPopCount / 6f).coerceIn(0.35f, 1.0f)
      alchemyChainPopPcm?.let { pcm ->
        play3D(
          pcm = pcm,
          xNorm = xNorm,
          yNorm = 0.62f,
          zDepth = 0.22f,
          volume = 0.44f + 0.34f * intensity,
          priority = 3,
          rate = 0.86f + rng.nextFloat() * 0.34f,
          delayMs = 0L,
        )
      }
    }

    if (telemetry.steamHissCount >= 2 && now - lastSteamHissMs >= 115L) {
      lastSteamHissMs = now
      val xNorm = (telemetry.steamHissXSum / telemetry.steamHissCount).coerceIn(0.05f, 0.95f)
      val intensity = (telemetry.steamHissCount / 14f).coerceIn(0.28f, 1.0f)
      alchemySteamHissPcm?.let { pcm ->
        play3D(
          pcm = pcm,
          xNorm = xNorm,
          yNorm = 0.72f,
          zDepth = 0.30f,
          volume = 0.24f + 0.26f * intensity,
          priority = 1,
          rate = 0.90f + rng.nextFloat() * 0.24f,
          delayMs = 0L,
        )
      }
    }

    if (telemetry.acidFizzCount >= 2 && now - lastAcidFizzMs >= 135L) {
      lastAcidFizzMs = now
      val xNorm = (telemetry.acidFizzXSum / telemetry.acidFizzCount).coerceIn(0.05f, 0.95f)
      val intensity = (telemetry.acidFizzCount / 10f).coerceIn(0.30f, 1.0f)
      alchemyAcidFizzPcm?.let { pcm ->
        play3D(
          pcm = pcm,
          xNorm = xNorm,
          yNorm = 0.78f,
          zDepth = 0.28f,
          volume = 0.26f + 0.24f * intensity,
          priority = 1,
          rate = 0.88f + rng.nextFloat() * 0.28f,
          delayMs = 0L,
        )
      }
    }

    if (telemetry.fireCrackleCount >= 4 && now - lastFireCrackleMs >= 120L) {
      lastFireCrackleMs = now
      val xNorm = (telemetry.fireCrackleXSum / telemetry.fireCrackleCount).coerceIn(0.05f, 0.95f)
      val intensity = (telemetry.fireCrackleCount / 22f).coerceIn(0.22f, 0.88f)
      alchemyFireCracklePcm?.let { pcm ->
        play3D(
          pcm = pcm,
          xNorm = xNorm,
          yNorm = 0.70f,
          zDepth = 0.34f,
          volume = 0.16f + 0.20f * intensity,
          priority = 0,
          rate = 0.84f + rng.nextFloat() * 0.36f,
          delayMs = 0L,
        )
      }
    }

    if (telemetry.splashCount >= 3 && now - lastSplashMs >= 150L) {
      lastSplashMs = now
      val xNorm = (telemetry.splashXSum / telemetry.splashCount).coerceIn(0.05f, 0.95f)
      val intensity = (telemetry.splashCount / 14f).coerceIn(0.28f, 0.95f)
      alchemyLiquidSplashPcm?.let { pcm ->
        play3D(
          pcm = pcm,
          xNorm = xNorm,
          yNorm = 0.80f,
          zDepth = 0.26f,
          volume = 0.22f + 0.24f * intensity,
          priority = 1,
          rate = 0.86f + rng.nextFloat() * 0.30f,
          delayMs = 0L,
        )
      }
    }

    if (telemetry.airframeHitCount > 0 && now - lastCrossetteMs >= 85L) {
      lastCrossetteMs = now
      val xNorm = (telemetry.airframeHitXSum / telemetry.airframeHitCount).coerceIn(0.05f, 0.95f)
      alchemyBank.crossetteSnap?.let { pcm ->
        play3D(
          pcm = pcm,
          xNorm = xNorm,
          yNorm = 0.35f,
          zDepth = 0.22f,
          volume = 0.56f,
          priority = 2,
          rate = 1.12f + rng.nextFloat() * 0.22f,
          delayMs = 0L,
        )
      }
    }
  }

  private fun activeBank(): StemBank =
    when (presentationMode) {
      PresentationMode.LUMINOUS_OLED -> realisticBank
      PresentationMode.RETRO_8BIT -> retroBank
      PresentationMode.RETRO_16BIT -> retro16Bank
      PresentationMode.PIXEL_ALCHEMY -> alchemyBank
    }

  private fun modeDelayScale(): Float =
    when (presentationMode) {
      PresentationMode.LUMINOUS_OLED -> 1.0f
      PresentationMode.RETRO_8BIT -> 0.42f
      PresentationMode.RETRO_16BIT -> 0.65f
      PresentationMode.PIXEL_ALCHEMY -> 0.48f
    }

  private fun synthesizeStems() {
    try {
      // 1. Core realistic lakefront aerial breaks synthesize first for immediate tap response
      realisticBank.mediumBoom = PyroAudioSynth.synthMediumAerialBoom()
      realisticBank.heavyBoom = PyroAudioSynth.synthHeavyFestivalBoom()
      realisticBank.smallAerial = PyroAudioSynth.synthSmallAerialBreak()
      realisticBank.softSky = PyroAudioSynth.synthSoftSkyBreak()
      realisticBank.saluteReport = PyroAudioSynth.synthSaluteReport()
      realisticBank.mortarThump = PyroAudioSynth.synthMortarThump()
      realisticBank.risingWhoosh = PyroAudioSynth.synthRisingCometWhoosh()
      realisticBank.crackleStorm = PyroAudioSynth.synthGranularCrackleStorm()
      realisticBank.crossetteSnap = PyroAudioSynth.synthCrossetteAerialSnap()
      realisticBank.metallicFlitter = PyroAudioSynth.synthMetallicFlitter()
      realisticBank.charcoalRain = PyroAudioSynth.synthCharcoalRainWash()
      realisticBank.whistleScreamer = PyroAudioSynth.synthWhistleScreamer()
      realisticBank.hummerBuzz = PyroAudioSynth.synthHummerBuzz()

      // 2. Mode transition chimes (8-bit, 16-bit, Pixel Alchemy, Luminous OLED)
      retroModeChimePcm = PyroRetroAudioSynth.synthRetroModeEnterChime()
      retro16ModeChimePcm = Pyro16BitAudioSynth.synth16BitModeEnterChime()
      alchemyModeChimePcm = PyroAlchemyAudioSynth.synthAlchemyModeEnterChime()
      luminousModeChimePcm = PyroRetroAudioSynth.synthLuminousModeEnterChime()

      // 3. Complete 8-bit chiptune pyrotechnic sound bank
      retroBank.mediumBoom = PyroRetroAudioSynth.synthRetroMediumAerialBoom()
      retroBank.heavyBoom = PyroRetroAudioSynth.synthRetroHeavyFestivalBoom()
      retroBank.smallAerial = PyroRetroAudioSynth.synthRetroSmallAerialBreak()
      retroBank.softSky = PyroRetroAudioSynth.synthRetroSoftSkyBreak()
      retroBank.saluteReport = PyroRetroAudioSynth.synthRetroSaluteReport()
      retroBank.mortarThump = PyroRetroAudioSynth.synthRetroMortarThump()
      retroBank.risingWhoosh = PyroRetroAudioSynth.synthRetroRisingWhoosh()
      retroBank.crackleStorm = PyroRetroAudioSynth.synthRetroCrackleStorm()
      retroBank.crossetteSnap = PyroRetroAudioSynth.synthRetroCrossetteSnap()
      retroBank.metallicFlitter = PyroRetroAudioSynth.synthRetroMetallicFlitter()
      retroBank.charcoalRain = PyroRetroAudioSynth.synthRetroCharcoalRain()
      retroBank.whistleScreamer = PyroRetroAudioSynth.synthRetroWhistleScreamer()
      retroBank.hummerBuzz = PyroRetroAudioSynth.synthRetroHummerBuzz()

      // 4. Complete 16-bit YM2612 FM + SNES SPC700 arcade sound bank
      retro16Bank.mediumBoom = Pyro16BitAudioSynth.synth16BitMediumAerialBoom()
      retro16Bank.heavyBoom = Pyro16BitAudioSynth.synth16BitHeavyFestivalBoom()
      retro16Bank.smallAerial = Pyro16BitAudioSynth.synth16BitSmallAerialBreak()
      retro16Bank.softSky = Pyro16BitAudioSynth.synth16BitSoftSkyBreak()
      retro16Bank.saluteReport = Pyro16BitAudioSynth.synth16BitSaluteReport()
      retro16Bank.mortarThump = Pyro16BitAudioSynth.synth16BitMortarThump()
      retro16Bank.risingWhoosh = Pyro16BitAudioSynth.synth16BitRisingWhoosh()
      retro16Bank.crackleStorm = Pyro16BitAudioSynth.synth16BitCrackleStorm()
      retro16Bank.crossetteSnap = Pyro16BitAudioSynth.synth16BitCrossetteSnap()
      retro16Bank.metallicFlitter = Pyro16BitAudioSynth.synth16BitMetallicFlitter()
      retro16Bank.charcoalRain = Pyro16BitAudioSynth.synth16BitCharcoalRain()
      retro16Bank.whistleScreamer = Pyro16BitAudioSynth.synth16BitWhistleScreamer()
      retro16Bank.hummerBuzz = Pyro16BitAudioSynth.synth16BitHummerBuzz()

      // 5. Complete Pixel Alchemy (Noita-style granular tactile foley) sound bank + live reaction stems
      alchemyBank.mediumBoom = PyroAlchemyAudioSynth.synthAlchemyMediumAerialBoom()
      alchemyBank.heavyBoom = PyroAlchemyAudioSynth.synthAlchemyHeavyFestivalBoom()
      alchemyBank.smallAerial = PyroAlchemyAudioSynth.synthAlchemySmallAerialBreak()
      alchemyBank.softSky = PyroAlchemyAudioSynth.synthAlchemySoftSkyBreak()
      alchemyBank.saluteReport = PyroAlchemyAudioSynth.synthAlchemySaluteReport()
      alchemyBank.mortarThump = PyroAlchemyAudioSynth.synthAlchemyMortarThump()
      alchemyBank.risingWhoosh = PyroAlchemyAudioSynth.synthAlchemyRisingWhoosh()
      alchemyBank.crackleStorm = PyroAlchemyAudioSynth.synthAlchemyCrackleStorm()
      alchemyBank.crossetteSnap = PyroAlchemyAudioSynth.synthAlchemyCrossetteSnap()
      alchemyBank.metallicFlitter = PyroAlchemyAudioSynth.synthAlchemyMetallicFlitter()
      alchemyBank.charcoalRain = PyroAlchemyAudioSynth.synthAlchemyCharcoalRain()
      alchemyBank.whistleScreamer = PyroAlchemyAudioSynth.synthAlchemyWhistleScreamer()
      alchemyBank.hummerBuzz = PyroAlchemyAudioSynth.synthAlchemyHummerBuzz()
      alchemyVoidSweepPcm = PyroAlchemyAudioSynth.synthVoidSweep()
      alchemyChainPopPcm = PyroAlchemyAudioSynth.synthChainPop()
      alchemySteamHissPcm = PyroAlchemyAudioSynth.synthSteamHiss()
      alchemyAcidFizzPcm = PyroAlchemyAudioSynth.synthAcidFizz()
      alchemyFireCracklePcm = PyroAlchemyAudioSynth.synthFireCrackle()
      alchemyLiquidSplashPcm = PyroAlchemyAudioSynth.synthLiquidSplash()
    } catch (_: Throwable) {
      // Stay gracefully silent if initialization fails
    }
  }

  /** Plays a 3D hollow mortar tube "THWUMP" (or 8-bit cannon launch) and ascending rocket whoosh. */
  fun playMortarLaunch(xNorm: Float, yNorm: Float, zDepth: Float, launchEnergy: Float) {
    if (isReleased || isPaused) return
    val bank = activeBank()
    val e = launchEnergy.coerceIn(0.2f, 1.2f)
    val jitter = (rng.nextFloat() - 0.5f) * 0.08f
    (bank.mortarThump ?: realisticBank.mortarThump)?.let { pcm ->
      play3D(
        pcm = pcm,
        xNorm = xNorm,
        yNorm = yNorm,
        zDepth = (zDepth * 0.45f).coerceIn(0.05f, 0.45f),
        volume = (0.76f + 0.22f * e).coerceIn(0.65f, 0.98f),
        priority = 3,
        rate = (0.94f + 0.14f * e + jitter).coerceIn(0.84f, 1.18f),
        delayMs = 0L,
      )
    }
    (bank.risingWhoosh ?: realisticBank.risingWhoosh)?.let { pcm ->
      play3D(
        pcm = pcm,
        xNorm = xNorm,
        yNorm = (yNorm - 0.15f).coerceIn(0.10f, 0.95f),
        zDepth = zDepth,
        volume = (0.36f + 0.18f * e).coerceIn(0.28f, 0.58f),
        priority = 2,
        rate = (0.92f + 0.22f * e + jitter).coerceIn(0.84f, 1.24f),
        delayMs = 22L,
      )
    }
  }

  /** Plays a modular firework detonation localized in full 3D sky coordinates with speed-of-sound delay. */
  fun playShellDetonation(
    xNorm: Float,
    yNorm: Float,
    zDepth: Float,
    sig: AcousticSignature,
    isRapidBarrage: Boolean,
  ) {
    if (isReleased || isPaused) return

    val bank = activeBank()
    val barrageAtten = if (isRapidBarrage) 0.56f else 1.0f
    val jitter = (rng.nextFloat() - 0.5f) * 0.08f
    val basePitch = (1.24f - sig.shellMass * 0.46f + jitter).coerceIn(0.74f, 1.32f)
    val rawDelayMs = computeSpeedOfSoundDelayMs(zDepth, isRapidBarrage)
    val propDelayMs = (rawDelayMs * modeDelayScale()).toLong()

    // 1. Primary Aerial Break Composition in 3D Space (Realistic Lakefront or 8-Bit Chiptune)
    if (sig.isSalute) {
      (bank.saluteReport ?: realisticBank.saluteReport)?.let { pcm ->
        play3D(
          pcm = pcm,
          xNorm = xNorm,
          yNorm = yNorm,
          zDepth = (zDepth * 0.7f).coerceIn(0f, 1f),
          volume = (0.98f * barrageAtten).coerceIn(0.28f, 1.0f),
          priority = 4,
          rate = (0.94f + jitter).coerceIn(0.86f, 1.04f),
          delayMs = propDelayMs,
        )
      }
    } else {
      val e = sig.breakEnergy
      val masterVol = (0.44f + 0.54f * e) * barrageAtten

      if (sig.isSoftBreak) {
        (bank.softSky ?: realisticBank.softSky)?.let { pcm ->
          play3D(pcm, xNorm, yNorm, zDepth, (masterVol * 0.94f).coerceIn(0.20f, 0.85f), 2, basePitch, propDelayMs)
        }
        if (e < 0.28f) {
          (bank.smallAerial ?: realisticBank.smallAerial)?.let { pcm ->
            play3D(pcm, xNorm, yNorm, zDepth, masterVol * 0.48f, 1, (basePitch * 1.04f).coerceAtMost(1.32f), propDelayMs)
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
          (bank.smallAerial ?: realisticBank.smallAerial)?.let { pcm ->
            play3D(pcm, xNorm, yNorm, zDepth, masterVol * smallWeight * 0.92f, 2, (basePitch * 1.03f).coerceAtMost(1.32f), propDelayMs)
          }
        }
        if (medWeight > 0.05f) {
          (bank.mediumBoom ?: realisticBank.mediumBoom)?.let { pcm ->
            play3D(pcm, xNorm, yNorm, zDepth, masterVol * medWeight * 0.95f, 2, basePitch, propDelayMs)
          }
        }
        if (heavyWeight > 0.05f) {
          (bank.heavyBoom ?: realisticBank.heavyBoom)?.let { pcm ->
            play3D(pcm, xNorm, yNorm, zDepth, masterVol * heavyWeight * 0.98f, 3, (basePitch * 0.95f).coerceIn(0.74f, 1.06f), propDelayMs)
          }
        }
      }
    }

    // 2. Material-Coupled Sparkle & Rain Texture Layer
    if (!isRapidBarrage || rng.nextFloat() < 0.42f) {
      val texVol = (0.16f + 0.42f * sig.trailDensity) * barrageAtten
      when (sig.materialTexture) {
        MaterialAcousticTexture.METALLIC_FLITTER -> {
          (bank.metallicFlitter ?: realisticBank.metallicFlitter)?.let { pcm ->
            val pitch = (1.14f - sig.shellMass * 0.24f + jitter).coerceIn(0.86f, 1.28f)
            play3D(pcm, xNorm, yNorm, zDepth, texVol * 0.84f, 1, pitch, propDelayMs)
          }
        }
        MaterialAcousticTexture.CHARCOAL_CURTAIN -> {
          (bank.charcoalRain ?: realisticBank.charcoalRain)?.let { pcm ->
            val pitch = (1.10f - sig.shellMass * 0.26f + jitter).coerceIn(0.80f, 1.20f)
            play3D(pcm, xNorm, yNorm, zDepth, texVol * 0.92f, 1, pitch, propDelayMs)
          }
        }
        MaterialAcousticTexture.STROBE_SHIMMER -> {
          if (sig.shellMass > 0.25f) {
            (bank.metallicFlitter ?: realisticBank.metallicFlitter)?.let { pcm ->
              play3D(pcm, xNorm, yNorm, zDepth, texVol * 0.46f, 1, 1.18f, propDelayMs)
            }
          }
        }
        MaterialAcousticTexture.CRACKLE_PRIMED -> {
          if (sig.shellMass > 0.22f) {
            (bank.crackleStorm ?: realisticBank.crackleStorm)?.let { pcm ->
              play3D(pcm, xNorm, yNorm, zDepth, texVol * 0.65f, 1, 1.05f + jitter, propDelayMs)
            }
          }
        }
        MaterialAcousticTexture.CLEAN_SALT -> Unit
      }
    }

    // 3. Kinetic Structure Layer (Whistles / Hummers / Ghost Whoosh)
    when (sig.kineticLayer) {
      KineticAcousticLayer.WHISTLE_SWARM -> {
        (bank.whistleScreamer ?: realisticBank.whistleScreamer)?.let { pcm ->
          val wVol = (0.30f + 0.40f * sig.shellMass) * barrageAtten
          val wPitch = (1.16f - sig.shellMass * 0.28f + jitter).coerceIn(0.84f, 1.28f)
          play3D(pcm, xNorm, yNorm, zDepth, wVol, 2, wPitch, propDelayMs)
        }
      }
      KineticAcousticLayer.HUMMER_SPIN -> {
        (bank.hummerBuzz ?: realisticBank.hummerBuzz)?.let { pcm ->
          val hVol = (0.32f + 0.40f * sig.shellMass) * barrageAtten
          val hPitch = (1.16f - sig.shellMass * 0.26f + jitter).coerceIn(0.82f, 1.26f)
          play3D(pcm, xNorm, yNorm, zDepth, hVol, 2, hPitch, propDelayMs)
        }
      }
      KineticAcousticLayer.GHOST_WHOOSH -> {
        (bank.charcoalRain ?: realisticBank.charcoalRain)?.let { pcm ->
          play3D(pcm, xNorm, yNorm, zDepth, 0.28f * barrageAtten, 1, 1.16f, propDelayMs)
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

    val bank = activeBank()
    val clamped = subMass.coerceIn(0.12f, 1.0f)
    val pitch = (1.22f - clamped * 0.34f + (rng.nextFloat() - 0.5f) * 0.10f).coerceIn(0.86f, 1.30f)
    val vol = (0.30f + 0.40f * clamped).coerceIn(0.22f, 0.72f)
    val rawDelay = computeSpeedOfSoundDelayMs(zDepth, isRapidBarrage = false)
    val delayMs = (rawDelay * modeDelayScale()).toLong()
    val pcm =
      if (clamped < 0.44f) (bank.smallAerial ?: realisticBank.smallAerial)
      else (bank.mediumBoom ?: realisticBank.mediumBoom)
    if (pcm != null) {
      play3D(pcm, xNorm, yNorm, zDepth, vol, 1, pitch, delayMs)
    }
  }

  fun playCrackle(xNorm: Float, yNorm: Float, zDepth: Float, intensity: Float) {
    if (isReleased || isPaused) return
    val pcm = (activeBank().crackleStorm ?: realisticBank.crackleStorm) ?: return
    val now = SystemClock.uptimeMillis()
    if (now - lastCrackleMs < 135L) return
    lastCrackleMs = now

    val vol = (0.36f + 0.34f * intensity).coerceIn(0.24f, 0.74f)
    val pitch = 0.88f + rng.nextFloat() * 0.28f
    val rawDelay = computeSpeedOfSoundDelayMs(zDepth, isRapidBarrage = true)
    val delayMs = (rawDelay * modeDelayScale()).toLong()
    play3D(pcm, xNorm, yNorm, zDepth, vol, 2, pitch, delayMs)
  }

  fun playCrossetteSplit(xNorm: Float, yNorm: Float, zDepth: Float, intensity: Float) {
    if (isReleased || isPaused) return
    val pcm = (activeBank().crossetteSnap ?: realisticBank.crossetteSnap) ?: return
    val now = SystemClock.uptimeMillis()
    if (now - lastCrossetteMs < 56L) return
    lastCrossetteMs = now

    val vol = (0.34f + 0.28f * intensity).coerceIn(0.22f, 0.68f)
    val pitch = 0.90f + rng.nextFloat() * 0.26f
    val rawDelay = computeSpeedOfSoundDelayMs(zDepth, isRapidBarrage = true)
    val delayMs = (rawDelay * modeDelayScale()).toLong()
    play3D(pcm, xNorm, yNorm, zDepth, vol, 1, pitch, delayMs)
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

  /** Allocates a 3D binaural voice from the 28-voice pool with ITD, head-shadow, elevation, depth, and speed-of-sound delay. */
  private fun play3D(
    pcm: ShortArray,
    xNorm: Float,
    yNorm: Float,
    zDepth: Float,
    volume: Float,
    priority: Int,
    rate: Float,
    delayMs: Long = 0L,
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

    // 3D distance attenuation, atmospheric air-absorption, and mode-tuned reflection mix
    val mode = presentationMode
    val distAtten = (0.76f / (dist3D + 0.12f)).coerceIn(0.45f, 1.10f)
    val airAlpha =
      when (mode) {
        PresentationMode.RETRO_8BIT -> (1.0 - cz * 0.16).coerceIn(0.75, 1.0)
        PresentationMode.RETRO_16BIT -> (1.0 - cz * 0.32).coerceIn(0.56, 1.0)
        PresentationMode.PIXEL_ALCHEMY -> (1.0 - cz * 0.36).coerceIn(0.52, 1.0)
        PresentationMode.LUMINOUS_OLED -> (1.0 - cz * 0.52).coerceIn(0.38, 1.0)
      }
    val elevBright =
      when (mode) {
        PresentationMode.RETRO_8BIT -> 0.0
        PresentationMode.RETRO_16BIT -> ((elevY - 0.42f) * 0.14f).toDouble()
        PresentationMode.PIXEL_ALCHEMY -> ((elevY - 0.42f) * 0.20f).toDouble()
        PresentationMode.LUMINOUS_OLED -> ((elevY - 0.42f) * 0.28f).toDouble()
      }
    val reflSend =
      when (mode) {
        PresentationMode.RETRO_8BIT -> 0.06
        PresentationMode.RETRO_16BIT -> (0.14 + cz * 0.16).coerceIn(0.14, 0.30)
        PresentationMode.PIXEL_ALCHEMY -> (0.12 + cz * 0.14).coerceIn(0.12, 0.26)
        PresentationMode.LUMINOUS_OLED -> (0.18 + cz * 0.28).coerceIn(0.18, 0.46)
      }
    val startDelay = ((delayMs.coerceIn(0L, 260L) * SAMPLE_RATE) / 1000L).toInt()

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
      target.startDelaySamples = startDelay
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

          // Wait out sample-accurate 3D speed-of-sound propagation delay before boom arrives
          if (v.startDelaySamples > 0) {
            v.startDelaySamples--
            anyActive = true
            continue
          }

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
