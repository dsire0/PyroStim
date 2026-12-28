package com.example.pyro

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Pure-Kotlin 44.1 kHz procedural pyrotechnic & aviation DSP synthesizer.
 *
 * Models real outdoor lakefront firework acoustics:
 * - Asymmetric N-wave shock fronts (3–12 ms)
 * - Psychoacoustic 90–350 Hz saturated low-mid chest thump + 38–85 Hz headphone sub-bass
 * - Air-absorbed broadband blast roar
 * - Multi-tap lakefront water/ground double-thud & 1.1–2.5 s rolling sky reverberation
 * - 34-snap stochastic granular Dragon-Egg crackle storms
 * - Gritty saturated saw/triangle whistles and chopping AM+FM Doppler hummers
 */
object PyroAudioSynth {
  const val SAMPLE_RATE = 44100
  private const val TWO_PI = (PI * 2.0).toFloat()

  // Prime-spaced lakefront shoreline & cloud reflection taps (seconds)
  private val lakefrontTapTimesSec =
    floatArrayOf(0.038f, 0.089f, 0.137f, 0.193f, 0.257f, 0.331f, 0.419f, 0.521f, 0.641f, 0.787f)
  private val lakefrontTapGains =
    floatArrayOf(0.36f, 0.28f, 0.24f, 0.20f, 0.17f, 0.14f, 0.11f, 0.09f, 0.07f, 0.05f)

  /** Small 2–3" high-altitude aerial shell: crisp distant hollow crack + light 1.05s sky echo. */
  fun synthSmallAerialBreak(): ShortArray {
    val drySamples = (SAMPLE_RATE * 0.28f).toInt()
    val dry = FloatArray(drySamples)
    val rng = Random(1009)

    var phase = 0.0
    var lp1 = 0.0
    var lp2 = 0.0

    for (i in 0 until drySamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val nWave = nWaveShock(t, 0.0045f) * 0.72f

      // Hollow aerial body (190 Hz -> 105 Hz) with warm 2nd harmonic for phone-speaker presence
      val freq = 105.0 + 95.0 * exp(-t * 28.0)
      phase += TWO_PI * freq / SAMPLE_RATE
      val env = exp(-t * 15.0) * (1.0 - exp(-t * 420.0))
      val body = (sin(phase) * 0.72 + sin(phase * 2.0) * 0.32) * env

      // Air-absorbed broadband crack noise
      val white = rng.nextDouble() * 2.0 - 1.0
      val cut = 0.06 + 0.22 * exp(-t * 22.0)
      lp1 += cut * (white - lp1)
      lp2 += (cut * 0.75) * (lp1 - lp2)
      val blast = lp2 * exp(-t * 14.0) * 1.45

      dry[i] = (nWave + body + blast).toFloat()
    }

    return applyLakefrontAcoustics(
      dry = dry,
      totalDurationSec = 1.15f,
      scatterMix = 0.42f,
      rollMix = 0.30f,
      rollDecayRate = 2.6f,
      masterGain = 0.92f,
    )
  }

  /** Soft low-velocity open-sky opening for Horsetails, Falling Leaves, Ghost Shells & soft Willows. */
  fun synthSoftSkyBreak(): ShortArray {
    val drySamples = (SAMPLE_RATE * 0.45f).toInt()
    val dry = FloatArray(drySamples)
    val rng = Random(1103)

    var phase = 0.0
    var lp1 = 0.0
    var lp2 = 0.0

    for (i in 0 until drySamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val nWave = nWaveShock(t, 0.006f) * 0.28f

      // Warm muffled low-mid hollow puff (150 Hz -> 76 Hz)
      val freq = 76.0 + 74.0 * exp(-t * 14.0)
      phase += TWO_PI * freq / SAMPLE_RATE
      val env = exp(-t * 7.8) * (1.0 - exp(-t * 140.0))
      val body = (sin(phase) * 0.70 + sin(phase * 2.0) * 0.34) * env

      val white = rng.nextDouble() * 2.0 - 1.0
      val cut = 0.032 + 0.095 * exp(-t * 9.0)
      lp1 += cut * (white - lp1)
      lp2 += (cut * 0.70) * (lp1 - lp2)
      val puff = lp2 * exp(-t * 6.5) * (1.0 - exp(-t * 95.0)) * 1.65

      dry[i] = (nWave + body + puff).toFloat()
    }

    return applyLakefrontAcoustics(
      dry = dry,
      totalDurationSec = 1.50f,
      scatterMix = 0.48f,
      rollMix = 0.44f,
      rollDecayRate = 2.05f,
      masterGain = 0.94f,
    )
  }

  /**
   * Workhorse 5–6" aerial shell break: crisp N-wave crack + rich 95–300 Hz phone-and-headphone
   * hollow chest punch + 1.85s lakefront rolling echo.
   */
  fun synthMediumAerialBoom(): ShortArray {
    val drySamples = (SAMPLE_RATE * 0.55f).toInt()
    val dry = FloatArray(drySamples)
    val rng = Random(2027)

    var phaseSub = 0.0
    var phasePunch = 0.0
    var lp1 = 0.0
    var lp2 = 0.0

    for (i in 0 until drySamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val nWave = nWaveShock(t, 0.0075f) * 1.05f

      // Headphone sub core (54 Hz) + phone-speaker chest thump (110 -> 240 Hz harmonics)
      val subFreq = 52.0 + 68.0 * exp(-t * 18.0)
      phaseSub += TWO_PI * subFreq / SAMPLE_RATE
      val punchFreq = 112.0 + 135.0 * exp(-t * 22.0)
      phasePunch += TWO_PI * punchFreq / SAMPLE_RATE

      val bodyEnv = exp(-t * 7.2) * (1.0 - exp(-t * 360.0))
      val punch = (sin(phaseSub) * 0.62 + sin(phasePunch) * 0.56 + sin(phasePunch * 1.5) * 0.24) * bodyEnv

      // Air-absorbed broadband sky blast roar
      val white = rng.nextDouble() * 2.0 - 1.0
      val cut = 0.042 + 0.20 * exp(-t * 11.0)
      lp1 += cut * (white - lp1)
      lp2 += (cut * 0.68) * (lp1 - lp2)
      val roar = lp2 * exp(-t * 6.0) * (1.0 - exp(-t * 240.0)) * 1.85

      dry[i] = (nWave + punch + roar).toFloat()
    }

    return applyLakefrontAcoustics(
      dry = dry,
      totalDurationSec = 1.90f,
      scatterMix = 0.56f,
      rollMix = 0.62f,
      rollDecayRate = 1.65f,
      masterGain = 1.05f,
    )
  }

  /**
   * Massive 10–12" festival aerial boom: heavy N-wave shock front + deep 38–85 Hz sub-bass paired
   * with warmly saturated 95–320 Hz chest harmonics + cavernous 2.45s lakefront thunder roll.
   */
  fun synthHeavyFestivalBoom(): ShortArray {
    val drySamples = (SAMPLE_RATE * 0.78f).toInt()
    val dry = FloatArray(drySamples)
    val rng = Random(1013)

    var phaseSub = 0.0
    var phasePunch = 0.0
    var lp1 = 0.0
    var lp2 = 0.0

    for (i in 0 until drySamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val nWave = nWaveShock(t, 0.010f) * 1.32f

      val subFreq = 38.0 + 78.0 * exp(-t * 14.0)
      phaseSub += TWO_PI * subFreq / SAMPLE_RATE
      val punchFreq = 98.0 + 165.0 * exp(-t * 18.0)
      phasePunch += TWO_PI * punchFreq / SAMPLE_RATE

      val bodyEnv = exp(-t * 4.8) * (1.0 - exp(-t * 320.0))
      val harmonicCore =
        tanh((sin(phaseSub) * 0.88 + sin(phasePunch) * 0.68 + sin(phasePunch * 1.5) * 0.30) * 1.25) *
          bodyEnv

      val white = rng.nextDouble() * 2.0 - 1.0
      val cut = 0.036 + 0.24 * exp(-t * 8.5)
      lp1 += cut * (white - lp1)
      lp2 += (cut * 0.62) * (lp1 - lp2)
      val blastRoar = lp2 * exp(-t * 4.0) * (1.0 - exp(-t * 210.0)) * 2.15

      dry[i] = (nWave + harmonicCore + blastRoar).toFloat()
    }

    return applyLakefrontAcoustics(
      dry = dry,
      totalDurationSec = 2.45f,
      scatterMix = 0.66f,
      rollMix = 0.80f,
      rollDecayRate = 1.32f,
      masterGain = 1.15f,
    )
  }

  /**
   * Salute Flash Report: violent supersonic N-wave whip-crack + full-bandwidth shock punch +
   * cavernous 2.65s lakefront rolling thunderclap.
   */
  fun synthSaluteReport(): ShortArray {
    val drySamples = (SAMPLE_RATE * 0.72f).toInt()
    val dry = FloatArray(drySamples)
    val rng = Random(9011)

    var phaseSub = 0.0
    var phasePunch = 0.0
    var lp1 = 0.0
    var lp2 = 0.0

    for (i in 0 until drySamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val nWave = nWaveShock(t, 0.0115f) * 1.85f
      val whipCrack =
        if (t < 0.028f) (rng.nextDouble() * 2.0 - 1.0) * exp((-t / 0.0065f).toDouble()) * 2.1
        else 0.0

      val subFreq = 34.0 + 105.0 * exp(-t * 17.0)
      phaseSub += TWO_PI * subFreq / SAMPLE_RATE
      val punchFreq = 104.0 + 190.0 * exp(-t * 21.0)
      phasePunch += TWO_PI * punchFreq / SAMPLE_RATE

      val bodyEnv = exp(-t * 4.2) * (1.0 - exp(-t * 700.0))
      val shockBody =
        tanh((sin(phaseSub) * 0.95 + sin(phasePunch) * 0.80 + sin(phasePunch * 2.0) * 0.35) * 1.45) *
          bodyEnv

      val white = rng.nextDouble() * 2.0 - 1.0
      val cut = 0.040 + 0.34 * exp(-t * 7.0)
      lp1 += cut * (white - lp1)
      lp2 += (cut * 0.60) * (lp1 - lp2)
      val thunderBlast = lp2 * exp(-t * 3.4) * 2.35

      dry[i] = (nWave + whipCrack + shockBody + thunderBlast).toFloat()
    }

    return applyLakefrontAcoustics(
      dry = dry,
      totalDurationSec = 2.65f,
      scatterMix = 0.74f,
      rollMix = 0.92f,
      rollDecayRate = 1.18f,
      masterGain = 1.25f,
    )
  }

  /**
   * Dense granular Dragon-Egg Crackle Storm: 34 stochastic overlapping high-passed micro-snaps
   * spread across 0.82s with open-sky scatter — sounds like frying static / pebbles on tin.
   */
  fun synthGranularCrackleStorm(): ShortArray {
    val durationSec = 0.84f
    val totalSamples = (SAMPLE_RATE * durationSec).toInt()
    val buf = FloatArray(totalSamples)
    val rng = Random(4057)

    // Scatter 34 randomized sharp micro-explosions peaking early-mid and tapering naturally
    val snapCount = 34
    for (s in 0 until snapCount) {
      val startSec = rng.nextFloat().let { it * it } * 0.62f // Denser cluster at onset, natural tail
      val startIdx = (startSec * SAMPLE_RATE).toInt()
      val snapDurSec = 0.008f + rng.nextFloat() * 0.014f
      val snapSamples = (snapDurSec * SAMPLE_RATE).toInt()
      val gain = 0.38f + rng.nextFloat() * 0.72f
      val hpCoeff = 0.68f + rng.nextFloat() * 0.20f

      var prevW = 0.0
      var hp = 0.0
      for (k in 0 until snapSamples) {
        val idx = startIdx + k
        if (idx >= totalSamples) break
        val lt = k.toFloat() / SAMPLE_RATE
        val w = rng.nextDouble() * 2.0 - 1.0
        hp = hpCoeff * (hp + w - prevW)
        prevW = w
        val env = exp((-lt / (snapDurSec * 0.26f)).toDouble())
        val pop = (nWaveShock(lt, 0.0018f) * 0.45 + hp * 1.45) * env * gain
        buf[idx] += pop.toFloat()
      }
    }

    // Add subtle open-sky lakefront slapback so the crackle sits naturally in the sky
    val out = ShortArray(totalSamples)
    val echoOffset1 = (0.042f * SAMPLE_RATE).toInt()
    val echoOffset2 = (0.115f * SAMPLE_RATE).toInt()
    var lpEcho = 0.0
    for (i in 0 until totalSamples) {
      var sample = buf[i].toDouble()
      val e1 = if (i >= echoOffset1) buf[i - echoOffset1] * 0.24 else 0.0
      val e2 = if (i >= echoOffset2) buf[i - echoOffset2] * 0.14 else 0.0
      lpEcho += 0.18 * ((e1 + e2) - lpEcho)
      sample += lpEcho
      val fade = if (i > totalSamples - 1200) (totalSamples - i) / 1200.0 else 1.0
      out[i] = (tanh(sample * 1.15) * fade * 29500.0).toInt().coerceIn(-32767, 32767).toShort()
    }
    return out
  }

  /** Crisp mid-air Crossette split report with hollow aerial body and 0.72s open-sky echo. */
  fun synthCrossetteAerialSnap(): ShortArray {
    val drySamples = (SAMPLE_RATE * 0.20f).toInt()
    val dry = FloatArray(drySamples)
    val rng = Random(5077)
    var phase = 0.0
    var lp = 0.0

    for (i in 0 until drySamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val nWave = nWaveShock(t, 0.0038f) * 0.92f
      val freq = 135.0 + 185.0 * exp(-t * 32.0)
      phase += TWO_PI * freq / SAMPLE_RATE
      val tone = (sin(phase) * 0.65 + sin(phase * 2.0) * 0.30) * exp(-t * 18.0)

      val w = rng.nextDouble() * 2.0 - 1.0
      lp += 0.22 * (w - lp)
      val snap = lp * exp(-t * 16.0) * 1.45

      dry[i] = (nWave + tone + snap).toFloat()
    }

    return applyLakefrontAcoustics(
      dry = dry,
      totalDurationSec = 0.78f,
      scatterMix = 0.38f,
      rollMix = 0.24f,
      rollDecayRate = 3.2f,
      masterGain = 0.95f,
    )
  }

  /** Gritty saturated triangle+sawtooth resonant pyrotechnic whistle (2.0–4.4 kHz + vibrato). */
  fun synthWhistleScreamer(): ShortArray {
    val durationSec = 0.84f
    val totalSamples = (SAMPLE_RATE * durationSec).toInt()
    val out = ShortArray(totalSamples)
    val rng = Random(6113)

    var phase = 0.0
    var prevW = 0.0
    var hp = 0.0
    var bpLow = 0.0
    var bpBand = 0.0

    for (i in 0 until totalSamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val u = t / durationSec
      // Rapid unstable pitch rise to ~4.1kHz then screeching drop with 21 Hz LFO vibrato
      val vibrato = 145.0 * sin(t * TWO_PI * 21.0)
      val baseFreq = 1950.0 + 2150.0 * sin(u * PI * 0.92) * exp(-u * 0.9) + vibrato
      phase = (phase + baseFreq / SAMPLE_RATE) % 1.0

      // Gritty triangle + sawtooth blend pushed through warm saturation
      val tri = 4.0 * kotlin.math.abs(phase - 0.5) - 1.0
      val saw = 2.0 * phase - 1.0
      val raw = tanh((tri * 0.65 + saw * 0.45) * 1.8)

      // Simple state-variable bandpass around resonant whistle tone for authentic tube bite
      val f = (TWO_PI * (baseFreq / SAMPLE_RATE)).coerceIn(0.05, 0.75)
      val q = 0.45
      bpLow += f * bpBand
      val bpHigh = raw - bpLow - q * bpBand
      bpBand += f * bpHigh

      // Breathy propellant jet hiss
      val w = rng.nextDouble() * 2.0 - 1.0
      hp = 0.84 * (hp + w - prevW)
      prevW = w

      val env = (1.0 - exp(-t * 36.0)) * exp(-t * 3.1)
      val mixed = tanh((bpBand * 0.72 + raw * 0.22 + hp * 0.20) * env * 1.05)
      out[i] = (mixed * 23500.0).toInt().coerceIn(-32767, 32767).toShort()
    }
    return out
  }

  /** Chopping AM+FM square/sawtooth Doppler hummer buzz for spinning Bees & Pinwheel Spinners. */
  fun synthHummerBuzz(): ShortArray {
    val durationSec = 0.88f
    val totalSamples = (SAMPLE_RATE * durationSec).toInt()
    val out = ShortArray(totalSamples)
    val rng = Random(7219)

    var phase = 0.0
    var lp = 0.0
    var lpAir = 0.0

    for (i in 0 until totalSamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val u = t / durationSec
      val chopLfo = sin(t * TWO_PI * (32.0 - 8.0 * u))
      // Rotational Doppler pitch modulation + overall downward Doppler pass
      val freq = (320.0 - 135.0 * u) + 38.0 * chopLfo
      phase = (phase + freq / SAMPLE_RATE) % 1.0

      val square = if (phase < 0.5) 1.0 else -1.0
      val saw = 2.0 * phase - 1.0
      val rawTone = square * 0.52 + saw * 0.48
      lp += 0.22 * (rawTone - lp)

      val amChop = 0.32 + 0.68 * (chopLfo * 0.5 + 0.5)
      val w = rng.nextDouble() * 2.0 - 1.0
      lpAir += 0.16 * (w - lpAir)

      val env = (1.0 - exp(-t * 26.0)) * exp(-t * 2.6)
      val mixed = tanh((lp * 0.78 + lpAir * 0.50) * amChop * env * 1.25)
      out[i] = (mixed * 25500.0).toInt().coerceIn(-32767, 32767).toShort()
    }
    return out
  }

  /** Bright 44.1 kHz sparkling Titanium/Magnesium high-frequency flitter shimmer. */
  fun synthMetallicFlitter(): ShortArray {
    val totalSamples = (SAMPLE_RATE * 0.95f).toInt()
    val out = ShortArray(totalSamples)
    val rng = Random(3119)
    var hp1 = 0.0
    var hp2 = 0.0
    var prevW = 0.0
    var prevHp1 = 0.0

    for (i in 0 until totalSamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val w = rng.nextDouble() * 2.0 - 1.0
      hp1 = 0.90 * (hp1 + w - prevW)
      hp2 = 0.90 * (hp2 + hp1 - prevHp1)
      prevW = w
      prevHp1 = hp1

      val env = (1.0 - exp(-t * 24.0)) * exp(-t * 2.8)
      val sparkle = 0.50 + 0.50 * sin(t * 118.0 + rng.nextDouble() * 1.4)
      out[i] = (tanh(hp2 * env * sparkle * 0.82) * 24500.0).toInt().coerceIn(-32767, 32767).toShort()
    }
    return out
  }

  /** Warm, lush 44.1 kHz cascading Charcoal/Iron rain-and-sparkle curtain wash. */
  fun synthCharcoalRainWash(): ShortArray {
    val totalSamples = (SAMPLE_RATE * 1.55f).toInt()
    val out = ShortArray(totalSamples)
    val rng = Random(3041)
    var hp = 0.0
    var prevW = 0.0
    var lp = 0.0

    for (i in 0 until totalSamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val w = rng.nextDouble() * 2.0 - 1.0
      hp = 0.80 * (hp + w - prevW)
      prevW = w
      lp += 0.28 * (hp - lp)

      val env = (1.0 - exp(-t * 9.0)) * exp(-t * 1.65)
      val rainShimmer = 0.62 + 0.38 * sin(t * 58.0 + rng.nextDouble() * 0.9)
      out[i] = (tanh(lp * env * rainShimmer * 0.78) * 25500.0).toInt().coerceIn(-32767, 32767).toShort()
    }
    return out
  }

  /**
   * Authentic hollow HDPE/cardboard mortar tube lift-charge "THWUMP!" at 44.1 kHz:
   * compressed air-plug pop + hollow tube resonance (155 -> 66 Hz) + black-powder lift puff.
   */
  fun synthMortarThump(): ShortArray {
    val drySamples = (SAMPLE_RATE * 0.28f).toInt()
    val dry = FloatArray(drySamples)
    val rng = Random(7741)

    var phase = 0.0
    var lp1 = 0.0
    var lp2 = 0.0

    for (i in 0 until drySamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val plugPop = nWaveShock(t, 0.0055f) * 0.85f

      // Resonant hollow mortar cylinder mode (155 Hz -> 66 Hz) with warm chest harmonics
      val freq = 66.0 + 92.0 * exp(-t * 24.0)
      phase += TWO_PI * freq / SAMPLE_RATE
      val tubeEnv = exp(-t * 13.5) * (1.0 - exp(-t * 480.0))
      val tubeBody = (sin(phase) * 0.84 + sin(phase * 2.0) * 0.36 + sin(phase * 3.0) * 0.14) * tubeEnv

      // Muffled black-powder gas expulsion puff
      val white = rng.nextDouble() * 2.0 - 1.0
      val cut = 0.030 + 0.14 * exp(-t * 18.0)
      lp1 += cut * (white - lp1)
      lp2 += (cut * 0.72) * (lp1 - lp2)
      val puff = lp2 * exp(-t * 11.0) * (1.0 - exp(-t * 260.0)) * 1.55

      dry[i] = (plugPop + tubeBody * 1.15 + puff).toFloat()
    }

    return applyLakefrontAcoustics(
      dry = dry,
      totalDurationSec = 0.62f,
      scatterMix = 0.28f,
      rollMix = 0.18f,
      rollDecayRate = 4.2f,
      masterGain = 1.02f,
    )
  }

  /**
   * Ascending mortar comet propellant fizz/whoosh at 44.1 kHz: airy upward-sweeping lift tail hiss
   * with subtle sparkling black-powder grit that tapers cleanly toward apex.
   */
  fun synthRisingCometWhoosh(): ShortArray {
    val durationSec = 0.85f
    val totalSamples = (SAMPLE_RATE * durationSec).toInt()
    val out = ShortArray(totalSamples)
    val rng = Random(7817)

    var hp = 0.0
    var prevW = 0.0
    var lp = 0.0
    var sparkleLp = 0.0

    for (i in 0 until totalSamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val u = t / durationSec
      val w = rng.nextDouble() * 2.0 - 1.0

      // Airy band-passed propellant tail sweeping smoothly down slightly as distance increases
      hp = 0.82 * (hp + w - prevW)
      prevW = w
      val lpCut = 0.36 - 0.20 * u
      lp += lpCut * (hp - lp)

      // Subtle rising spark-tail sizzle texture
      val crack = if (rng.nextDouble() < 0.014) (rng.nextDouble() * 2.0 - 1.0) * 1.4 else 0.0
      sparkleLp += 0.28 * (crack - sparkleLp)

      val env = (1.0 - exp(-t * 26.0)) * exp(-u * 2.35)
      val fade = if (i > totalSamples - 1600) (totalSamples - i) / 1600.0 else 1.0
      val mixed = tanh((lp * 1.25 + sparkleLp * 0.55) * env * 1.15) * fade
      out[i] = (mixed * 21500.0).toInt().coerceIn(-32767, 32767).toShort()
    }
    return out
  }

  /** Asymmetric acoustic N-wave shock front (steep positive rise -> linear drop to negative -> step). */
  private fun nWaveShock(t: Float, durationSec: Float): Float {
    if (t < 0f || t > durationSec) return 0f
    val u = t / durationSec
    return when {
      u < 0.09f -> u / 0.09f
      u < 0.88f -> 1.0f - ((u - 0.09f) / 0.79f) * 1.78f
      else -> -0.78f * (1.0f - (u - 0.88f) / 0.12f)
    }
  }

  /**
   * Lakefront open-sky multi-tap reflection & diffuse rolling low-mid sky-tail DSP stage. Adds an
   * early water-surface double-thud, 9 scattered shoreline/cloud echoes, and a dark rolling sky
   * thunder bed tuned for both phone speakers (90–350 Hz) and headphones.
   */
  private fun applyLakefrontAcoustics(
    dry: FloatArray,
    totalDurationSec: Float,
    scatterMix: Float,
    rollMix: Float,
    rollDecayRate: Float,
    masterGain: Float,
  ): ShortArray {
    val totalSamples = (SAMPLE_RATE * totalDurationSec).toInt().coerceAtLeast(dry.size)
    val wet = FloatArray(totalSamples)
    val rng = Random(totalSamples * 31 + 7)

    // 1. Direct blast wave
    for (i in dry.indices) {
      wet[i] = dry[i]
    }

    // 2. Water-surface early double-thud + shoreline/cloud echo taps (progressively air-absorbed)
    for (tapIdx in lakefrontTapTimesSec.indices) {
      val delaySamples = (lakefrontTapTimesSec[tapIdx] * SAMPLE_RATE).toInt()
      val gain = lakefrontTapGains[tapIdx] * scatterMix
      // Progressively lower low-pass cutoff for farther reflections (atmospheric absorption!)
      val tapAlpha = (0.24 - tapIdx * 0.020).coerceAtLeast(0.032)
      var lpTap = 0.0

      for (i in dry.indices) {
        val dst = i + delaySamples
        if (dst >= totalSamples) break
        lpTap += tapAlpha * (dry[i] - lpTap)
        wet[dst] += (lpTap * gain).toFloat()
      }
    }

    // 3. Diffuse lakefront rolling low-mid sky thunder bed (90–360 Hz + deep sub wash)
    var lpRoll1 = 0.0
    var lpRoll2 = 0.0
    var hpRoll = 0.0
    var prevRoll = 0.0
    val rollSwellAttack = 14.0
    for (i in 0 until totalSamples) {
      val t = i.toFloat() / SAMPLE_RATE
      val white = rng.nextDouble() * 2.0 - 1.0
      // Darken the rolling tail gradually as distance increases across the lake
      val cutoff = 0.022 + 0.055 * exp(-t * 1.4)
      lpRoll1 += cutoff * (white - lpRoll1)
      lpRoll2 += (cutoff * 0.65) * (lpRoll1 - lpRoll2)
      // Gentle high-pass at ~45 Hz to keep the rolling tail clean without muddy DC drift
      hpRoll = 0.992 * (hpRoll + lpRoll2 - prevRoll)
      prevRoll = lpRoll2

      // Slight organic cloud/shoreline undulation in the rolling tail
      val undulation = 0.84 + 0.16 * sin(t * 7.5 + sin(t * 3.1))
      val rollEnv = (1.0 - exp(-t * rollSwellAttack)) * exp((-t * rollDecayRate).toDouble())
      wet[i] += (hpRoll * rollEnv * undulation * rollMix * 2.25).toFloat()
    }

    // 4. Warm mastering soft-clipper & smooth end fade-out
    val out = ShortArray(totalSamples)
    val fadeLen = (SAMPLE_RATE * 0.06f).toInt().coerceAtMost(totalSamples / 4)
    for (i in 0 until totalSamples) {
      val fade = if (i > totalSamples - fadeLen) (totalSamples - i).toDouble() / fadeLen else 1.0
      val shaped = tanh(wet[i].toDouble() * masterGain) * fade
      out[i] = (shaped * 31400.0).toInt().coerceIn(-32767, 32767).toShort()
    }
    return out
  }
}
