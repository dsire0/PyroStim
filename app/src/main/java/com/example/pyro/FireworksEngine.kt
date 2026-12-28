package com.example.pyro

import androidx.compose.ui.graphics.toArgb
import com.example.ui.theme.IncandescentWhite
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Callback interface for 3D audio and haptic engines reacting to physics events. */
interface PyroEventListener {
  fun onShellDetonated(
    xNorm: Float,
    yNorm: Float,
    zDepth: Float,
    signature: AcousticSignature,
    isRapidBarrage: Boolean,
  )

  fun onMortarLaunched(
    xNorm: Float,
    yNorm: Float,
    zDepth: Float,
    launchEnergy: Float,
  )

  fun onCracklePop(xNorm: Float, yNorm: Float, zDepth: Float, intensity: Float)

  fun onCrossetteSplit(xNorm: Float, yNorm: Float, zDepth: Float, intensity: Float)

  fun onSubShellBreak(xNorm: Float, yNorm: Float, zDepth: Float, subMass: Float)
}

/**
 * High-performance, pre-allocated particle, flash, and delayed-insert physics engine supporting all
 * 26+ firework structures, 11 decoupled burnable materials, kinetic steering forces, Ghost/TimeRain
 * delayed ignition, and Stutata/Senrin multi-break sub-shells with zero per-frame allocations.
 */
class FireworksEngine(
  private val listener: PyroEventListener? = null,
) {
  companion object {
    const val MAX_PARTICLES = 4200
    const val MAX_TRAIL_POINTS = 10
    const val MAX_FLASHES = 36
    const val MAX_INSERTS = 48
    const val MAX_MORTARS = 24
    const val MAX_MORTAR_TRAIL = 8

    // Kinematic motion modes
    const val MOTION_BALLISTIC = 0
    const val MOTION_FISH_DART = 1
    const val MOTION_BEE_SPIRAL = 2
    const val MOTION_FALLING_LEAF = 3
    const val MOTION_SPINNER_SWIRL = 4

    // Secondary/Tertiary particle trigger types
    const val TRIGGER_NONE = 0
    const val TRIGGER_CRACKLE = 1
    const val TRIGGER_CROSSETTE = 2
    const val TRIGGER_SHED_EMBERS = 3
    const val TRIGGER_TIME_RAIN = 4
    const val TRIGGER_MICRO_POP = 5

    private const val TRAIL_SAMPLE_INTERVAL_SEC = 0.015f
    private const val TWO_PI = (PI * 2.0).toFloat()
  }

  class Particle {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var z: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var vz: Float = 0f

    var age: Float = 0f
    var igniteDelaySec: Float = 0f // For Ghost Shell wave & Time Rain delayed ignition
    var lifetime: Float = 1f
    var drag: Float = 1.5f
    var gravity: Float = 120f
    var radius: Float = 3f

    var startColor: Int = 0
    var endColor: Int = 0
    var tailColor: Int = 0
    var tertiaryColor: Int = 0
    var coreHeatFraction: Float = 0.18f

    var strobeFreq: Float = 0f
    var strobePhase: Float = 0f

    var motionMode: Int = MOTION_BALLISTIC
    var oscFreq: Float = 0f
    var oscPhase: Float = 0f
    var oscAmp: Float = 0f

    var triggerType: Int = TRIGGER_NONE
    var triggerRatio: Float = 0.74f
    var triggered: Boolean = false
    var shedAccumulator: Float = 0f
    var shedChance: Float = 0.45f
    var isSubParticle: Boolean = false

    val trailX = FloatArray(MAX_TRAIL_POINTS)
    val trailY = FloatArray(MAX_TRAIL_POINTS)
    var trailMaxCount: Int = 6
    var trailCount: Int = 0
    var trailHead: Int = 0
    var trailSampleAcc: Float = 0f

    fun resetTrail(px: Float, py: Float, maxPoints: Int) {
      trailMaxCount = maxPoints.coerceIn(1, MAX_TRAIL_POINTS)
      trailX[0] = px
      trailY[0] = py
      trailCount = 1
      trailHead = 0
      trailSampleAcc = 0f
    }

    fun pushTrailPoint(px: Float, py: Float) {
      if (trailMaxCount <= 1) {
        trailX[0] = px
        trailY[0] = py
        trailCount = 1
        trailHead = 0
        return
      }
      trailHead = (trailHead + 1) % trailMaxCount
      trailX[trailHead] = px
      trailY[trailHead] = py
      if (trailCount < trailMaxCount) {
        trailCount++
      }
    }
  }

  class DetonationFlash {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var age: Float = 0f
    var lifetime: Float = 0.18f
    var maxRadius: Float = 180f
    var colorArgb: Int = 0
    var isShockwaveRing: Boolean = false
  }

  /** Drifting sub-shell insert for Stutata Multi-Breaks and Thousand Chrysanthemums (Senrin). */
  class DelayedInsert {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var age: Float = 0f
    var detonateAtSec: Float = 0.45f
    var gravity: Float = 110f
    var drag: Float = 1.4f
    var starCount: Int = 22
    var speedPx: Float = 120f
    var radiusPx: Float = 2.2f
    var primaryMaterial: BurnableMaterial = BurnableMaterial.SODIUM_GOLD
    var secondaryMaterial: BurnableMaterial = BurnableMaterial.STRONTIUM_RED
    var isCrackleInsert: Boolean = false
    var trailSteps: Int = 5
  }

  /** Ascending ground-to-sky mortar rocket launched by an upward flick gesture or finale beat. */
  class ActiveMortar {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var age: Float = 0f
    var detonateAtSec: Float = 0.72f
    var gravity: Float = 420f
    var drag: Float = 0.65f
    var zDepth: Float = 0.38f
    var launchEnergy: Float = 0.7f
    var headColor: Int = 0
    var tailColor: Int = 0
    var sparkAcc: Float = 0f

    val trailX = FloatArray(MAX_MORTAR_TRAIL)
    val trailY = FloatArray(MAX_MORTAR_TRAIL)
    var trailCount: Int = 0
    var trailHead: Int = 0
    var trailSampleAcc: Float = 0f

    fun resetTrail(px: Float, py: Float) {
      trailX[0] = px
      trailY[0] = py
      trailCount = 1
      trailHead = 0
      trailSampleAcc = 0f
    }

    fun pushTrailPoint(px: Float, py: Float) {
      trailHead = (trailHead + 1) % MAX_MORTAR_TRAIL
      trailX[trailHead] = px
      trailY[trailHead] = py
      if (trailCount < MAX_MORTAR_TRAIL) trailCount++
    }
  }

  val particles: Array<Particle> = Array(MAX_PARTICLES) { Particle() }
  val flashes: Array<DetonationFlash> = Array(MAX_FLASHES) { DetonationFlash() }
  val inserts: Array<DelayedInsert> = Array(MAX_INSERTS) { DelayedInsert() }
  val mortars: Array<ActiveMortar> = Array(MAX_MORTARS) { ActiveMortar() }

  var activeParticleCount: Int = 0
    private set

  var highestActiveParticleIdx: Int = -1
    private set

  var activeInsertCount: Int = 0
    private set

  var activeMortarCount: Int = 0
    private set

  internal val rng = Random(System.nanoTime())
  private var particleCursor = 0
  private var flashCursor = 0
  private var insertCursor = 0
  private var mortarCursor = 0
  private var elapsedSec = 0f

  internal val whiteCoreArgb = IncandescentWhite.toArgb()

  /** Detonates a newly forged procedural firework shell at (x, y) in screen pixels. */
  fun spawnFirework(
    x: Float,
    y: Float,
    density: Float,
    canvasWidth: Float,
    canvasHeight: Float = canvasWidth,
    intensityMultiplier: Float = 1f,
    isRapidBarrage: Boolean = false,
  ) {
    val safeDensity = density.coerceAtLeast(1f)
    val poolLoad = activeParticleCount.toFloat() / MAX_PARTICLES.toFloat()
    val blueprint = ShellForge.generate(rng, intensityMultiplier, isRapidBarrage, poolLoad)

    // Atmospheric detonation bloom (Salute reports get a blinding wide shockwave flash!)
    val isSalute = blueprint.morphology == ShellMorphology.SALUTE_REPORT
    spawnFlash(
      x = x,
      y = y,
      maxRadius =
        (if (isSalute) 185f + 95f * blueprint.scale else 86f + 58f * blueprint.scale) * safeDensity,
      lifetime = if (isSalute) 0.28f else if (isRapidBarrage) 0.14f else 0.19f,
      colorArgb = if (isSalute) whiteCoreArgb else blueprint.primaryMaterial.primaryArgb,
      isShockwaveRing = isSalute,
    )

    // Delegate structure-specific geometry spawning to ShellGeometrySpawner
    ShellGeometrySpawner.spawnStructure(
      engine = this,
      x = x,
      y = y,
      density = safeDensity,
      blueprint = blueprint,
      isRapidBarrage = isRapidBarrage,
    )

    val xNorm = if (canvasWidth > 1f) (x / canvasWidth).coerceIn(0f, 1f) else 0.5f
    val yNorm = if (canvasHeight > 1f) (y / canvasHeight).coerceIn(0f, 1f) else 0.4f
    // Natural 3D sky depth: smaller/higher shells sit deeper in the night sky, larger shells closer
    val zDepth =
      (0.55f - blueprint.scale * 0.25f + (rng.nextFloat() - 0.5f) * 0.28f).coerceIn(0.10f, 0.88f)
    val acousticSignature = AcousticSignature.fromBlueprint(blueprint)
    listener?.onShellDetonated(
      xNorm = xNorm,
      yNorm = yNorm,
      zDepth = zDepth,
      signature = acousticSignature,
      isRapidBarrage = isRapidBarrage,
    )
  }

  /**
   * Launches an aimed mortar rocket along any 360-degree flick vector (up, down, left, right, or
   * diagonal in any orientation), complete with muzzle flash, trailing sparks, mortar tube audio,
   * and apex/travel detonation.
   */
  fun launchMortar(
    startX: Float,
    startY: Float,
    flickVx: Float,
    flickVy: Float,
    density: Float,
    canvasWidth: Float,
    canvasHeight: Float,
  ) {
    if (canvasWidth < 10f || canvasHeight < 10f) return
    val safeDensity = density.coerceAtLeast(1f)
    val m = acquireMortar()

    // Normalize 360-degree flick direction (default straight up if zero vector)
    val rawSpeed = hypot(flickVx, flickVy)
    val dirX = if (rawSpeed > 1f) flickVx / rawSpeed else 0f
    val dirY = if (rawSpeed > 1f) flickVy / rawSpeed else -1f

    // Scale travel speed naturally to the viewport span along the flick axis (works identically in portrait & landscape)
    val axisSpan =
      hypot(canvasWidth * dirX, canvasHeight * dirY).coerceAtLeast(minOf(canvasWidth, canvasHeight))
    val minSpeed = axisSpan * 0.78f
    val maxSpeed = axisSpan * 1.48f
    val clampedSpeed = rawSpeed.coerceIn(minSpeed, maxSpeed)
    val energy =
      ((clampedSpeed - minSpeed) / (maxSpeed - minSpeed).coerceAtLeast(1f)).coerceIn(0.15f, 1.0f)

    val mat =
      if (rng.nextFloat() < 0.65f) BurnableMaterial.CHARCOAL_IRON
      else BurnableMaterial.TITANIUM_FLITTER

    // Subtle ballistic gravity arc keeps sideways & diagonal rockets sleek and upward shots arching cleanly
    val grav = minOf(canvasWidth, canvasHeight) * if (dirY < -0.55f) 0.72f else 0.34f
    val flightTime = (0.42f + energy * 0.42f).coerceIn(0.40f, 0.88f)
    val edgePad = 16f * safeDensity

    m.active = true
    m.x = startX.coerceIn(edgePad, (canvasWidth - edgePad).coerceAtLeast(edgePad))
    m.y = startY.coerceIn(edgePad, (canvasHeight - edgePad).coerceAtLeast(edgePad))
    m.vx = dirX * clampedSpeed
    m.vy = dirY * clampedSpeed
    m.age = 0f
    m.detonateAtSec = flightTime
    m.gravity = grav
    m.drag = 0.68f
    m.zDepth = (0.28f + rng.nextFloat() * 0.34f).coerceIn(0.20f, 0.72f)
    m.launchEnergy = energy
    m.headColor = whiteCoreArgb
    m.tailColor = mat.tailArgb
    m.sparkAcc = 0f
    m.resetTrail(m.x, m.y)

    // Brief warm launch muzzle flash right at the flick origin
    spawnFlash(
      x = m.x,
      y = m.y,
      maxRadius = (32f + 16f * energy) * safeDensity,
      lifetime = 0.11f,
      colorArgb = mat.primaryArgb,
      isShockwaveRing = false,
    )

    var count = 0
    for (i in 0 until MAX_MORTARS) {
      if (mortars[i].active) count++
    }
    activeMortarCount = count

    val xNorm = (m.x / canvasWidth).coerceIn(0f, 1f)
    val yNorm = (m.y / canvasHeight).coerceIn(0f, 1f)
    listener?.onMortarLaunched(xNorm, yNorm, m.zDepth, energy)
  }

  /**
   * Conducts one rhythmic beat of a two-finger Grand Finale salvo: alternates fanned batteries,
   * symmetrical 3D stereo wing flanks, rapid twin mortars, and massive 3-point climax bursts.
   * Returns true on climax beats for elevated crescendo haptics.
   */
  fun spawnFinaleSalvoBeat(
    beatIndex: Int,
    width: Float,
    height: Float,
    density: Float,
  ): Boolean {
    if (width < 10f || height < 10f) return false
    val phase = beatIndex % 8
    return when (phase) {
      0, 2, 4 -> {
        // Fanned sweep: left -> center -> right across the upper sky
        val xFrac =
          when (phase) {
            0 -> 0.22f + rng.nextFloat() * 0.10f
            2 -> 0.45f + rng.nextFloat() * 0.10f
            else -> 0.68f + rng.nextFloat() * 0.10f
          }
        val yFrac = 0.18f + rng.nextFloat() * 0.26f
        spawnFirework(
          x = width * xFrac,
          y = height * yFrac,
          density = density,
          canvasWidth = width,
          canvasHeight = height,
          intensityMultiplier = 1.05f,
          isRapidBarrage = true,
        )
        false
      }
      1, 3, 5 -> {
        // Symmetrical left + right 3D binaural stereo wing flanks
        val spread = 0.20f + rng.nextFloat() * 0.16f
        val yFrac = 0.20f + rng.nextFloat() * 0.30f
        spawnFirework(
          x = width * (0.50f - spread),
          y = height * yFrac,
          density = density,
          canvasWidth = width,
          canvasHeight = height,
          intensityMultiplier = 0.95f,
          isRapidBarrage = true,
        )
        spawnFirework(
          x = width * (0.50f + spread),
          y = height * (yFrac + (rng.nextFloat() - 0.5f) * 0.06f).coerceIn(0.14f, 0.58f),
          density = density,
          canvasWidth = width,
          canvasHeight = height,
          intensityMultiplier = 0.95f,
          isRapidBarrage = true,
        )
        false
      }
      6 -> {
        // Twin fanned ground mortars streaking upward into the climax
        launchMortar(
          startX = width * 0.34f,
          startY = height * 0.90f,
          flickVx = -width * 0.18f,
          flickVy = -height * 1.25f,
          density = density,
          canvasWidth = width,
          canvasHeight = height,
        )
        launchMortar(
          startX = width * 0.66f,
          startY = height * 0.90f,
          flickVx = width * 0.18f,
          flickVy = -height * 1.25f,
          density = density,
          canvasWidth = width,
          canvasHeight = height,
        )
        false
      }
      else -> {
        // Climax beat: synchronized 3-point Grand Finale fan across the entire 3D soundstage!
        val xs = floatArrayOf(0.20f, 0.50f, 0.80f)
        val ys = floatArrayOf(0.26f, 0.17f, 0.26f)
        for (k in 0..2) {
          spawnFirework(
            x = width * (xs[k] + (rng.nextFloat() - 0.5f) * 0.05f),
            y = height * (ys[k] + (rng.nextFloat() - 0.5f) * 0.05f),
            density = density,
            canvasWidth = width,
            canvasHeight = height,
            intensityMultiplier = if (k == 1) 1.28f else 1.08f,
            isRapidBarrage = false,
          )
        }
        true
      }
    }
  }

  /**
   * Smoothly remaps active particles, trails, flashes, inserts, and ascending mortars when rotating
   * between portrait and landscape so nothing gets abruptly clipped by the new viewport dimensions.
   */
  fun remapForResize(oldW: Float, oldH: Float, newW: Float, newH: Float) {
    if (oldW < 10f || oldH < 10f || newW < 10f || newH < 10f) return
    val sx = newW / oldW
    val sy = newH / oldH

    for (i in 0 until MAX_FLASHES) {
      val f = flashes[i]
      if (!f.active) continue
      f.x *= sx
      f.y *= sy
    }
    for (i in 0 until MAX_INSERTS) {
      val ins = inserts[i]
      if (!ins.active) continue
      ins.x *= sx
      ins.y *= sy
    }
    for (i in 0 until MAX_MORTARS) {
      val m = mortars[i]
      if (!m.active) continue
      m.x *= sx
      m.y *= sy
      m.vx *= sx
      m.vy *= sy
      for (tIdx in 0 until MAX_MORTAR_TRAIL) {
        m.trailX[tIdx] *= sx
        m.trailY[tIdx] *= sy
      }
    }
    for (i in 0 until MAX_PARTICLES) {
      val p = particles[i]
      if (!p.active) continue
      p.x *= sx
      p.y *= sy
      for (tIdx in 0 until p.trailMaxCount) {
        p.trailX[tIdx] *= sx
        p.trailY[tIdx] *= sy
      }
    }
  }

  /** Steps all particles, delayed inserts, flashes, kinetic steering forces, and triggers. */
  fun update(dtSeconds: Float, width: Float, height: Float, density: Float) {
    val dt = dtSeconds.coerceIn(0.0001f, 0.045f)
    elapsedSec += dt
    val safeDensity = density.coerceAtLeast(1f)

    // Subtle organic night breeze swaying falling curtains & leaves
    val windAccel = sin(elapsedSec * 0.52f) * 14f * safeDensity

    // 1. Update atmospheric flashes
    for (i in 0 until MAX_FLASHES) {
      val f = flashes[i]
      if (!f.active) continue
      f.age += dt
      if (f.age >= f.lifetime) {
        f.active = false
      }
    }

    // 2. Update delayed sub-shell inserts (Stutata Multi-Break & Thousand Chrysanthemums)
    var liveInserts = 0
    for (i in 0 until MAX_INSERTS) {
      val ins = inserts[i]
      if (!ins.active) continue
      ins.age += dt
      val damp = exp(-ins.drag * dt)
      ins.vx *= damp
      ins.vy = ins.vy * damp + ins.gravity * dt
      ins.x += ins.vx * dt
      ins.y += ins.vy * dt

      if (ins.age >= ins.detonateAtSec) {
        ins.active = false
        detonateInsert(ins, safeDensity, width, height)
      } else {
        liveInserts++
      }
    }
    activeInsertCount = liveInserts

    // 2b. Update omnidirectional flick mortars and detonate cleanly at apex/target/edge
    var liveMortars = 0
    for (i in 0 until MAX_MORTARS) {
      val m = mortars[i]
      if (!m.active) continue
      m.age += dt
      val damp = exp(-m.drag * dt)
      m.vx *= damp
      m.vy = m.vy * damp + m.gravity * dt
      m.x += m.vx * dt
      m.y += m.vy * dt

      m.trailSampleAcc += dt
      if (m.trailSampleAcc >= 0.012f) {
        m.trailSampleAcc = 0f
        m.pushTrailPoint(m.x, m.y)
      }

      // Shed glowing lift-charge sparks opposite the rocket's true 2D flight direction
      m.sparkAcc += dt
      if (m.sparkAcc >= 0.022f) {
        m.sparkAcc = 0f
        val spark = acquireParticle()
        if (spark != null) {
          initParticle(
            p = spark,
            x = m.x,
            y = m.y,
            z = 0f,
            vx = -m.vx * 0.14f + (rng.nextFloat() - 0.5f) * 48f * safeDensity,
            vy = -m.vy * 0.14f + (rng.nextFloat() - 0.5f) * 48f * safeDensity,
            vz = 0f,
            lifetime = 0.22f + rng.nextFloat() * 0.20f,
            drag = 2.8f,
            gravity = 115f * safeDensity,
            radius = (1.15f + rng.nextFloat() * 0.6f) * safeDensity,
            startColor = whiteCoreArgb,
            endColor = m.tailColor,
            tailColor = m.tailColor,
            tertiaryColor = m.tailColor,
            coreHeatFraction = 0.45f,
            strobeFreq = 0f,
            trailSteps = 3,
            triggerType = TRIGGER_NONE,
            isSubParticle = true,
          )
        }
      }

      val reachedFlightTime = m.age >= m.detonateAtSec
      val hitBoundaryMovingOut =
        (m.x <= width * 0.05f && m.vx < 0f) ||
          (m.x >= width * 0.95f && m.vx > 0f) ||
          (m.y <= height * 0.06f && m.vy < 0f) ||
          (m.y >= height * 0.94f && m.vy > 0f)
      if (reachedFlightTime || hitBoundaryMovingOut) {
        m.active = false
        spawnFirework(
          x = m.x.coerceIn(width * 0.06f, width * 0.94f),
          y = m.y.coerceIn(height * 0.07f, height * 0.93f),
          density = safeDensity,
          canvasWidth = width,
          canvasHeight = height,
          intensityMultiplier = 1.08f + m.launchEnergy * 0.26f,
          isRapidBarrage = false,
        )
      } else {
        liveMortars++
      }
    }
    activeMortarCount = liveMortars

    // 3. Update active particles (bounded to highestActiveParticleIdx to skip empty slots)
    val scanLimit = highestActiveParticleIdx
    var liveCount = 0
    var newHighest = -1
    for (i in 0..scanLimit) {
      val p = particles[i]
      if (!p.active) continue

      p.age += dt
      val totalDuration = p.igniteDelaySec + p.lifetime
      if (p.age >= totalDuration) {
        p.active = false
        continue
      }

      // Exponential aerodynamic drag + gravity + ambient wind
      val damp = exp(-p.drag * dt)
      p.vx = p.vx * damp + windAccel * dt * (if (p.isSubParticle) 1.35f else 0.72f)
      p.vy = p.vy * damp + p.gravity * dt
      p.vz *= damp

      // Apply structure-specific kinetic forces (Fish, Bees, Falling Leaves, Spinners)
      when (p.motionMode) {
        MOTION_FISH_DART -> {
          val spd = hypot(p.vx, p.vy).coerceAtLeast(1f)
          val perpX = -p.vy / spd
          val perpY = p.vx / spd
          val swerve = sin(p.age * p.oscFreq + p.oscPhase) * p.oscAmp * safeDensity
          p.vx += perpX * swerve * dt
          p.vy += perpY * swerve * dt
        }
        MOTION_BEE_SPIRAL -> {
          val angle = p.age * p.oscFreq + p.oscPhase
          val amp = p.oscAmp * safeDensity
          p.vx += cos(angle) * amp * dt
          p.vy += sin(angle) * amp * dt
        }
        MOTION_FALLING_LEAF -> {
          val flutter = sin(p.age * p.oscFreq + p.oscPhase) * p.oscAmp * safeDensity
          p.vx += flutter * dt
          // Gentle aerodynamic lift counteracting gravity slightly on wing crests
          p.vy -= kotlin.math.abs(cos(p.age * p.oscFreq + p.oscPhase)) * 22f * safeDensity * dt
        }
        MOTION_SPINNER_SWIRL -> {
          // Gentle rotational curl perpendicular to current velocity
          val curl = p.oscAmp * dt
          val nvx = p.vx * cos(curl) - p.vy * sin(curl)
          val nvy = p.vx * sin(curl) + p.vy * cos(curl)
          p.vx = nvx
          p.vy = nvy
        }
      }

      val depthScale = (1f + p.z * 0.00075f).coerceIn(0.68f, 1.32f)
      p.x += p.vx * dt * depthScale
      p.y += p.vy * dt * depthScale
      p.z += p.vz * dt

      // Handle Ghost Shell / Time Rain delayed ignition cleanly
      val burnAge = p.age - p.igniteDelaySec
      if (burnAge < 0f) {
        // Still dark/un-ignited — keep trail anchored to current moving position
        p.trailX[0] = p.x
        p.trailY[0] = p.y
        p.trailCount = 1
        p.trailHead = 0
        liveCount++
        newHighest = i
        continue
      }

      // Sample trail ring buffer at fixed time steps
      p.trailSampleAcc += dt
      if (p.trailSampleAcc >= TRAIL_SAMPLE_INTERVAL_SEC) {
        p.trailSampleAcc -= TRAIL_SAMPLE_INTERVAL_SEC
        p.pushTrailPoint(p.x, p.y)
      }

      val progress = (burnAge / p.lifetime).coerceIn(0f, 1f)

      // Execute secondary / tertiary triggers
      if (!p.triggered && p.triggerType != TRIGGER_NONE) {
        when (p.triggerType) {
          TRIGGER_CROSSETTE -> {
            if (progress >= p.triggerRatio) {
              p.triggered = true
              triggerCrossetteSplit(p, safeDensity, width, height)
              p.active = false
              continue
            }
          }
          TRIGGER_CRACKLE -> {
            if (progress >= p.triggerRatio) {
              p.triggered = true
              triggerCracklePop(p, safeDensity, width, height)
            }
          }
          TRIGGER_TIME_RAIN -> {
            if (progress >= p.triggerRatio) {
              p.triggered = true
              triggerTimeRainDrop(p, safeDensity, width, height)
            }
          }
          TRIGGER_MICRO_POP -> {
            if (progress >= p.triggerRatio) {
              p.triggered = true
              triggerMicroPopBurst(p, safeDensity, width, height)
            }
          }
          TRIGGER_SHED_EMBERS -> {
            p.shedAccumulator += dt
            if (p.shedAccumulator >= 0.058f && progress < 0.84f) {
              p.shedAccumulator = 0f
              if (rng.nextFloat() < p.shedChance) {
                spawnShedEmber(p, safeDensity)
              }
            }
          }
        }
      }

      // Generous off-screen margin so long streamers and curved wakes never cut off prematurely in landscape
      val margin = 240f * safeDensity
      if (p.x < -margin || p.x > width + margin || p.y > height + margin) {
        p.active = false
        continue
      }

      liveCount++
      newHighest = i
    }

    // Account for any child sparks spawned beyond scanLimit during triggers in this frame
    if (highestActiveParticleIdx > scanLimit) {
      for (i in (scanLimit + 1)..highestActiveParticleIdx) {
        if (particles[i].active) {
          liveCount++
          newHighest = i
        }
      }
    }

    activeParticleCount = liveCount
    highestActiveParticleIdx = newHighest
    if (liveCount == 0) {
      particleCursor = 0
    }
  }

  private fun detonateInsert(
    ins: DelayedInsert,
    density: Float,
    canvasWidth: Float,
    canvasHeight: Float,
  ) {
    spawnFlash(
      x = ins.x,
      y = ins.y,
      maxRadius = 46f * density,
      lifetime = 0.13f,
      colorArgb = ins.primaryMaterial.primaryArgb,
      isShockwaveRing = false,
    )

    val goldenAngle = 2.3999632f
    val count = ins.starCount
    for (i in 0 until count) {
      val p = acquireParticle() ?: break
      val u = ((i + 0.5f) / count) * 2f - 1f
      val phi = kotlin.math.acos(u.coerceIn(-1f, 1f))
      val theta = i * goldenAngle + (rng.nextFloat() - 0.5f) * 0.3f
      val sinPhi = sin(phi)
      val spd = ins.speedPx * (0.78f + rng.nextFloat() * 0.36f)

      initParticle(
        p = p,
        x = ins.x,
        y = ins.y,
        z = 0f,
        vx = sinPhi * cos(theta) * spd,
        vy = sinPhi * sin(theta) * spd,
        vz = cos(phi) * spd,
        lifetime = (0.65f + rng.nextFloat() * 0.55f) * ins.primaryMaterial.lifeBias,
        drag = 1.65f * ins.primaryMaterial.dragBias,
        gravity = ins.gravity,
        radius = ins.radiusPx,
        startColor = ins.primaryMaterial.primaryArgb,
        endColor = ins.secondaryMaterial.primaryArgb,
        tailColor = ins.primaryMaterial.tailArgb,
        tertiaryColor = ins.secondaryMaterial.primaryArgb,
        coreHeatFraction = 0.26f,
        strobeFreq = ins.primaryMaterial.intrinsicStrobeHz,
        trailSteps = ins.trailSteps,
        triggerType =
          if (ins.isCrackleInsert && rng.nextFloat() < 0.45f) TRIGGER_CRACKLE else TRIGGER_NONE,
        triggerRatio = 0.72f,
        isSubParticle = true,
      )
    }

    val xNorm = if (canvasWidth > 1f) (ins.x / canvasWidth).coerceIn(0f, 1f) else 0.5f
    val yNorm = if (canvasHeight > 1f) (ins.y / canvasHeight).coerceIn(0f, 1f) else 0.4f
    val zDepth = (0.35f + rng.nextFloat() * 0.45f).coerceIn(0.15f, 0.85f)
    val subMass = (ins.starCount / 46f).coerceIn(0.18f, 0.90f)
    listener?.onSubShellBreak(xNorm, yNorm, zDepth, subMass)
  }

  private fun triggerCrossetteSplit(
    parent: Particle,
    density: Float,
    canvasWidth: Float,
    canvasHeight: Float,
  ) {
    val baseAngle = rng.nextFloat() * TWO_PI
    val splitSpeed = (95f + rng.nextFloat() * 45f) * density
    for (k in 0 until 4) {
      val child = acquireParticle() ?: break
      val angle = baseAngle + k * (PI.toFloat() * 0.5f) + (rng.nextFloat() - 0.5f) * 0.16f
      initParticle(
        p = child,
        x = parent.x,
        y = parent.y,
        z = parent.z,
        vx = parent.vx * 0.32f + cos(angle) * splitSpeed,
        vy = parent.vy * 0.32f + sin(angle) * splitSpeed,
        vz = (rng.nextFloat() - 0.5f) * splitSpeed * 0.35f,
        lifetime = 0.55f + rng.nextFloat() * 0.35f,
        drag = 1.85f,
        gravity = parent.gravity * 0.85f,
        radius = parent.radius * 0.68f,
        startColor = whiteCoreArgb,
        endColor = parent.tertiaryColor,
        tailColor = parent.tailColor,
        tertiaryColor = parent.tertiaryColor,
        coreHeatFraction = 0.32f,
        strobeFreq = 0f,
        trailSteps = 6,
        triggerType = TRIGGER_NONE,
        isSubParticle = true,
      )
    }

    spawnFlash(
      x = parent.x,
      y = parent.y,
      maxRadius = 34f * density,
      lifetime = 0.10f,
      colorArgb = parent.startColor,
      isShockwaveRing = false,
    )

    val xNorm = if (canvasWidth > 1f) (parent.x / canvasWidth).coerceIn(0f, 1f) else 0.5f
    val yNorm = if (canvasHeight > 1f) (parent.y / canvasHeight).coerceIn(0f, 1f) else 0.4f
    val zDepth = (0.45f - parent.z * 0.0008f).coerceIn(0.10f, 0.90f)
    listener?.onCrossetteSplit(xNorm, yNorm, zDepth, 0.58f)
  }

  private fun triggerCracklePop(
    parent: Particle,
    density: Float,
    canvasWidth: Float,
    canvasHeight: Float,
  ) {
    val popCount = rng.nextInt(4, 8)
    val popSpeed = (52f + rng.nextFloat() * 58f) * density
    for (k in 0 until popCount) {
      val child = acquireParticle() ?: break
      val angle = rng.nextFloat() * TWO_PI
      val spd = popSpeed * (0.45f + rng.nextFloat() * 0.75f)
      initParticle(
        p = child,
        x = parent.x,
        y = parent.y,
        z = parent.z,
        vx = parent.vx * 0.2f + cos(angle) * spd,
        vy = parent.vy * 0.2f + sin(angle) * spd,
        vz = 0f,
        lifetime = 0.12f + rng.nextFloat() * 0.17f,
        drag = 3.7f,
        gravity = parent.gravity * 0.5f,
        radius = (1.35f + rng.nextFloat() * 0.8f) * density,
        startColor = whiteCoreArgb,
        endColor = parent.tertiaryColor,
        tailColor = parent.tailColor,
        tertiaryColor = parent.tertiaryColor,
        coreHeatFraction = 0.60f,
        strobeFreq = 0f,
        trailSteps = 2,
        triggerType = TRIGGER_NONE,
        isSubParticle = true,
      )
    }

    val xNorm = if (canvasWidth > 1f) (parent.x / canvasWidth).coerceIn(0f, 1f) else 0.5f
    val yNorm = if (canvasHeight > 1f) (parent.y / canvasHeight).coerceIn(0f, 1f) else 0.4f
    val zDepth = (0.45f - parent.z * 0.0008f).coerceIn(0.10f, 0.90f)
    listener?.onCracklePop(xNorm, yNorm, zDepth, 0.45f)
  }

  private fun triggerTimeRainDrop(
    parent: Particle,
    density: Float,
    canvasWidth: Float,
    canvasHeight: Float,
  ) {
    val dropCount = rng.nextInt(3, 6)
    for (k in 0 until dropCount) {
      val child = acquireParticle() ?: break
      initParticle(
        p = child,
        x = parent.x,
        y = parent.y,
        z = parent.z,
        vx = parent.vx * 0.15f + (rng.nextFloat() - 0.5f) * 32f * density,
        vy = parent.vy * 0.20f + (35f + rng.nextFloat() * 45f) * density,
        vz = 0f,
        lifetime = 0.42f + rng.nextFloat() * 0.42f,
        drag = 1.4f,
        gravity = 210f * density,
        radius = (1.4f + rng.nextFloat() * 0.7f) * density,
        startColor = parent.tertiaryColor,
        endColor = parent.tailColor,
        tailColor = parent.tailColor,
        tertiaryColor = parent.tertiaryColor,
        coreHeatFraction = 0.35f,
        strobeFreq = 26f,
        trailSteps = 5,
        triggerType = TRIGGER_NONE,
        isSubParticle = true,
      )
    }
    val xNorm = if (canvasWidth > 1f) (parent.x / canvasWidth).coerceIn(0f, 1f) else 0.5f
    val yNorm = if (canvasHeight > 1f) (parent.y / canvasHeight).coerceIn(0f, 1f) else 0.4f
    val zDepth = (0.48f - parent.z * 0.0008f).coerceIn(0.10f, 0.90f)
    listener?.onCracklePop(xNorm, yNorm, zDepth, 0.38f)
  }

  private fun triggerMicroPopBurst(
    parent: Particle,
    density: Float,
    canvasWidth: Float,
    canvasHeight: Float,
  ) {
    val count = rng.nextInt(5, 9)
    val spdBase = (68f + rng.nextFloat() * 34f) * density
    for (k in 0 until count) {
      val child = acquireParticle() ?: break
      val angle = (k.toFloat() / count) * TWO_PI + rng.nextFloat() * 0.3f
      initParticle(
        p = child,
        x = parent.x,
        y = parent.y,
        z = parent.z,
        vx = parent.vx * 0.25f + cos(angle) * spdBase,
        vy = parent.vy * 0.25f + sin(angle) * spdBase,
        vz = 0f,
        lifetime = 0.28f + rng.nextFloat() * 0.22f,
        drag = 2.6f,
        gravity = parent.gravity * 0.6f,
        radius = (1.5f + rng.nextFloat() * 0.7f) * density,
        startColor = parent.tertiaryColor,
        endColor = parent.tertiaryColor,
        tailColor = parent.tailColor,
        tertiaryColor = parent.tertiaryColor,
        coreHeatFraction = 0.30f,
        strobeFreq = 0f,
        trailSteps = 4,
        triggerType = TRIGGER_NONE,
        isSubParticle = true,
      )
    }
    val xNorm = if (canvasWidth > 1f) (parent.x / canvasWidth).coerceIn(0f, 1f) else 0.5f
    val yNorm = if (canvasHeight > 1f) (parent.y / canvasHeight).coerceIn(0f, 1f) else 0.4f
    val zDepth = (0.45f - parent.z * 0.0008f).coerceIn(0.10f, 0.90f)
    listener?.onCracklePop(xNorm, yNorm, zDepth, 0.35f)
  }

  private fun spawnShedEmber(parent: Particle, density: Float) {
    val ember = acquireParticle() ?: return
    val jitter = 22f * density
    initParticle(
      p = ember,
      x = parent.x,
      y = parent.y,
      z = parent.z,
      vx = parent.vx * 0.25f + (rng.nextFloat() - 0.5f) * jitter,
      vy = parent.vy * 0.25f + (rng.nextFloat() - 0.5f) * jitter,
      vz = 0f,
      lifetime = 0.26f + rng.nextFloat() * 0.34f,
      drag = 2.8f,
      gravity = parent.gravity * 0.55f,
      radius = (0.95f + rng.nextFloat() * 0.65f) * density,
      startColor = parent.startColor,
      endColor = parent.tailColor,
      tailColor = parent.tailColor,
      tertiaryColor = parent.tailColor,
      coreHeatFraction = 0.08f,
      strobeFreq = 16f,
      trailSteps = 2,
      triggerType = TRIGGER_NONE,
      isSubParticle = true,
    )
  }

  internal fun spawnFlash(
    x: Float,
    y: Float,
    maxRadius: Float,
    lifetime: Float,
    colorArgb: Int,
    isShockwaveRing: Boolean,
  ) {
    val f = flashes[flashCursor]
    flashCursor = (flashCursor + 1) % MAX_FLASHES
    f.active = true
    f.x = x
    f.y = y
    f.age = 0f
    f.lifetime = lifetime
    f.maxRadius = maxRadius
    f.colorArgb = colorArgb
    f.isShockwaveRing = isShockwaveRing
  }

  internal fun acquireInsert(): DelayedInsert {
    for (n in 0 until MAX_INSERTS) {
      val idx = (insertCursor + n) % MAX_INSERTS
      if (!inserts[idx].active) {
        insertCursor = (idx + 1) % MAX_INSERTS
        return inserts[idx]
      }
    }
    val fallback = inserts[insertCursor]
    insertCursor = (insertCursor + 1) % MAX_INSERTS
    return fallback
  }

  private fun acquireMortar(): ActiveMortar {
    for (n in 0 until MAX_MORTARS) {
      val idx = (mortarCursor + n) % MAX_MORTARS
      if (!mortars[idx].active) {
        mortarCursor = (idx + 1) % MAX_MORTARS
        return mortars[idx]
      }
    }
    val fallback = mortars[mortarCursor]
    mortarCursor = (mortarCursor + 1) % MAX_MORTARS
    return fallback
  }

  internal fun acquireParticle(): Particle? {
    for (n in 0 until 72) {
      val idx = (particleCursor + n) % MAX_PARTICLES
      if (!particles[idx].active) {
        particleCursor = (idx + 1) % MAX_PARTICLES
        if (idx > highestActiveParticleIdx) highestActiveParticleIdx = idx
        return particles[idx]
      }
    }
    for (n in 0 until 110) {
      val idx = (particleCursor + n) % MAX_PARTICLES
      if (particles[idx].isSubParticle) {
        particleCursor = (idx + 1) % MAX_PARTICLES
        if (idx > highestActiveParticleIdx) highestActiveParticleIdx = idx
        return particles[idx]
      }
    }
    val idx = particleCursor
    val fallback = particles[idx]
    particleCursor = (idx + 1) % MAX_PARTICLES
    if (idx > highestActiveParticleIdx) highestActiveParticleIdx = idx
    return fallback
  }

  internal fun initParticle(
    p: Particle,
    x: Float,
    y: Float,
    z: Float,
    vx: Float,
    vy: Float,
    vz: Float,
    lifetime: Float,
    drag: Float,
    gravity: Float,
    radius: Float,
    startColor: Int,
    endColor: Int,
    tailColor: Int,
    tertiaryColor: Int,
    coreHeatFraction: Float,
    strobeFreq: Float,
    trailSteps: Int,
    triggerType: Int,
    triggerRatio: Float = 0.74f,
    shedChance: Float = 0.45f,
    motionMode: Int = MOTION_BALLISTIC,
    oscFreq: Float = 0f,
    oscAmp: Float = 0f,
    igniteDelaySec: Float = 0f,
    isSubParticle: Boolean = false,
  ) {
    if (!p.active) {
      activeParticleCount++
    }
    p.active = true
    p.x = x
    p.y = y
    p.z = z
    p.vx = vx
    p.vy = vy
    p.vz = vz
    p.age = 0f
    p.igniteDelaySec = igniteDelaySec
    p.lifetime = lifetime.coerceAtLeast(0.10f)
    p.drag = drag
    p.gravity = gravity
    p.radius = radius
    p.startColor = startColor
    p.endColor = endColor
    p.tailColor = tailColor
    p.tertiaryColor = tertiaryColor
    p.coreHeatFraction = coreHeatFraction
    p.strobeFreq = strobeFreq
    p.strobePhase = rng.nextFloat() * TWO_PI
    p.motionMode = motionMode
    p.oscFreq = oscFreq
    p.oscPhase = rng.nextFloat() * TWO_PI
    p.oscAmp = oscAmp
    p.triggerType = triggerType
    p.triggerRatio = triggerRatio
    p.triggered = false
    p.shedAccumulator = 0f
    p.shedChance = shedChance
    p.isSubParticle = isSubParticle
    p.resetTrail(x, y, trailSteps)
  }
}
