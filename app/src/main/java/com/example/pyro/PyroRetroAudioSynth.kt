package com.example.pyro

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure 8-bit chiptune DSP synthesizer modeling classic NES 2A03 / Game Boy DMG sound hardware:
 * - Stepped-period 15-bit & 7-bit LFSR noise channels (authentic retro explosions & crackles)
 * - 12.5%, 25%, and 50% duty-cycle pulse wave generators (whistles, arpeggios, lasers, chimes)
 * - 4-bit quantized 32-step triangle wave bass channel (punchy retro sub-thumps & booms)
 * - Authentic stepped frame-rate (~60 Hz) pitch & volume envelopes with 4-bit DAC stepping
 */
object PyroRetroAudioSynth {
  const val SAMPLE_RATE = PyroAudioSynth.SAMPLE_RATE
  private const val FRAME_SAMPLES = SAMPLE_RATE / 60 // ~735 samples per 60Hz NES APU frame

  /** Small crisp 8-bit arcade firework pop: punchy pulse drop + snappy LFSR noise puff. */
  fun synthRetroSmallAerialBreak(): ShortArray {
    val n = (SAMPLE_RATE * 0.42).toInt()
    val out = DoubleArray(n)
    val lfsr = RetroLfsr(0x2B41, shortMode = false)
    var pulsePhase = 0.0
    var triPhase = 0.0

    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val frame = i / FRAME_SAMPLES
      // Fast downward 25% pulse pitch sweep ("PEW!")
      val pFreq = (920.0 * exp(-frame * 0.34)).coerceAtLeast(140.0)
      pulsePhase = (pulsePhase + pFreq / SAMPLE_RATE) % 1.0
      val pulse = if (pulsePhase < 0.25) 1.0 else -1.0
      val pulseEnv = quantize4Bit(exp(-t * 20.0))

      // Snappy stepped LFSR explosion burst
      val noisePeriod = 10 + (frame * 5).coerceAtMost(75)
      val noise = lfsr.nextSample(noisePeriod)
      val noiseEnv = quantize4Bit(exp(-t * 7.8))

      // Crisp 8-bit triangle punch
      val triFreq = (180.0 * exp(-frame * 0.28)).coerceAtLeast(62.0)
      triPhase = (triPhase + triFreq / SAMPLE_RATE) % 1.0
      val tri = triangle4Bit(triPhase) * quantize4Bit(exp(-t * 14.0))

      out[i] = pulse * pulseEnv * 0.30 + noise * noiseEnv * 0.56 + tri * 0.42
    }
    return normalizeRetro(out, peak = 0.88)
  }

  /** Classic medium 8-bit arcade explosion: descending LFSR noise clock + triangle bass drop. */
  fun synthRetroMediumAerialBoom(): ShortArray {
    val n = (SAMPLE_RATE * 0.78).toInt()
    val out = DoubleArray(n)
    val lfsr = RetroLfsr(0x6D37, shortMode = false)
    var triPhase = 0.0
    var pulsePhase = 0.0

    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val frame = i / FRAME_SAMPLES

      // Stepped NES noise periods getting progressively deeper & crunchier
      val period =
        when {
          frame < 2 -> 6
          frame < 5 -> 14
          frame < 10 -> 28
          frame < 18 -> 46
          frame < 28 -> 72
          else -> 108
        }
      val noise = lfsr.nextSample(period)
      val noiseEnv = quantize4Bit(exp(-t * 4.2) * (1.0 - exp(-t * 160.0)))

      // Deep NES triangle bass bomb drop
      val triFreq = (158.0 * exp(-frame * 0.14)).coerceAtLeast(48.0)
      triPhase = (triPhase + triFreq / SAMPLE_RATE) % 1.0
      val tri = triangle4Bit(triPhase) * quantize4Bit(exp(-t * 6.0))

      // Initial square impact snap
      val pFreq = (520.0 * exp(-frame * 0.45)).coerceAtLeast(95.0)
      pulsePhase = (pulsePhase + pFreq / SAMPLE_RATE) % 1.0
      val pulse = (if (pulsePhase < 0.125) 1.0 else -1.0) * quantize4Bit(exp(-t * 28.0))

      out[i] = noise * noiseEnv * 0.62 + tri * 0.54 + pulse * 0.26
    }
    return normalizeRetro(out, peak = 0.92)
  }

  /** Massive 8-bit boss-finale explosion: rumbling stepped LFSR + double-hit triangle earthquake. */
  fun synthRetroHeavyFestivalBoom(): ShortArray {
    val n = (SAMPLE_RATE * 1.15).toInt()
    val out = DoubleArray(n)
    val lfsrLong = RetroLfsr(0x7F1D, shortMode = false)
    val lfsrMetal = RetroLfsr(0x3C59, shortMode = true)
    var triPhase = 0.0
    var subPulsePhase = 0.0

    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val frame = i / FRAME_SAMPLES

      // Slow-clocked crunchy arcade bass rumble + secondary echo step
      val echoBoost = if (frame in 6..11) 1.22 else if (frame in 16..22) 1.10 else 1.0
      val period = (8 + frame * 4).coerceAtMost(145)
      val n1 = lfsrLong.nextSample(period)
      val n2 = lfsrMetal.nextSample((period * 0.65).toInt().coerceAtLeast(6))
      val env = quantize4Bit((exp(-t * 2.8) * echoBoost).coerceAtMost(1.0))

      // Heavy stepped triangle bass sweep (135 Hz -> 36 Hz)
      val triFreq = (135.0 * exp(-frame * 0.095)).coerceAtLeast(36.0)
      triPhase = (triPhase + triFreq / SAMPLE_RATE) % 1.0
      val tri = triangle4Bit(triPhase) * quantize4Bit(exp(-t * 3.8))

      // Gritty 50% low square sub-growl
      val sqFreq = (74.0 * exp(-frame * 0.07)).coerceAtLeast(32.0)
      subPulsePhase = (subPulsePhase + sqFreq / SAMPLE_RATE) % 1.0
      val sq = (if (subPulsePhase < 0.5) 1.0 else -1.0) * quantize4Bit(exp(-t * 5.2))

      out[i] = (n1 * 0.54 + n2 * 0.16) * env + tri * 0.58 + sq * 0.24
    }
    return normalizeRetro(out, peak = 0.95)
  }

  /** Gentle 8-bit falling-leaves / willow sky puff: soft triangle + airy sparkle chime. */
  fun synthRetroSoftSkyBreak(): ShortArray {
    val n = (SAMPLE_RATE * 0.62).toInt()
    val out = DoubleArray(n)
    val lfsr = RetroLfsr(0x4A23, shortMode = false)
    val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50) // C5 E5 G5 C6
    var pulsePhase = 0.0
    var triPhase = 0.0

    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val frame = i / FRAME_SAMPLES
      val noteHz = notes[(frame / 2) % notes.size]
      pulsePhase = (pulsePhase + noteHz / SAMPLE_RATE) % 1.0
      val pulse = (if (pulsePhase < 0.5) 1.0 else -1.0) * quantize4Bit(exp(-t * 5.5))

      val triHz = (196.0 * exp(-frame * 0.12)).coerceAtLeast(82.0)
      triPhase = (triPhase + triHz / SAMPLE_RATE) % 1.0
      val tri = triangle4Bit(triPhase) * quantize4Bit(exp(-t * 7.0))

      val puff = lfsr.nextSample(20 + frame * 2) * quantize4Bit(exp(-t * 6.5))
      out[i] = pulse * 0.28 + tri * 0.42 + puff * 0.34
    }
    return normalizeRetro(out, peak = 0.80)
  }

  /** Blinding 8-bit Salute Mega-Bomb: screeching pulse slam + violent stepped arcade blast. */
  fun synthRetroSaluteReport(): ShortArray {
    val n = (SAMPLE_RATE * 0.95).toInt()
    val out = DoubleArray(n)
    val lfsr = RetroLfsr(0x1E7B, shortMode = false)
    val lfsrShort = RetroLfsr(0x5531, shortMode = true)
    var pulsePhase = 0.0
    var triPhase = 0.0

    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val frame = i / FRAME_SAMPLES

      // Brutal high-to-low 12.5% pulse thunderclap
      val pFreq = (1760.0 * exp(-frame * 0.42)).coerceAtLeast(55.0)
      pulsePhase = (pulsePhase + pFreq / SAMPLE_RATE) % 1.0
      val pulse = (if (pulsePhase < 0.125) 1.0 else -1.0) * quantize4Bit(exp(-t * 10.5))

      // Staggered dual-peak NES screen-nuke LFSR blast
      val gate = if (frame == 2 || frame == 5) 0.55 else 1.0
      val noise =
        lfsr.nextSample(4 + frame * 4) * 0.68 + lfsrShort.nextSample(3 + frame * 2) * 0.32
      val noiseEnv = quantize4Bit(exp(-t * 3.4) * gate)

      val triFreq = (160.0 * exp(-frame * 0.11)).coerceAtLeast(38.0)
      triPhase = (triPhase + triFreq / SAMPLE_RATE) % 1.0
      val tri = triangle4Bit(triPhase) * quantize4Bit(exp(-t * 4.5))

      out[i] = pulse * 0.44 + noise * noiseEnv * 0.66 + tri * 0.54
    }
    return normalizeRetro(out, peak = 0.96)
  }

  /** 8-bit Dragon-Egg crackle storm: rapid-fire stepped coin/spark blips & metallic LFSR snaps. */
  fun synthRetroCrackleStorm(): ShortArray {
    val n = (SAMPLE_RATE * 0.85).toInt()
    val out = DoubleArray(n)
    val lfsr = RetroLfsr(0x61C9, shortMode = true)
    var rng = 0x493A1B
    fun nextRand(): Double {
      rng = rng * 1664525 + 1013904223
      return ((rng ushr 8) and 0xFFFFFF).toDouble() / 16777216.0
    }

    val burstCount = 26
    for (b in 0 until burstCount) {
      val onset = (nextRand().pow(1.2) * (n - 1800)).toInt().coerceAtLeast(0)
      val dur = (700 + nextRand() * 1100).toInt()
      val pitch = 1100.0 + nextRand() * 2100.0
      val usePulse = nextRand() < 0.45
      val period = 3 + (nextRand() * 14).toInt()
      var phase = 0.0
      for (j in 0 until dur) {
        val idx = onset + j
        if (idx >= n) break
        val u = j.toDouble() / dur
        val env = quantize4Bit((1.0 - u) * (1.0 - u))
        val sig =
          if (usePulse) {
            phase = (phase + (pitch * (1.0 - u * 0.45)) / SAMPLE_RATE) % 1.0
            if (phase < 0.25) 0.55 else -0.55
          } else {
            lfsr.nextSample(period) * 0.85
          }
        out[idx] += sig * env * 0.42
      }
    }
    return normalizeRetro(out, peak = 0.88)
  }

  /** Crisp 4-way 8-bit Crossette split: rapid dual-pitch arcade laser blip + tight noise snap. */
  fun synthRetroCrossetteSnap(): ShortArray {
    val n = (SAMPLE_RATE * 0.22).toInt()
    val out = DoubleArray(n)
    val lfsr = RetroLfsr(0x2F85, shortMode = true)
    var phase = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val frame = i / (FRAME_SAMPLES / 2)
      val freq = if (frame % 2 == 0) 1568.0 else 1046.5
      phase = (phase + (freq * exp(-t * 5.0)) / SAMPLE_RATE) % 1.0
      val pulse = (if (phase < 0.25) 1.0 else -1.0) * quantize4Bit(exp(-t * 18.0))
      val snap = lfsr.nextSample(5 + frame * 3) * quantize4Bit(exp(-t * 24.0))
      out[i] = pulse * 0.46 + snap * 0.56
    }
    return normalizeRetro(out, peak = 0.85)
  }

  /** 8-bit Metallic Flitter / Glitter: sparkling high-speed NES major-7th star arpeggio! */
  fun synthRetroMetallicFlitter(): ShortArray {
    val n = (SAMPLE_RATE * 0.85).toInt()
    val out = DoubleArray(n)
    val notes = doubleArrayOf(1046.50, 1318.51, 1567.98, 1975.53, 2093.00, 1567.98)
    var phase = 0.0
    val lfsr = RetroLfsr(0x39B7, shortMode = true)
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val step = i / (FRAME_SAMPLES * 2)
      val freq = notes[step % notes.size]
      phase = (phase + freq / SAMPLE_RATE) % 1.0
      val duty = if (step % 2 == 0) 0.125 else 0.25
      val pulse = if (phase < duty) 1.0 else -1.0
      val env = quantize4Bit(exp(-t * 3.8) * (1.0 - exp(-t * 45.0)))
      val shimmer = lfsr.nextSample(4) * quantize4Bit(exp(-t * 5.2)) * 0.22
      out[i] = pulse * env * 0.48 + shimmer
    }
    return normalizeRetro(out, peak = 0.78)
  }

  /** 8-bit Charcoal Rain / Willow cascade: gently cascading stepped pixel-rain notes + soft LFSR. */
  fun synthRetroCharcoalRain(): ShortArray {
    val n = (SAMPLE_RATE * 1.10).toInt()
    val out = DoubleArray(n)
    val lfsr = RetroLfsr(0x72A1, shortMode = false)
    val scale = doubleArrayOf(880.0, 783.99, 659.25, 587.33, 523.25, 440.0, 392.0, 329.63)
    var triPhase = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val step = (i / (FRAME_SAMPLES * 3)).coerceAtMost(scale.lastIndex)
      val freq = scale[step]
      triPhase = (triPhase + freq / SAMPLE_RATE) % 1.0
      val env = quantize4Bit(exp(-t * 2.4) * (1.0 - exp(-t * 24.0)))
      val tri = triangle4Bit(triPhase) * 0.34
      val rain = lfsr.nextSample(18 + step * 6) * 0.36
      out[i] = (tri + rain) * env
    }
    return normalizeRetro(out, peak = 0.74)
  }

  /** 8-bit Whistle Screamer: classic NES arcade falling-missile vibrato pulse sweep! */
  fun synthRetroWhistleScreamer(): ShortArray {
    val n = (SAMPLE_RATE * 0.85).toInt()
    val out = DoubleArray(n)
    var phase = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val frame = i / FRAME_SAMPLES
      val vib = sin(t * 2.0 * PI * 19.0) * 140.0
      val base = 2480.0 - frame * 36.0 + vib
      val steppedFreq = (floor(base / 28.0) * 28.0).coerceIn(480.0, 2900.0)
      phase = (phase + steppedFreq / SAMPLE_RATE) % 1.0
      val pulse = if (phase < 0.25) 1.0 else -1.0
      val env = quantize4Bit(exp(-t * 2.8) * (1.0 - exp(-t * 50.0)))
      out[i] = pulse * env * 0.56
    }
    return normalizeRetro(out, peak = 0.80)
  }

  /** 8-bit Hummer / Tourbillon Buzz: classic Galaga/UFO rapid alternating square warble! */
  fun synthRetroHummerBuzz(): ShortArray {
    val n = (SAMPLE_RATE * 0.78).toInt()
    val out = DoubleArray(n)
    var phase = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val step = i / (FRAME_SAMPLES * 2)
      val base = if (step % 2 == 0) 640.0 else 430.0
      val freq = (base * (1.0 - t * 0.28)).coerceAtLeast(220.0)
      phase = (phase + freq / SAMPLE_RATE) % 1.0
      val sq = if (phase < 0.5) 1.0 else -1.0
      val env = quantize4Bit(exp(-t * 3.0) * (1.0 - exp(-t * 40.0)))
      out[i] = sq * env * 0.54
    }
    return normalizeRetro(out, peak = 0.80)
  }

  /** 8-bit Mortar Cannon Launch: punchy NES triangle "BOOMP!" + short rising pulse kick. */
  fun synthRetroMortarThump(): ShortArray {
    val n = (SAMPLE_RATE * 0.34).toInt()
    val out = DoubleArray(n)
    val lfsr = RetroLfsr(0x5B17, shortMode = false)
    var triPhase = 0.0
    var pulsePhase = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val frame = i / FRAME_SAMPLES
      val triHz = (210.0 * exp(-frame * 0.26)).coerceAtLeast(58.0)
      triPhase = (triPhase + triHz / SAMPLE_RATE) % 1.0
      val tri = triangle4Bit(triPhase) * quantize4Bit(exp(-t * 11.0))

      val pHz = (160.0 + frame * 52.0).coerceAtMost(880.0)
      pulsePhase = (pulsePhase + pHz / SAMPLE_RATE) % 1.0
      val pulse = (if (pulsePhase < 0.25) 1.0 else -1.0) * quantize4Bit(exp(-t * 14.0))

      val pop = lfsr.nextSample(16 + frame * 4) * quantize4Bit(exp(-t * 22.0))
      out[i] = tri * 0.62 + pulse * 0.36 + pop * 0.38
    }
    return normalizeRetro(out, peak = 0.90)
  }

  /** 8-bit Rising Rocket Comet: classic ascending NES jump/rocket sweep + stepped LFSR trail. */
  fun synthRetroRisingWhoosh(): ShortArray {
    val n = (SAMPLE_RATE * 0.66).toInt()
    val out = DoubleArray(n)
    val lfsr = RetroLfsr(0x41D3, shortMode = false)
    var phase = 0.0
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val frame = i / FRAME_SAMPLES
      val freq = (260.0 + frame * 48.0).coerceAtMost(1950.0)
      phase = (phase + freq / SAMPLE_RATE) % 1.0
      val pulse = (if (phase < 0.125) 1.0 else -1.0) * quantize4Bit(exp(-t * 2.8) * (1.0 - exp(-t * 32.0)))
      val trail = lfsr.nextSample((26 - frame / 2).coerceAtLeast(6)) * quantize4Bit(exp(-t * 3.4))
      out[i] = pulse * 0.44 + trail * 0.34
    }
    return normalizeRetro(out, peak = 0.80)
  }

  /** Iconic 4-note 8-bit power-up chime (C5 -> E5 -> G5 -> C6) played when entering 8-bit mode. */
  fun synthRetroModeEnterChime(): ShortArray {
    val noteDurSec = 0.068
    val totalSec = noteDurSec * 4.0 + 0.18
    val n = (SAMPLE_RATE * totalSec).toInt()
    val out = DoubleArray(n)
    val leadNotes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50)
    val bassNotes = doubleArrayOf(261.63, 329.63, 392.00, 523.25)
    var leadPhase = 0.0
    var bassPhase = 0.0

    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val noteIdx = (t / noteDurSec).toInt().coerceAtMost(3)
      val noteLocalT = t - noteIdx * noteDurSec
      val leadHz = leadNotes[noteIdx]
      val bassHz = bassNotes[noteIdx]

      leadPhase = (leadPhase + leadHz / SAMPLE_RATE) % 1.0
      bassPhase = (bassPhase + bassHz / SAMPLE_RATE) % 1.0

      val leadEnv =
        if (noteIdx < 3) quantize4Bit(exp(-noteLocalT * 10.0))
        else quantize4Bit(exp(-noteLocalT * 6.5))
      val bassEnv = quantize4Bit(exp(-noteLocalT * 8.0))

      val lead = (if (leadPhase < 0.25) 1.0 else -1.0) * leadEnv * 0.50
      val bass = triangle4Bit(bassPhase) * bassEnv * 0.44
      out[i] = lead + bass
    }
    return normalizeRetro(out, peak = 0.84)
  }

  /** Warm crystalline harmonic shimmer played when returning to Luminous OLED mode. */
  fun synthLuminousModeEnterChime(): ShortArray {
    val n = (SAMPLE_RATE * 0.56).toInt()
    val out = DoubleArray(n)
    val freqs = doubleArrayOf(523.25, 659.25, 783.99, 1174.66) // Warm Cmaj9 bloom
    for (i in 0 until n) {
      val t = i.toDouble() / SAMPLE_RATE
      val attack = 1.0 - exp(-t * 55.0)
      val decay = exp(-t * 5.8)
      var acc = 0.0
      for (k in freqs.indices) {
        val stagger = (t - k * 0.022).coerceAtLeast(0.0)
        if (stagger > 0.0) {
          val env = (1.0 - exp(-stagger * 70.0)) * exp(-stagger * (5.2 + k * 0.9))
          acc += sin(2.0 * PI * freqs[k] * stagger) * env * (0.36 - k * 0.05)
        }
      }
      out[i] = acc * attack * (0.65 + 0.35 * decay)
    }
    return normalizeRetro(out, peak = 0.72, quantizeOutput = false)
  }

  /** Classic NES 15-bit (long) / 7-bit (short metallic) Linear Feedback Shift Register. */
  private class RetroLfsr(seed: Int, private val shortMode: Boolean) {
    private var reg: Int = if (seed == 0) 1 else seed and 0x7FFF
    private var counter: Int = 0
    private var held: Double = 1.0

    fun nextSample(periodSamples: Int): Double {
      counter--
      if (counter <= 0) {
        counter = periodSamples.coerceAtLeast(1)
        val tapBit = if (shortMode) (reg shr 6) and 1 else (reg shr 1) and 1
        val feedback = (reg and 1) xor tapBit
        reg = (reg ushr 1) or (feedback shl 14)
        held = if ((reg and 1) == 0) 1.0 else -1.0
      }
      return held
    }
  }

  /** 4-bit quantized 32-step NES triangle wave (-1..+1). */
  private fun triangle4Bit(phase01: Double): Double {
    val step = (phase01 * 32.0).toInt().coerceIn(0, 31)
    val level = if (step < 16) 15 - step else step - 16
    return (level / 7.5) - 1.0
  }

  /** Authentic 4-bit NES hardware volume envelope stepping (16 discrete levels). */
  private fun quantize4Bit(v: Double): Double {
    val c = v.coerceIn(0.0, 1.0)
    return floor(c * 15.0 + 0.5) / 15.0
  }

  private fun normalizeRetro(
    src: DoubleArray,
    peak: Double,
    quantizeOutput: Boolean = true,
  ): ShortArray {
    var maxAbs = 1e-6
    for (s in src) {
      val a = abs(s)
      if (a > maxAbs) maxAbs = a
    }
    val scale = peak / maxAbs
    val pcm = ShortArray(src.size)
    for (i in src.indices) {
      val v = (src[i] * scale).coerceIn(-1.0, 1.0)
      // Subtle 6-bit DAC stepping gives genuine crisp 8-bit hardware grit without harsh aliasing
      val shaped = if (quantizeOutput) floor(v * 31.0 + 0.5) / 31.0 else v
      pcm[i] = (shaped * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort()
    }
    return pcm
  }
}
