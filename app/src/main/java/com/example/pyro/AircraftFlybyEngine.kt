package com.example.pyro

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Callback for era-accurate aircraft flyby audio & subtle engine haptics. */
interface AircraftEventListener {
  fun onFlybyLaunched(
    era: AircraftEra,
    engineCount: Int,
    formationSize: Int,
    startXNorm: Float,
    endXNorm: Float,
  )
}

/** Modular pyrotechnic streamer styles reusing Pyro's full firework chemistry & option suite. */
enum class StreamerStyle {
  DENSE_RIBBON,
  COLOR_TIP_SHIFT,
  WEEPING_CURTAIN,
  GLITTER_STROBE,
  HELICAL_VORTEX,
  CRACKLE_WAKE,
  MULTI_SALT_RAINBOW,
  PATRIOTIC_ALTERNATING,
}

/** Randomized per-flyby pyrotechnic streamer chemistry and physics recipe. */
data class StreamerBlueprint(
  val style: StreamerStyle,
  val primaryMaterial: BurnableMaterial,
  val secondaryMaterial: BurnableMaterial,
  val tertiaryMaterial: BurnableMaterial,
  val lifetimeSec: Float,
  val drag: Float,
  val gravityDp: Float,
  val trailSteps: Int,
  val radiusDp: Float,
  val strobeFreqHz: Float,
  val emitIntervalSec: Float,
  val sparkDensity: Int,
)

/**
 * Pooled flight simulation and modular pyrotechnic engine-streamer emitter for American aircraft
 * flybys (solo passes, sweeping curved arcs, and 2–3 plane airshow formations).
 */
class AircraftFlybyEngine(
  private val listener: AircraftEventListener? = null,
) {
  companion object {
    const val MAX_PLANES = 12
    private const val TWO_PI = (PI * 2.0).toFloat()

    private fun defaultStreamer(): StreamerBlueprint =
      StreamerBlueprint(
        style = StreamerStyle.DENSE_RIBBON,
        primaryMaterial = BurnableMaterial.SODIUM_GOLD,
        secondaryMaterial = BurnableMaterial.STRONTIUM_RED,
        tertiaryMaterial = BurnableMaterial.COPPER_BLUE,
        lifetimeSec = 1.1f,
        drag = 1.6f,
        gravityDp = 45f,
        trailSteps = 7,
        radiusDp = 2.0f,
        strobeFreqHz = 0f,
        emitIntervalSec = 0.02f,
        sparkDensity = 1,
      )
  }

  class ActiveAircraft {
    var active: Boolean = false
    var voiceId: Int = 0
    var spec: AircraftSpec = AmericanAircraftCatalog.all[0]
    var streamer: StreamerBlueprint = defaultStreamer()
    var formationSlot: Int = 0 // 0 = lead, 1 = left wingman, 2 = right wingman
    var formationSize: Int = 1

    // Quadratic Bézier trajectory control points (for both straight passes and curved arcs!)
    var p0x: Float = 0f
    var p0y: Float = 0f
    var p1x: Float = 0f
    var p1y: Float = 0f
    var p2x: Float = 0f
    var p2y: Float = 0f

    var elapsedSec: Float = 0f
    var durationSec: Float = 2.6f
    var delaySec: Float = 0f
    var flightProgress: Float = 0f

    // Live world transform & velocity for rendering, nozzle emission, and real-time Doppler audio
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var headingRad: Float = 0f
    var wingspanPx: Float = 60f
    var emitAccSec: Float = 0f
    var visible: Boolean = false
  }

  val planes: Array<ActiveAircraft> = Array(MAX_PLANES) { ActiveAircraft() }

  var activePlaneCount: Int = 0
    private set

  private val rng = Random(System.nanoTime())
  private var cursor = 0
  private var nextVoiceId = 1
  private var lastAircraftIndex = -1
  private var lastStyle: StreamerStyle? = null
  private val audioSlots = Array(AircraftAudioEngine.MAX_VOICES) { AircraftAudioTelemetry() }

  /** Launches a randomized WWI-to-present American aircraft solo pass, curved arc, or 2–3 plane formation. */
  fun launchFlyby(width: Float, height: Float, density: Float) {
    if (width < 10f || height < 10f) return
    val safeDensity = density.coerceAtLeast(1f)

    // Pick non-repeating historical American aircraft
    val catalog = AmericanAircraftCatalog.all
    var idx = rng.nextInt(catalog.size)
    if (idx == lastAircraftIndex) {
      idx = (idx + 1 + rng.nextInt(catalog.size - 1)) % catalog.size
    }
    lastAircraftIndex = idx
    val spec = catalog[idx]

    // Roll flight formation: Solo Straight (35%), Solo Curved Arc (25%), 2-Plane Echelon (18%), 3-Plane V (22%)
    val formRoll = rng.nextFloat()
    val formationSize =
      when {
        spec.type == AircraftType.B17_FLYING_FORTRESS || spec.type == AircraftType.B2_SPIRIT ->
          if (formRoll < 0.70f) 1 else 2
        formRoll < 0.60f -> 1
        formRoll < 0.78f -> 2
        else -> 3
      }
    val isCurved = formRoll in 0.35f..0.60f || (formationSize > 1 && rng.nextFloat() < 0.40f)

    // Scale wingspan gracefully for both portrait and shorter landscape viewports
    val shortEdge = minOf(width, height)
    val wingspanPx =
      (spec.wingspanDp * 1.18f * safeDensity * (0.94f + rng.nextFloat() * 0.12f))
        .coerceIn(34f * safeDensity, shortEdge * 0.19f)

    val lateralStep = wingspanPx * 0.92f
    val trailStep = wingspanPx * 0.72f
    val formationExtraX = if (formationSize > 1) (trailStep + lateralStep) * 1.35f else 0f
    val formationVertPad = if (formationSize > 1) lateralStep * 1.25f else wingspanPx * 0.70f

    // Generous horizontal entry/exit margin guarantees lead AND wingmen clear both screen edges fully
    val entryExitMargin = wingspanPx * 1.75f + formationExtraX
    val leftToRight = rng.nextBoolean()
    val startX = if (leftToRight) -entryExitMargin else width + entryExitMargin
    val endX = if (leftToRight) width + entryExitMargin else -entryExitMargin

    // Safe vertical sky bounds prevent curved arcs or wingmen from clipping top/bottom in landscape
    val safeTop = (height * 0.12f).coerceAtLeast(formationVertPad).coerceAtMost(height * 0.36f)
    val safeBottom =
      (height * 0.80f).coerceAtMost(height - formationVertPad).coerceAtLeast(safeTop + height * 0.18f)
    val vertSpan = (safeBottom - safeTop).coerceAtLeast(1f)

    val startY = safeTop + rng.nextFloat() * vertSpan
    val endY = safeTop + rng.nextFloat() * vertSpan

    val midX = (startX + endX) * 0.5f + (rng.nextFloat() - 0.5f) * width * 0.18f
    val maxCurve = (vertSpan * 0.58f).coerceAtLeast(height * 0.14f)
    val curveOffset =
      if (isCurved) {
        val dir = if ((startY + endY) * 0.5f > (safeTop + safeBottom) * 0.5f) -1f else 1f
        dir * maxCurve * (0.55f + rng.nextFloat() * 0.45f)
      } else {
        (rng.nextFloat() - 0.5f) * vertSpan * 0.12f
      }
    val midY = ((startY + endY) * 0.5f + curveOffset).coerceIn(safeTop, safeBottom)

    val approxDist = hypot(midX - startX, midY - startY) + hypot(endX - midX, endY - midY)
    val speedPx = spec.baseSpeedDp * safeDensity * (0.90f + rng.nextFloat() * 0.20f)
    // Allow longer durations for wide landscape crossings so slow planes don't warp or cut off
    val duration = (approxDist / speedPx).coerceIn(1.90f, 8.2f)

    val baseStreamer = forgeStreamer(rng)

    // Perpendicular lateral offset vector for crisp V / echelon formation spacing
    val dx = endX - startX
    val dy = endY - startY
    val len = hypot(dx, dy).coerceAtLeast(1f)
    val fwdX = dx / len
    val fwdY = dy / len
    val perpX = -fwdY
    val perpY = fwdX

    for (slot in 0 until formationSize) {
      val plane = acquirePlane()
      val side =
        when (slot) {
          0 -> 0f
          1 -> -1f
          else -> 1f
        }
      val back = if (slot == 0) 0f else 1f
      val offsetX = perpX * (side * lateralStep) - fwdX * (back * trailStep)
      val offsetY = perpY * (side * lateralStep) - fwdY * (back * trailStep)

      plane.active = true
      plane.voiceId = nextVoiceId++
      plane.spec = spec
      plane.formationSlot = slot
      plane.formationSize = formationSize
      plane.streamer = adaptStreamerForSlot(baseStreamer, slot, formationSize)
      plane.p0x = startX + offsetX
      plane.p0y = (startY + offsetY).coerceIn(wingspanPx * 0.5f, height - wingspanPx * 0.5f)
      plane.p1x = midX + offsetX
      plane.p1y = (midY + offsetY).coerceIn(wingspanPx * 0.5f, height - wingspanPx * 0.5f)
      plane.p2x = endX + offsetX
      plane.p2y = (endY + offsetY).coerceIn(wingspanPx * 0.5f, height - wingspanPx * 0.5f)
      plane.elapsedSec = 0f
      plane.durationSec = duration
      plane.delaySec = if (slot == 0) 0f else 0.05f
      plane.flightProgress = 0f
      plane.x = plane.p0x
      plane.y = plane.p0y
      plane.vx = (2f * (plane.p1x - plane.p0x)) / duration
      plane.vy = (2f * (plane.p1y - plane.p0y)) / duration
      plane.headingRad = atan2(plane.p1y - plane.p0y, plane.p1x - plane.p0x)
      plane.wingspanPx = wingspanPx
      plane.emitAccSec = 0f
      plane.visible = (slot == 0)
    }

    var liveCount = 0
    for (i in 0 until MAX_PLANES) {
      if (planes[i].active) liveCount++
    }
    activePlaneCount = liveCount

    listener?.onFlybyLaunched(
      era = spec.era,
      engineCount = spec.engines.size,
      formationSize = formationSize,
      startXNorm = if (leftToRight) 0.10f else 0.90f,
      endXNorm = if (leftToRight) 0.90f else 0.10f,
    )
  }

  /** Steps all active aircraft along their trajectories and emits engine sparks & streamers. */
  fun update(
    dtSeconds: Float,
    width: Float,
    height: Float,
    density: Float,
    fireworksEngine: FireworksEngine,
  ) {
    val dt = dtSeconds.coerceIn(0.0001f, 0.045f)
    val safeDensity = density.coerceAtLeast(1f)
    var live = 0

    for (i in 0 until MAX_PLANES) {
      val plane = planes[i]
      if (!plane.active) continue

      plane.elapsedSec += dt
      val flightTime = plane.elapsedSec - plane.delaySec
      if (flightTime < 0f) {
        plane.visible = false
        live++
        continue
      }

      val t = flightTime / plane.durationSec
      if (t >= 1.0f) {
        plane.active = false
        plane.visible = false
        continue
      }

      // Quadratic Bézier position and exact derivative tangent for smooth banked heading
      val omt = 1f - t
      val nx = omt * omt * plane.p0x + 2f * omt * t * plane.p1x + t * t * plane.p2x
      val ny = omt * omt * plane.p0y + 2f * omt * t * plane.p1y + t * t * plane.p2y

      val vx = 2f * omt * (plane.p1x - plane.p0x) + 2f * t * (plane.p2x - plane.p1x)
      val vy = 2f * omt * (plane.p1y - plane.p0y) + 2f * t * (plane.p2y - plane.p1y)

      plane.x = nx
      plane.y = ny
      plane.vx = vx / plane.durationSec
      plane.vy = vy / plane.durationSec
      plane.flightProgress = t
      plane.headingRad = atan2(vy, vx)
      plane.visible = true

      // Emit engine sparks & pyrotechnic streamers until the full fuselage & tail clear the screen
      val pad = plane.wingspanPx * 1.85f
      val inSky = nx > -pad && nx < width + pad && ny > -pad && ny < height + pad
      if (inSky) {
        plane.emitAccSec += dt
        val interval = plane.streamer.emitIntervalSec
        var burstSteps = 0
        while (plane.emitAccSec >= interval && burstSteps < 3) {
          plane.emitAccSec -= interval
          burstSteps++
          emitFromAllEngines(plane, safeDensity, fireworksEngine)
        }
      }

      live++
    }

    activePlaneCount = live
  }

  /**
   * Smoothly remaps all active aircraft trajectories when rotating between portrait and landscape
   * so mid-air planes, streamers, and 3D audio never snap off-screen or cut off.
   */
  fun remapForResize(oldW: Float, oldH: Float, newW: Float, newH: Float) {
    if (oldW < 10f || oldH < 10f || newW < 10f || newH < 10f) return
    val sx = newW / oldW
    val sy = newH / oldH
    val shortNew = minOf(newW, newH)
    for (i in 0 until MAX_PLANES) {
      val p = planes[i]
      if (!p.active) continue
      p.p0x *= sx
      p.p0y *= sy
      p.p1x *= sx
      p.p1y *= sy
      p.p2x *= sx
      p.p2y *= sy
      p.x *= sx
      p.y *= sy
      p.vx *= sx
      p.vy *= sy
      p.wingspanPx = p.wingspanPx.coerceAtMost(shortNew * 0.20f)
    }
  }

  /**
   * Projects every active aircraft's live 3D sky position and Bézier velocity vector into
   * full 3D binaural airshow listener geometry (azimuth, elevation, slant distance, Doppler ratio,
   * rear-hemisphere exhaust cone, and smooth off-screen edge fade) for the real-time audio engine.
   */
  fun syncAudio(audioEngine: AircraftAudioEngine, width: Float, height: Float) {
    for (j in 0 until AircraftAudioEngine.MAX_VOICES) {
      audioSlots[j].active = false
      audioSlots[j].proximityGain = 0f
    }
    if (width < 10f || height < 10f) {
      audioEngine.syncTelemetry(0, audioSlots)
      return
    }

    var activeVoices = 0
    for (i in 0 until MAX_PLANES) {
      val plane = planes[i]
      if (!plane.active || !plane.visible) continue

      val xNorm = plane.x / width
      val yNorm = plane.y / height
      val isJet =
        plane.spec.era == AircraftEra.COLD_WAR_JET || plane.spec.era == AircraftEra.MODERN_STEALTH

      // Aspect-consistent 3D hemisphere around listener (center-bottom sky horizon)
      val zAlt = if (isJet) 0.24f else 0.28f
      val dx = 0.50f - xNorm
      val dy = (0.55f - yNorm) * 0.58f
      val dist3D = sqrt(dx * dx + dy * dy + zAlt * zAlt).coerceAtLeast(0.14f)

      // Exact geometric approach cosine along the live flight tangent (works on straight & curved arcs!)
      val vxNorm = plane.vx / width
      val vyNorm = (plane.vy / height) * 0.58f
      val speedNorm = hypot(vxNorm, vyNorm).coerceAtLeast(0.001f)
      val cosTheta = ((vxNorm * dx + vyNorm * dy) / (speedNorm * dist3D)).coerceIn(-1f, 1f)

      // Dramatic airshow acoustic Mach number per historical aircraft era
      val eraMach =
        when (plane.spec.era) {
          AircraftEra.WWI_BIPLANE -> 0.14f
          AircraftEra.WWII_PISTON -> 0.23f
          AircraftEra.COLD_WAR_JET -> 0.30f
          AircraftEra.MODERN_STEALTH -> 0.33f
        }
      val dopplerRatio = (1.0f / (1.0f - eraMach * cosTheta)).coerceIn(0.65f, 1.46f)

      // Smooth fade strictly at extreme entry/exit progress so sound glides naturally off-screen
      val t = plane.flightProgress.coerceIn(0f, 1f)
      val fadeIn = (t / 0.12f).coerceIn(0f, 1f)
      val fadeOut = ((1f - t) / 0.16f).coerceIn(0f, 1f)
      val edgeEnv = fadeIn * fadeOut
      val prox = (0.34f / (dist3D + 0.16f)).coerceIn(0.20f, 1.0f)

      val rearExhaust = (-cosTheta).coerceIn(0f, 1f)
      val brightness = (0.30f / (dist3D + 0.14f)).coerceIn(0.14f, 1.0f)

      // True 3D spherical azimuth (-1 = hard left, 0 = front/overhead, +1 = hard right)
      val azX = (xNorm - 0.50f) * 2.0f
      val azimuthSin = (azX / sqrt(azX * azX + zAlt * zAlt * 1.85f)).coerceIn(-0.96f, 0.96f)
      // Vertical sky elevation (0 = low horizon, 1 = high overhead zenith)
      val elevationNorm = (1.0f - yNorm).coerceIn(0.05f, 0.98f)

      val stableSlot = (plane.voiceId and 0x7FFFFFFF) % AircraftAudioEngine.MAX_VOICES
      val slot = audioSlots[stableSlot]
      slot.active = true
      slot.era = plane.spec.era
      slot.engineCount = plane.spec.engines.size
      slot.formationSize = plane.formationSize
      slot.dopplerRatio = dopplerRatio
      slot.proximityGain = prox * edgeEnv
      slot.azimuthSin = azimuthSin
      slot.elevationNorm = elevationNorm
      slot.distance3D = dist3D
      slot.brightness = brightness
      slot.rearExhaust = rearExhaust
      slot.voiceId = plane.voiceId
      activeVoices++
    }

    audioEngine.syncTelemetry(activeVoices, audioSlots)
  }

  fun clear() {
    for (p in planes) {
      p.active = false
      p.visible = false
    }
    activePlaneCount = 0
  }

  private fun emitFromAllEngines(
    plane: ActiveAircraft,
    density: Float,
    fw: FireworksEngine,
  ) {
    val cosH = cos(plane.headingRad)
    val sinH = sin(plane.headingRad)
    val halfSpan = plane.wingspanPx * 0.5f
    val st = plane.streamer
    val engines = plane.spec.engines

    // Backward exhaust unit vector (opposite aircraft nose direction)
    val backX = -cosH
    val backY = -sinH
    val rightX = -sinH
    val rightY = cosH

    val isJet = plane.spec.era == AircraftEra.COLD_WAR_JET || plane.spec.era == AircraftEra.MODERN_STEALTH
    val exhaustBaseSpeed = (if (isJet) 92f else 56f) * density

    for (eIdx in engines.indices) {
      val mount = engines[eIdx]
      // Transform local mount point into world coordinates
      val wx = plane.x + (mount.x * cosH - mount.y * sinH) * halfSpan
      val wy = plane.y + (mount.x * sinH + mount.y * cosH) * halfSpan

      // Resolve burnable material for this engine mount
      val mat =
        when (st.style) {
          StreamerStyle.MULTI_SALT_RAINBOW -> ShellForge.randomMaterial(rng)
          StreamerStyle.PATRIOTIC_ALTERNATING -> {
            val patriotic =
              arrayOf(
                BurnableMaterial.STRONTIUM_RED,
                BurnableMaterial.MAGNESIUM_WHITE,
                BurnableMaterial.COPPER_BLUE,
              )
            patriotic[(plane.formationSlot + eIdx) % patriotic.size]
          }
          else -> st.primaryMaterial
        }

      val endArgb =
        if (st.style == StreamerStyle.COLOR_TIP_SHIFT) st.secondaryMaterial.primaryArgb
        else mat.secondaryArgb

      // 1. Primary Pyrotechnic Streamer Ribbon Particle
      val streamerP = fw.acquireParticle()
      if (streamerP != null) {
        val spread = (rng.nextFloat() - 0.5f) * (if (isJet) 24f else 18f) * density
        val spd = exhaustBaseSpeed * (0.45f + rng.nextFloat() * 0.50f)

        val motionMode =
          if (st.style == StreamerStyle.HELICAL_VORTEX) FireworksEngine.MOTION_BEE_SPIRAL
          else FireworksEngine.MOTION_BALLISTIC

        val triggerType =
          when (st.style) {
            StreamerStyle.CRACKLE_WAKE ->
              if (rng.nextFloat() < 0.22f) FireworksEngine.TRIGGER_CRACKLE
              else FireworksEngine.TRIGGER_NONE
            StreamerStyle.WEEPING_CURTAIN -> FireworksEngine.TRIGGER_SHED_EMBERS
            else ->
              if (mat.triggersCrackle && rng.nextFloat() < 0.20f) FireworksEngine.TRIGGER_CRACKLE
              else if (mat.shedEmberChance >= 0.34f && rng.nextFloat() < 0.30f) {
                FireworksEngine.TRIGGER_SHED_EMBERS
              } else {
                FireworksEngine.TRIGGER_NONE
              }
          }

        fw.initParticle(
          p = streamerP,
          x = wx,
          y = wy,
          z = (rng.nextFloat() - 0.5f) * 30f,
          vx = backX * spd + rightX * spread,
          vy = backY * spd + rightY * spread,
          vz = (rng.nextFloat() - 0.5f) * 18f * density,
          lifetime = st.lifetimeSec * (0.82f + rng.nextFloat() * 0.36f) * mat.lifeBias,
          drag = st.drag * mat.dragBias,
          gravity = st.gravityDp * density,
          radius = st.radiusDp * density * (0.85f + rng.nextFloat() * 0.30f),
          startColor = mat.primaryArgb,
          endColor = endArgb,
          tailColor = mat.tailArgb,
          tertiaryColor = st.tertiaryMaterial.primaryArgb,
          coreHeatFraction = if (isJet) 0.24f else 0.16f,
          strobeFreq =
            if (st.strobeFreqHz > 0f) st.strobeFreqHz * (0.85f + rng.nextFloat() * 0.3f)
            else mat.intrinsicStrobeHz,
          trailSteps = (st.trailSteps + mat.trailBoost).coerceAtMost(FireworksEngine.MAX_TRAIL_POINTS),
          triggerType = triggerType,
          triggerRatio = 0.70f,
          shedChance = 0.26f,
          motionMode = motionMode,
          oscFreq = if (motionMode == FireworksEngine.MOTION_BEE_SPIRAL) 14f + rng.nextFloat() * 8f else 0f,
          oscAmp = if (motionMode == FireworksEngine.MOTION_BEE_SPIRAL) 125f else 0f,
          isSubParticle = true,
        )
      }

      // 2. Crisp Directional Engine/Motor Sparks
      for (s in 0 until st.sparkDensity) {
        val spark = fw.acquireParticle() ?: break
        val coneSpread = (rng.nextFloat() - 0.5f) * (if (isJet) 55f else 42f) * density
        val sparkSpd = exhaustBaseSpeed * (0.85f + rng.nextFloat() * 0.75f)
        fw.initParticle(
          p = spark,
          x = wx,
          y = wy,
          z = 0f,
          vx = backX * sparkSpd + rightX * coneSpread,
          vy = backY * sparkSpd + rightY * coneSpread,
          vz = 0f,
          lifetime = 0.16f + rng.nextFloat() * 0.22f,
          drag = 2.9f,
          gravity = 55f * density,
          radius = (1.15f + rng.nextFloat() * 0.65f) * density,
          startColor = fw.whiteCoreArgb,
          endColor = mat.primaryArgb,
          tailColor = mat.tailArgb,
          tertiaryColor = st.tertiaryMaterial.primaryArgb,
          coreHeatFraction = 0.55f,
          strobeFreq = 0f,
          trailSteps = 3,
          triggerType = FireworksEngine.TRIGGER_NONE,
          isSubParticle = true,
        )
      }
    }
  }

  private fun forgeStreamer(rng: Random): StreamerBlueprint {
    val styles = StreamerStyle.entries
    var style = styles[rng.nextInt(styles.size)]
    if (style == lastStyle) {
      style = styles[(style.ordinal + 1 + rng.nextInt(styles.size - 1)) % styles.size]
    }
    lastStyle = style

    val primary = ShellForge.randomMaterial(rng)
    val secondary = ShellForge.randomMaterial(rng, exclude = primary)
    val tertiary = ShellForge.randomMaterial(rng, exclude = secondary)

    return when (style) {
      StreamerStyle.WEEPING_CURTAIN ->
        StreamerBlueprint(
          style = style,
          primaryMaterial = primary,
          secondaryMaterial = secondary,
          tertiaryMaterial = tertiary,
          lifetimeSec = 1.65f,
          drag = 1.35f,
          gravityDp = 128f,
          trailSteps = 9,
          radiusDp = 2.0f,
          strobeFreqHz = if (rng.nextFloat() < 0.4f) 14f else 0f,
          emitIntervalSec = 0.022f,
          sparkDensity = 1,
        )

      StreamerStyle.GLITTER_STROBE ->
        StreamerBlueprint(
          style = style,
          primaryMaterial = primary,
          secondaryMaterial = secondary,
          tertiaryMaterial = tertiary,
          lifetimeSec = 1.25f,
          drag = 1.75f,
          gravityDp = 42f,
          trailSteps = 6,
          radiusDp = 2.2f,
          strobeFreqHz = 24f,
          emitIntervalSec = 0.020f,
          sparkDensity = 1,
        )

      StreamerStyle.HELICAL_VORTEX ->
        StreamerBlueprint(
          style = style,
          primaryMaterial = primary,
          secondaryMaterial = secondary,
          tertiaryMaterial = tertiary,
          lifetimeSec = 1.15f,
          drag = 1.45f,
          gravityDp = 32f,
          trailSteps = 8,
          radiusDp = 1.9f,
          strobeFreqHz = 0f,
          emitIntervalSec = 0.020f,
          sparkDensity = 1,
        )

      StreamerStyle.CRACKLE_WAKE ->
        StreamerBlueprint(
          style = style,
          primaryMaterial = primary,
          secondaryMaterial = secondary,
          tertiaryMaterial = BurnableMaterial.BISMUTH_CRACKLE,
          lifetimeSec = 0.95f,
          drag = 1.85f,
          gravityDp = 52f,
          trailSteps = 6,
          radiusDp = 2.1f,
          strobeFreqHz = 22f,
          emitIntervalSec = 0.024f,
          sparkDensity = 2,
        )

      else ->
        StreamerBlueprint(
          style = style,
          primaryMaterial = primary,
          secondaryMaterial = secondary,
          tertiaryMaterial = tertiary,
          lifetimeSec = 1.18f,
          drag = 1.65f,
          gravityDp = 44f,
          trailSteps = 8,
          radiusDp = 2.1f,
          strobeFreqHz = 0f,
          emitIntervalSec = 0.019f,
          sparkDensity = 1,
        )
    }
  }

  private fun adaptStreamerForSlot(
    base: StreamerBlueprint,
    slot: Int,
    formationSize: Int,
  ): StreamerBlueprint {
    if (formationSize <= 1 || base.style == StreamerStyle.PATRIOTIC_ALTERNATING) return base
    // Give wingmen complementary contrasting materials on 2- or 3-plane formations!
    return when (slot) {
      1 -> base.copy(primaryMaterial = base.secondaryMaterial, secondaryMaterial = base.primaryMaterial)
      2 -> base.copy(primaryMaterial = base.tertiaryMaterial, secondaryMaterial = base.primaryMaterial)
      else -> base
    }
  }

  private fun acquirePlane(): ActiveAircraft {
    for (n in 0 until MAX_PLANES) {
      val idx = (cursor + n) % MAX_PLANES
      if (!planes[idx].active) {
        cursor = (idx + 1) % MAX_PLANES
        return planes[idx]
      }
    }
    val fallback = planes[cursor]
    cursor = (cursor + 1) % MAX_PLANES
    return fallback
  }
}
