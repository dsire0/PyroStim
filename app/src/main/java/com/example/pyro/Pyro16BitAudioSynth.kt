package com.example.pyro

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Brand-new dedicated 16-bit arcade DSP synthesizer inspired by Sega Genesis YM2612 FM synthesis
 * paired with SNES SPC700 warm Gaussian-filtered percussion & lush harmonic shimmer.
 *
 * Distinct from both raw 8-bit NES square/LFSR and realistic lakefront pyrotechnics:
 * - 2-op / 3-op FM bass punches, metallic bell chimes, and harmonic sweeps
 * - Warm SNES-style low-pass interpolated explosion noise with lush punchy body
 * - Subtle 10-bit/12-bit arcade DAC warmth (clean, rich, nostalgic 1992 arcade cabinet feel)
 */
object Pyro16BitAudioSynth {
  const val SAMPLE_RATE = PyroAudioSynth.SAMPLE_RATE
  private const val TWO_PI = PI * 2.0

  /** Crisp 16-bit arcade small break: punchy FM tom drop + warm SNES filtered noise burst. */
  fun synth16BitSmallAerialBreak(): ShortArray {
    val n = (SAMPLE_RATE * 0.56).toInt()
    val out = DoubleArray(n)
    val rng = FastRng(0x16B1A)
    var lp1 = 0.0
    var lp2 = 0.0
    var cPhase = 0.0
    var mPhase = 0.0

    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      // 2-Op FM punchy arcade pop (carrier sweeps 260 -> 78 Hz, modulator ratio 2.41x)
      val freq = 78.0 + 185.0 * exp(-t * 22.0)
      cPhase += freq / SAMPLE_RATE
      mPhase += (freq * 2.41) / SAMPLE_RATE
      val fmIndex = 2.6 * exp(-t * 19.0)
      val fmHit = sin(TWO_PI * cPhase + fmIndex * sin(TWO_PI * mPhase)) * exp(-t * 9.5)

      // Warm SPC700-style low-pass noise puff
      val cut = (0.34 * exp(-t * 4.0) + 0.05).coerceIn(0.04, 0.42)
      lp1 += cut * (rng.nextWhite() - lp1)
      lp2 += (cut * 0.82) * (lp1 - lp2)
      val noise = lp2 * exp(-t * 6.2) * (1.0 - exp(-t * 220.0))

      out[i] = fmHit * 0.54 + noise * 0.72
    }
    return normalize16Bit(out, peak = 0.90)
  }

  /** Classic 16-bit Streets-of-Rage / Contra III explosion: rich FM boom + warm rolling burst. */
  fun synth16BitMediumAerialBoom(): ShortArray {
    val n = (SAMPLE_RATE * 1.05).toInt()
    val out = DoubleArray(n)
    val rng = FastRng(0x16B2B)
    var lp1 = 0.0
    var lp2 = 0.0
    var cPhase = 0.0
    var mPhase = 0.0

    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      // Deep YM2612 FM sub-kick drop (165 -> 48 Hz)
      val freq = 48.0 + 120.0 * exp(-t * 14.0)
      cPhase += freq / SAMPLE_RATE
      mPhase += (freq * 1.50) / SAMPLE_RATE
      val fmIdx = 3.2 * exp(-t * 11.0)
      val fmBody = sin(TWO_PI * cPhase + fmIdx * sin(TWO_PI * mPhase)) * exp(-t * 4.4)

      // Warm SNES filtered crunchy explosion cloud with subtle sample-hold grit
      val cut = (0.36 * exp(-t * 3.0) + 0.038).coerceIn(0.032, 0.42)
      val rawN = rng.nextHeldNoise(period = if (t < 0.08) 2 else if (t < 0.25) 4 else 7)
      lp1 += cut * (rawN - lp1)
      lp2 += (cut * 0.75) * (lp1 - lp2)
      val cloud = lp2 * exp(-t * 3.1) * (1.0 - exp(-t * 190.0))

      out[i] = tanh((fmBody * 0.68 + cloud * 1.15) * 1.25)
    }
    return normalize16Bit(out, peak = 0.94)
  }

  /** Massive 16-bit boss-defeat finale boom: layered double FM thunder + lush warm rumble tail. */
  fun synth16BitHeavyFestivalBoom(): ShortArray {
    val n = (SAMPLE_RATE * 1.48).toInt()
    val out = DoubleArray(n)
    val rng = FastRng(0x16B3C)
    var lp1 = 0.0
    var lp2 = 0.0
    var cPhase = 0.0
    var mPhase = 0.0

    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val freq = 38.0 + 108.0 * exp(-t * 9.5)
      cPhase += freq / SAMPLE_RATE
      mPhase += (freq * 1.414) / SAMPLE_RATE
      val fmIdx = 4.2 * exp(-t * 7.5)
      val fmSub = sin(TWO_PI * cPhase + fmIdx * sin(TWO_PI * mPhase)) * exp(-t * 2.8)

      // Iconic 16-bit staggered boss explosion rumble
      val stagger = 1.0 + 0.34 * exp(-((t - 0.14) / 0.075).pow(2.0)) + 0.22 * exp(-((t - 0.32) / 0.10).pow(2.0))
      val rawN = rng.nextHeldNoise(period = (2 + (t * 12.0).toInt()).coerceAtMost(12))
      val cut = (0.30 * exp(-t * 2.1) + 0.028).coerceIn(0.025, 0.36)
      lp1 += cut * (rawN - lp1)
      lp2 += (cut * 0.72) * (lp1 - lp2)
      val rumble = lp2 * exp(-t * 2.1) * stagger

      out[i] = tanh((fmSub * 0.78 + rumble * 1.25) * 1.35)
    }
    return normalize16Bit(out, peak = 0.96)
  }

  /** Soft 16-bit RPG starry sky bloom: warm SNES bell-pad + velvety filtered air puff. */
  fun synth16BitSoftSkyBreak(): ShortArray {
    val n = (SAMPLE_RATE * 0.85).toInt()
    val out = DoubleArray(n)
    val rng = FastRng(0x16B4D)
    val chord = doubleArrayOf(523.25, 659.25, 783.99, 987.77) // Cmaj7
    var lp = 0.0

    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      var bell = 0.0
      for (k in chord.indices) {
        val dt = (t - k * 0.026).coerceAtLeast(0.0)
        if (dt > 0.0) {
          val f = chord[k]
          val mod = sin(TWO_PI * f * 2.0 * dt) * 1.4 * exp(-dt * 8.0)
          bell += sin(TWO_PI * f * dt + mod) * exp(-dt * 4.5) * 0.24
        }
      }
      lp += 0.14 * (rng.nextWhite() - lp)
      val puff = lp * exp(-t * 5.2) * (1.0 - exp(-t * 120.0)) * 0.42
      out[i] = bell + puff
    }
    return normalize16Bit(out, peak = 0.82)
  }

  /** Blinding 16-bit Salute Mega-Bomb: metallic FM clang + explosive stereo arcade detonation. */
  fun synth16BitSaluteReport(): ShortArray {
    val n = (SAMPLE_RATE * 1.20).toInt()
    val out = DoubleArray(n)
    val rng = FastRng(0x16B5E)
    var lp1 = 0.0
    var cPhase = 0.0
    var mPhase = 0.0

    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val freq = 52.0 + 420.0 * exp(-t * 28.0)
      cPhase += freq / SAMPLE_RATE
      mPhase += (freq * 3.17) / SAMPLE_RATE
      val fmCrash = sin(TWO_PI * cPhase + (5.5 * exp(-t * 14.0)) * sin(TWO_PI * mPhase)) * exp(-t * 5.2)

      val rawN = rng.nextHeldNoise(period = if (t < 0.06) 1 else 4)
      val cut = (0.55 * exp(-t * 3.2) + 0.04).coerceIn(0.035, 0.58)
      lp1 += cut * (rawN - lp1)
      val blast = lp1 * exp(-t * 2.7) * (1.0 - exp(-t * 420.0))

      out[i] = tanh((fmCrash * 0.72 + blast * 1.18) * 1.45)
    }
    return normalize16Bit(out, peak = 0.97)
  }

  /** 16-bit Dragon-Egg crackle storm: sparkling FM metallic micro-snaps & warm arcade pops. */
  fun synth16BitCrackleStorm(): ShortArray {
    val n = (SAMPLE_RATE * 0.95).toInt()
    val out = DoubleArray(n)
    val rng = FastRng(0x16B6F)
    val burstCount = 30
    for (b in 0 until burstCount) {
      val onset = (rng.next01().pow(1.15) * (n - 2200)).toInt().coerceAtLeast(0)
      val dur = (900 + rng.next01() * 1400).toInt()
      val baseHz = 950.0 + rng.next01() * 1900.0
      val modRatio = 2.73
      var lp = 0.0
      for (j in 0 until dur) {
        val idx = onset + j
        if (idx >= n) break
        val u = j.toDouble() / dur
        val env = (1.0 - u).pow(2.1)
        val t = j.toDouble() / SAMPLE_RATE
        val fm = sin(TWO_PI * baseHz * t + (2.4 * (1.0 - u)) * sin(TWO_PI * baseHz * modRatio * t))
        lp += 0.36 * (rng.nextWhite() - lp)
        out[idx] += (fm * 0.42 + lp * 0.58) * env * 0.38
      }
    }
    return normalize16Bit(out, peak = 0.88)
  }

  /** 16-bit Crossette split: tight Genesis FM synth laser-snap + crisp noise click. */
  fun synth16BitCrossetteSnap(): ShortArray {
    val n = (SAMPLE_RATE * 0.28).toInt()
    val out = DoubleArray(n)
    val rng = FastRng(0x16B70)
    var cPhase = 0.0
    var lp = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val freq = 380.0 + 980.0 * exp(-t * 24.0)
      cPhase += freq / SAMPLE_RATE
      val fm = sin(TWO_PI * cPhase + 2.2 * exp(-t * 18.0) * sin(TWO_PI * cPhase * 2.0)) * exp(-t * 15.0)
      lp += 0.42 * (rng.nextWhite() - lp)
      val snap = lp * exp(-t * 20.0)
      out[i] = fm * 0.55 + snap * 0.55
    }
    return normalize16Bit(out, peak = 0.86)
  }

  /** 16-bit Metallic Flitter: shimmering SNES/Genesis FM crystal bell arpeggio! */
  fun synth16BitMetallicFlitter(): ShortArray {
    val n = (SAMPLE_RATE * 1.05).toInt()
    val out = DoubleArray(n)
    val notes = doubleArrayOf(1046.50, 1318.51, 1567.98, 2093.00, 1760.00, 1567.98)
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val step = (t / 0.048).toInt()
      val localT = t - step * 0.048
      val hz = notes[step % notes.size]
      val env = exp(-t * 2.8) * (0.45 + 0.55 * exp(-localT * 18.0))
      val fm = sin(TWO_PI * hz * t + (1.8 * exp(-t * 2.5)) * sin(TWO_PI * hz * 3.0 * t))
      val chorus = sin(TWO_PI * (hz * 1.006) * t)
      out[i] = (fm * 0.65 + chorus * 0.35) * env * 0.52
    }
    return normalize16Bit(out, peak = 0.78)
  }

  /** 16-bit Charcoal Rain: lush warm SNES harp/rain descending cascade + velvety noise wash. */
  fun synth16BitCharcoalRain(): ShortArray {
    val n = (SAMPLE_RATE * 1.25).toInt()
    val out = DoubleArray(n)
    val rng = FastRng(0x16B81)
    val scale = doubleArrayOf(987.77, 880.0, 783.99, 659.25, 587.33, 523.25, 440.0, 392.0)
    var lp = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val step = (t / 0.075).toInt().coerceAtMost(scale.lastIndex)
      val hz = scale[step]
      val bell = sin(TWO_PI * hz * t + 0.9 * sin(TWO_PI * hz * 2.0 * t)) * exp(-t * 2.2) * 0.30
      lp += 0.16 * (rng.nextWhite() - lp)
      val rain = lp * exp(-t * 2.0) * (1.0 - exp(-t * 18.0)) * 0.45
      out[i] = bell + rain
    }
    return normalize16Bit(out, peak = 0.76)
  }

  /** 16-bit Whistle Screamer: sleek Genesis FM brassy rocket-whistle with vibrato sweep. */
  fun synth16BitWhistleScreamer(): ShortArray {
    val n = (SAMPLE_RATE * 0.95).toInt()
    val out = DoubleArray(n)
    var phase = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val vib = sin(TWO_PI * 16.0 * t) * 95.0
      val hz = (2180.0 * exp(-t * 1.25) + 420.0 + vib).coerceIn(380.0, 2600.0)
      phase += hz / SAMPLE_RATE
      val fm = sin(TWO_PI * phase + 1.45 * sin(TWO_PI * phase * 2.0))
      val env = exp(-t * 2.3) * (1.0 - exp(-t * 45.0))
      out[i] = fm * env * 0.56
    }
    return normalize16Bit(out, peak = 0.80)
  }

  /** 16-bit Hummer Buzz: lush FM spinning synth wobble (classic 16-bit shmup boss spinner). */
  fun synth16BitHummerBuzz(): ShortArray {
    val n = (SAMPLE_RATE * 0.88).toInt()
    val out = DoubleArray(n)
    var phase = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val wobble = sin(TWO_PI * 22.0 * t)
      val hz = (460.0 + wobble * 135.0) * (1.0 - t * 0.22)
      phase += hz / SAMPLE_RATE
      val fm = sin(TWO_PI * phase + (2.0 + 0.8 * wobble) * sin(TWO_PI * phase * 1.5))
      val env = exp(-t * 2.5) * (1.0 - exp(-t * 36.0))
      out[i] = fm * env * 0.54
    }
    return normalize16Bit(out, peak = 0.80)
  }

  /** 16-bit Mortar Launch: heavy FM synth cannon punch + ascending FM plasma kick. */
  fun synth16BitMortarThump(): ShortArray {
    val n = (SAMPLE_RATE * 0.44).toInt()
    val out = DoubleArray(n)
    val rng = FastRng(0x16B92)
    var cPhase = 0.0
    var lp = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val hz = 64.0 + 165.0 * exp(-t * 18.0)
      cPhase += hz / SAMPLE_RATE
      val fmKick = sin(TWO_PI * cPhase + 2.8 * exp(-t * 16.0) * sin(TWO_PI * cPhase * 1.5)) * exp(-t * 8.5)
      lp += 0.24 * (rng.nextWhite() - lp)
      val pop = lp * exp(-t * 16.0) * 0.45
      out[i] = tanh((fmKick * 0.78 + pop) * 1.2)
    }
    return normalize16Bit(out, peak = 0.92)
  }

  /** 16-bit Rising Comet Whoosh: lush ascending FM synth-jet swoosh + sparkly shimmer. */
  fun synth16BitRisingWhoosh(): ShortArray {
    val n = (SAMPLE_RATE * 0.74).toInt()
    val out = DoubleArray(n)
    val rng = FastRng(0x16BA3)
    var phase = 0.0
    var lp = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val hz = 240.0 + t * 1450.0
      phase += hz / SAMPLE_RATE
      val fm = sin(TWO_PI * phase + 1.2 * sin(TWO_PI * phase * 2.0)) * exp(-t * 2.6) * (1.0 - exp(-t * 24.0))
      val cut = (0.10 + t * 0.36).coerceIn(0.08, 0.46)
      lp += cut * (rng.nextWhite() - lp)
      val tail = lp * exp(-t * 2.9) * (1.0 - exp(-t * 32.0))
      out[i] = fm * 0.36 + tail * 0.54
    }
    return normalize16Bit(out, peak = 0.80)
  }

  /** Lush 16-bit Sega Genesis / SNES FM synth major-9th fanfare chime when entering 16-bit mode. */
  fun synth16BitModeEnterChime(): ShortArray {
    val n = (SAMPLE_RATE * 0.68).toInt()
    val out = DoubleArray(n)
    val notes = doubleArrayOf(392.00, 523.25, 659.25, 783.99, 1174.66) // G4 -> C5 -> E5 -> G5 -> D6
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      var acc = 0.0
      for (k in notes.indices) {
        val onset = k * 0.048
        val dt = t - onset
        if (dt > 0.0) {
          val hz = notes[k]
          val env = (1.0 - exp(-dt * 95.0)) * exp(-dt * (4.2 - k * 0.3))
          val modIndex = (2.1 * exp(-dt * 7.5)) + 0.35
          // Classic YM2612 detuned FM electric-bell pair
          val fm1 = sin(TWO_PI * hz * dt + modIndex * sin(TWO_PI * hz * 2.0 * dt))
          val fm2 = sin(TWO_PI * (hz * 1.004) * dt + modIndex * sin(TWO_PI * (hz * 2.008) * dt))
          acc += (fm1 + fm2) * 0.14 * env
        }
      }
      out[i] = acc
    }
    return normalize16Bit(out, peak = 0.86)
  }

  private class FastRng(seed: Int) {
    private var state = if (seed == 0) 0x51A7F3 else seed
    private var holdCounter = 0
    private var heldVal = 0.0

    fun nextWhite(): Double {
      var x = state
      x = x xor (x shl 13)
      x = x xor (x ushr 17)
      x = x xor (x shl 5)
      state = x
      return x.toDouble() / 2147483648.0
    }

    fun next01(): Double = (nextWhite() * 0.5 + 0.5).coerceIn(0.0, 0.999999)

    fun nextHeldNoise(period: Int): Double {
      holdCounter--
      if (holdCounter <= 0) {
        holdCounter = period.coerceAtLeast(1)
        heldVal = nextWhite()
      }
      return heldVal
    }
  }

  private fun normalize16Bit(src: DoubleArray, peak: Double): ShortArray {
    var maxAbs = 1e-6
    for (s in src) {
      val a = abs(s)
      if (a > maxAbs) maxAbs = a
    }
    val scale = peak / maxAbs
    val pcm = ShortArray(src.size)
    for (i in src.indices) {
      val v = (src[i] * scale).coerceIn(-1.0, 1.0)
      // Subtle 10-bit arcade DAC shaping (512 steps) for crisp authentic 16-bit clarity
      val shaped = floor(v * 255.0 + 0.5) / 255.0
      pcm[i] = (shaped * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort()
    }
    return pcm
  }
}
