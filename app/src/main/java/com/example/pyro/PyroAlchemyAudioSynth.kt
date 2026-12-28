package com.example.pyro

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Noita-inspired dry, crunchy, tactile granular foley synthesizer for Pyro's 4th mode
 * ([PresentationMode.PIXEL_ALCHEMY]).
 *
 * Synthesizes all 13 pyrotechnic firework stems with tight subterranean pressure-thump pops,
 * granular powder/spark crackles, and dry debris scatter, PLUS dedicated live cellular reaction
 * stems (steam hiss, acid bubble fizz, fire crackle, liquid splash, gunpowder chain-pop,
 * crystalline Alchemy mode chime, and dark gravitational Void Sweep whoosh).
 */
object PyroAlchemyAudioSynth {
  private const val SAMPLE_RATE = PyroAudioSynth.SAMPLE_RATE
  private const val TWO_PI = 2.0 * PI

  /** Mystical crystalline Noita alchemical chime when entering Pixel Alchemy mode. */
  fun synthAlchemyModeEnterChime(): ShortArray {
    val durSec = 0.62
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7001)
    val notes = doubleArrayOf(587.33, 880.0, 1174.66, 1567.98) // D5, A5, D6, G6 crystalline fifths
    var lpNoise = 0.0

    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      var bell = 0.0
      for (n in notes.indices) {
        val onset = n * 0.045
        if (t >= onset) {
          val dt = t - onset
          val env = exp(-dt * (7.2 - n * 0.7)) * (1.0 - exp(-dt * 240.0))
          val hz = notes[n]
          val fm = sin(TWO_PI * hz * dt + 0.55 * exp(-dt * 12.0) * sin(TWO_PI * hz * 2.0 * dt))
          bell += fm * env * (0.28 - n * 0.03)
        }
      }
      // Subtle granular alchemical dust shimmer tail
      val w = rng.nextDouble() * 2.0 - 1.0
      lpNoise += 0.22 * (w - lpNoise)
      val shimmer = (w - lpNoise) * exp(-t * 6.5) * 0.14
      out[i] = softClipSample((bell + shimmer) * 1.15)
    }
    return out
  }

  /** Expanding dark-violet gravitational Void Sweep whoosh + ether dissolve (Top-Left corner). */
  fun synthVoidSweep(): ShortArray {
    val durSec = 0.85
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7002)
    var subPhase = 0.0
    var lp1 = 0.0
    var lp2 = 0.0

    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val prog = t / durSec
      // Deep descending sub-pull with rising crystalline edge
      val hz = 135.0 * exp(-prog * 1.55) + 34.0
      subPhase += hz / SAMPLE_RATE
      val subEnv = sin(PI * prog.coerceIn(0.0, 1.0)) * (1.0 - prog * 0.25)
      val sub = sin(TWO_PI * subPhase + 0.4 * sin(TWO_PI * subPhase * 1.5)) * subEnv * 0.58

      val w = rng.nextDouble() * 2.0 - 1.0
      val cut = (0.04 + 0.28 * sin(PI * prog)).coerceIn(0.03, 0.35)
      lp1 += cut * (w - lp1)
      lp2 += (cut * 0.65) * (lp1 - lp2)
      val whoosh = (lp1 - lp2 * 0.5) * subEnv * 1.65

      val crystal = sin(TWO_PI * (920.0 + prog * 480.0) * t) * exp(-prog * 3.8) * 0.12
      out[i] = softClipSample((sub + whoosh + crystal) * 0.95)
    }
    return out
  }

  /** Crisp, dry, snappy gunpowder / flammable-gas chain-reaction cook-off pop. */
  fun synthChainPop(): ShortArray {
    val durSec = 0.16
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7003)
    var phase = 0.0
    var lp = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val hz = 52.0 + 195.0 * exp(-t * 48.0)
      phase += hz / SAMPLE_RATE
      val thump = sin(TWO_PI * phase) * exp(-t * 30.0) * 0.72
      val w = rng.nextDouble() * 2.0 - 1.0
      lp += 0.26 * (w - lp)
      val crunch = (w - lp * 0.35) * exp(-t * 36.0) * 0.68
      out[i] = softClipSample((thump + crunch) * 1.15)
    }
    return out
  }

  /** Wet, airy steam hiss when water quenches fire or cools molten lava into basalt crust. */
  fun synthSteamHiss(): ShortArray {
    val durSec = 0.28
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7004)
    var lp1 = 0.0
    var lp2 = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val env = (1.0 - exp(-t * 75.0)) * exp(-t * 9.5)
      val w = rng.nextDouble() * 2.0 - 1.0
      lp1 += 0.42 * (w - lp1)
      lp2 += 0.14 * (lp1 - lp2)
      val band = (lp1 - lp2) * 2.1
      val sizzle = (w - lp1) * 0.85
      out[i] = softClipSample((band + sizzle) * env * 0.62)
    }
    return out
  }

  /** Corrosive bubbling acid fizz with micro-bubble resonant sine chirps. */
  fun synthAcidFizz(): ShortArray {
    val durSec = 0.24
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7005)
    var lp = 0.0
    val bubbleTimes = doubleArrayOf(0.015, 0.055, 0.105, 0.165)
    val bubbleHz = doubleArrayOf(740.0, 1120.0, 880.0, 1460.0)
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val env = (1.0 - exp(-t * 90.0)) * exp(-t * 10.5)
      val w = rng.nextDouble() * 2.0 - 1.0
      lp += 0.30 * (w - lp)
      val fizz = (w - lp) * env * 0.48

      var bubbles = 0.0
      for (b in bubbleTimes.indices) {
        val dt = t - bubbleTimes[b]
        if (dt in 0.0..0.045) {
          val bEnv = exp(-dt * 85.0) * (1.0 - exp(-dt * 420.0))
          val chirpHz = bubbleHz[b] * (1.0 + dt * 9.0)
          bubbles += sin(TWO_PI * chirpHz * dt) * bEnv * 0.36
        }
      }
      out[i] = softClipSample((fizz + bubbles) * 0.92)
    }
    return out
  }

  /** Dry granular fire/oil surface crackle micro-burst. */
  fun synthFireCrackle(): ShortArray {
    val durSec = 0.14
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7006)
    var lp = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val env = exp(-t * 22.0)
      val w = rng.nextDouble() * 2.0 - 1.0
      lp += 0.18 * (w - lp)
      val snap = if (rng.nextDouble() < 0.014) (rng.nextDouble() * 2.0 - 1.0) * 1.4 else 0.0
      val body = (lp * 0.45 + (w - lp) * 0.35 + snap) * env
      out[i] = softClipSample(body * 0.65)
    }
    return out
  }

  /** Wet liquid pool splash/plop when a blast wave or helicopter rotor wash disturbs pools. */
  fun synthLiquidSplash(): ShortArray {
    val durSec = 0.18
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7007)
    var lp1 = 0.0
    var lp2 = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val env = (1.0 - exp(-t * 110.0)) * exp(-t * 17.5)
      val w = rng.nextDouble() * 2.0 - 1.0
      lp1 += 0.24 * (w - lp1)
      lp2 += 0.07 * (lp1 - lp2)
      val plopHz = 240.0 + 520.0 * (1.0 - exp(-t * 26.0))
      val plop = sin(TWO_PI * plopHz * t) * exp(-t * 32.0) * 0.42
      val spray = (lp1 - lp2) * 1.6 * env
      out[i] = softClipSample((plop + spray) * 0.78)
    }
    return out
  }

  // --- 13-Stem Alchemy Pyrotechnic Bank (Dry, Crunchy, Cavernous Tactile Foley) ---

  fun synthAlchemySmallAerialBreak(): ShortArray =
    synthCrunchyBoom(durSec = 0.30, subStartHz = 165.0, subEndHz = 46.0, punch = 0.78, crunch = 0.65, seed = 7101)

  fun synthAlchemySoftSkyBreak(): ShortArray =
    synthCrunchyBoom(durSec = 0.38, subStartHz = 128.0, subEndHz = 40.0, punch = 0.56, crunch = 0.48, seed = 7102)

  fun synthAlchemyMediumAerialBoom(): ShortArray =
    synthCrunchyBoom(durSec = 0.46, subStartHz = 150.0, subEndHz = 36.0, punch = 0.92, crunch = 0.76, seed = 7103)

  fun synthAlchemyHeavyFestivalBoom(): ShortArray =
    synthCrunchyBoom(durSec = 0.64, subStartHz = 132.0, subEndHz = 28.0, punch = 1.08, crunch = 0.88, seed = 7104)

  fun synthAlchemySaluteReport(): ShortArray =
    synthCrunchyBoom(durSec = 0.54, subStartHz = 210.0, subEndHz = 32.0, punch = 1.25, crunch = 1.15, seed = 7105)

  fun synthAlchemyMortarThump(): ShortArray {
    val durSec = 0.24
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7106)
    var phase = 0.0
    var lp = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val hz = 48.0 + 140.0 * exp(-t * 34.0)
      phase += hz / SAMPLE_RATE
      val hollow = sin(TWO_PI * phase + 0.35 * sin(TWO_PI * phase * 2.0)) * exp(-t * 17.0) * 0.86
      val w = rng.nextDouble() * 2.0 - 1.0
      lp += 0.14 * (w - lp)
      val puff = lp * exp(-t * 24.0) * 0.82
      out[i] = softClipSample((hollow + puff) * 1.1)
    }
    return out
  }

  fun synthAlchemyRisingWhoosh(): ShortArray {
    val durSec = 0.52
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7107)
    var lp1 = 0.0
    var lp2 = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val prog = t / durSec
      val env = (1.0 - exp(-t * 40.0)) * exp(-prog * 2.2)
      val w = rng.nextDouble() * 2.0 - 1.0
      val cut = (0.09 + prog * 0.24).coerceIn(0.06, 0.36)
      lp1 += cut * (w - lp1)
      lp2 += (cut * 0.5) * (lp1 - lp2)
      val hiss = (lp1 - lp2) * 1.75 + (w - lp1) * 0.32
      out[i] = softClipSample(hiss * env * 0.65)
    }
    return out
  }

  fun synthAlchemyCrackleStorm(): ShortArray {
    val durSec = 0.42
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7108)
    var lp = 0.0
    var burstEnv = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val macroEnv = (1.0 - exp(-t * 50.0)) * exp(-t * 4.5)
      if (rng.nextDouble() < 0.0042) {
        burstEnv = 0.7 + rng.nextDouble() * 0.65
      }
      burstEnv *= 0.965
      val w = rng.nextDouble() * 2.0 - 1.0
      lp += 0.34 * (w - lp)
      val grain = (w - lp * 0.4) * (0.14 + burstEnv * 1.35)
      out[i] = softClipSample(grain * macroEnv * 0.85)
    }
    return out
  }

  fun synthAlchemyCrossetteSnap(): ShortArray {
    val durSec = 0.16
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7109)
    var lp = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val w = rng.nextDouble() * 2.0 - 1.0
      lp += 0.28 * (w - lp)
      val snap = (w - lp * 0.3) * exp(-t * 42.0) * 0.92
      val ping = sin(TWO_PI * (340.0 + 480.0 * exp(-t * 55.0)) * t) * exp(-t * 36.0) * 0.42
      out[i] = softClipSample((snap + ping) * 1.05)
    }
    return out
  }

  fun synthAlchemyMetallicFlitter(): ShortArray {
    val durSec = 0.46
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7110)
    var lp = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val env = (1.0 - exp(-t * 45.0)) * exp(-t * 5.2)
      val w = rng.nextDouble() * 2.0 - 1.0
      lp += 0.45 * (w - lp)
      val sparkle = (w - lp) * (0.45 + 0.55 * sin(TWO_PI * 38.0 * t)) * 0.72
      val chime = sin(TWO_PI * 2450.0 * t) * exp(-t * 14.0) * 0.12
      out[i] = softClipSample((sparkle + chime) * env * 0.75)
    }
    return out
  }

  fun synthAlchemyCharcoalRain(): ShortArray {
    val durSec = 0.56
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7111)
    var lp1 = 0.0
    var lp2 = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val env = (1.0 - exp(-t * 25.0)) * exp(-t * 3.8)
      val w = rng.nextDouble() * 2.0 - 1.0
      lp1 += 0.22 * (w - lp1)
      lp2 += 0.08 * (lp1 - lp2)
      val grain = if (rng.nextDouble() < 0.008) (rng.nextDouble() * 2.0 - 1.0) * 0.9 else 0.0
      out[i] = softClipSample(((lp1 - lp2) * 1.15 + grain * 0.45) * env * 0.65)
    }
    return out
  }

  fun synthAlchemyWhistleScreamer(): ShortArray {
    val durSec = 0.36
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(7112)
    var phase = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val env = (1.0 - exp(-t * 55.0)) * exp(-t * 5.8)
      val hz = 1650.0 * exp(-t * 1.45) + 420.0 + 75.0 * sin(TWO_PI * 26.0 * t)
      phase += hz / SAMPLE_RATE
      val w = rng.nextDouble() * 2.0 - 1.0
      val tone = sin(TWO_PI * phase) * 0.42 + w * 0.12
      out[i] = softClipSample(tone * env * 0.80)
    }
    return out
  }

  fun synthAlchemyHummerBuzz(): ShortArray {
    val durSec = 0.38
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    var phase = 0.0
    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val env = (1.0 - exp(-t * 48.0)) * exp(-t * 5.0)
      val hz = 220.0 + 110.0 * sin(TWO_PI * 19.0 * t)
      phase += hz / SAMPLE_RATE
      val buzz = sin(TWO_PI * phase + 1.4 * sin(TWO_PI * phase * 2.0)) * 0.55
      out[i] = softClipSample(buzz * env * 0.85)
    }
    return out
  }

  private fun synthCrunchyBoom(
    durSec: Double,
    subStartHz: Double,
    subEndHz: Double,
    punch: Double,
    crunch: Double,
    seed: Int,
  ): ShortArray {
    val len = (SAMPLE_RATE * durSec).toInt()
    val out = ShortArray(len)
    val rng = Random(seed)
    var phase = 0.0
    var lpSub = 0.0
    var lpMid = 0.0

    for (i in 0 until len) {
      val t = i.toDouble() / SAMPLE_RATE
      val hz = subEndHz + (subStartHz - subEndHz) * exp(-t * 32.0)
      phase += hz / SAMPLE_RATE
      // Tight, punchy subterranean/alchemical pressure kick
      val subEnv = (1.0 - exp(-t * 380.0)) * exp(-t * (10.5 / durSec.coerceAtLeast(0.28) * 0.42))
      val sub = sin(TWO_PI * phase + 0.35 * exp(-t * 28.0) * sin(TWO_PI * phase * 1.5)) * subEnv * punch * 0.78

      val w = rng.nextDouble() * 2.0 - 1.0
      lpSub += 0.075 * (w - lpSub)
      lpMid += 0.28 * (w - lpMid)

      // Dry crunchy transient blast + granular stone/spark debris scatter
      val blastNoise = lpMid * exp(-t * 16.5) * crunch * 0.82
      val debrisClick =
        if (t > 0.025 && rng.nextDouble() < 0.0055) (rng.nextDouble() * 2.0 - 1.0) * 0.95 else 0.0
      val debris = (debrisClick + (w - lpMid) * 0.28) * exp(-t * 9.5) * crunch * 0.55
      val cavernTail = lpSub * exp(-t * 5.8) * punch * 0.65

      out[i] = softClipSample(sub + blastNoise + debris + cavernTail)
    }
    return out
  }

  private fun softClipSample(value: Double): Short =
    (tanh(value) * 32000.0).toInt().coerceIn(-32767, 32767).toShort()
}
