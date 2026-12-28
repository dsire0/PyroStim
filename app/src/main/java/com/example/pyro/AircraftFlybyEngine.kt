package com.example.pyro

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Callback for era-accurate aircraft spawn, progressive damage, spinout, and mid-air destruction. */
interface AircraftEventListener {
  fun onFlybyLaunched(
    era: AircraftEra,
    engineCount: Int,
    formationSize: Int,
    startXNorm: Float,
    endXNorm: Float,
  )

  fun onAircraftOverheadPass(
    era: AircraftEra,
    formationSize: Int,
  )

  fun onAircraftDamaged(
    xNorm: Float,
    yNorm: Float,
    enteredSpinout: Boolean,
  ) {}

  fun onAircraftDestroyed(
    x: Float,
    y: Float,
    xNorm: Float,
    yNorm: Float,
    era: AircraftEra,
    wingspanPx: Float,
  ) {}
}

/** Progressive hull integrity stage driven by firework blast & star interactions. */
enum class AircraftDamageStage {
  HEALTHY,
  DAMAGED,
  SPINOUT,
}

/** Emergent non-scripted pilot intent dynamically blended per aircraft. */
enum class PilotMood {
  CRUISE_WANDER,
  SWEEP_BANK,
  BARREL_ROLL,
  CLIMB_LOOP,
  DIVE_SWOOP,
  EVADE_JINK,
  HELI_HOVER_STRAFE,
  WING_JOIN,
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

/** Randomized per-aircraft pyrotechnic streamer chemistry and physics recipe. */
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
 * Persistent autonomous 3D flight simulation, non-scripted aerobatic AI, progressive firework damage,
 * tumbling 3D spinout, mid-air destruction, and 3D debris shard engine for Pyro's 18 American
 * aircraft and helicopters.
 *
 * Vehicles swoop onto screen and stay airborne indefinitely—banking, pitching, barrel-rolling,
 * looping, hovering, and dodging blasts in real 3D—until destroyed by interactions with fireworks.
 */
class AircraftFlybyEngine(
  private val listener: AircraftEventListener? = null,
) {
  companion object {
    const val MAX_PLANES = 10
    const val MAX_DEBRIS = 96
    private const val TWO_PI = (PI * 2.0).toFloat()
    private const val HALF_PI = (PI * 0.5).toFloat()

    private fun defaultStreamer(): StreamerBlueprint =
      StreamerBlueprint(
        style = StreamerStyle.DENSE_RIBBON,
        primaryMaterial = BurnableMaterial.SODIUM_GOLD,
        secondaryMaterial = BurnableMaterial.STRONTIUM_RED,
        tertiaryMaterial = BurnableMaterial.COPPER_BLUE,
        lifetimeSec = 1.0f,
        drag = 1.6f,
        gravityDp = 45f,
        trailSteps = 6,
        radiusDp = 1.9f,
        strobeFreqHz = 0f,
        emitIntervalSec = 0.024f,
        sparkDensity = 1,
      )

    fun wrapAngle(rad: Float): Float {
      var a = rad
      while (a > PI) a -= TWO_PI
      while (a < -PI) a += TWO_PI
      return a
    }
  }

  class ActiveAircraft {
    var active: Boolean = false
    var voiceId: Int = 0
    var spec: AircraftSpec = AmericanAircraftCatalog.all[0]
    var streamer: StreamerBlueprint = defaultStreamer()
    var formationSlot: Int = 0
    var formationSize: Int = 1

    // Live 3D position, velocity, and full 3D rigid-body attitude
    var x: Float = 0f
    var y: Float = 0f
    var z: Float = 0f // Normalized depth/altitude (-0.35 far .. +0.42 close swoop)
    var vx: Float = 0f
    var vy: Float = 0f
    var vz: Float = 0f
    var speedPx: Float = 200f
    var baseCruiseSpeedPx: Float = 200f

    var headingRad: Float = 0f // Yaw in screen plane
    var pitchRad: Float = 0f // Nose pitch (+ up toward sky viewer, - dive)
    var rollRad: Float = 0f // Right-wing bank (+ right wing down, full +/-2pi on barrel rolls)
    var turnRateRad: Float = 0f
    var wingspanPx: Float = 60f
    var rotorPhaseRad: Float = 0f

    // Emergent non-scripted pilot AI state
    var mood: PilotMood = PilotMood.CRUISE_WANDER
    var moodTimerSec: Float = 2.0f
    var wanderAngle: Float = 0f
    var wanderPhase: Float = 0f
    var targetZ: Float = 0f
    var maneuverPhase: Float = 0f
    var maneuverDir: Float = 1f // +1 or -1 for spontaneous roll/loop direction
    var maneuverDuration: Float = 1.4f
    var heliHoverTargetX: Float = 0f
    var heliHoverTargetY: Float = 0f
    var agility: Float = 1.0f
    var ageSec: Float = 0f
    var hasEnteredScreen: Boolean = false

    // Progressive firework damage & spinout state
    var hp: Float = 120f
    var maxHp: Float = 120f
    var damageStage: AircraftDamageStage = AircraftDamageStage.HEALTHY
    var hitFlashSec: Float = 0f
    var hitCooldownSec: Float = 0f
    var smokeAccSec: Float = 0f
    var spinoutTimerSec: Float = 0f
    var spinoutDurationSec: Float = 1.45f
    var spinYawVel: Float = 0f
    var spinPitchVel: Float = 0f
    var spinRollVel: Float = 0f

    var emitAccSec: Float = 0f
    var visible: Boolean = true
    var overheadCooldownSec: Float = 0f
  }

  /** Tumbling 3D hull debris shard spawned when an aircraft explodes mid-air. */
  class ActiveDebris {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var z: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var vz: Float = 0f
    var rx: Float = 0f
    var ry: Float = 0f
    var rz: Float = 0f
    var vrx: Float = 0f
    var vry: Float = 0f
    var vrz: Float = 0f
    var sizePx: Float = 8f
    var ageSec: Float = 0f
    var lifetimeSec: Float = 1.4f
    var accentArgb: Int = 0xFFFFAA33.toInt()
    var emberHeat: Float = 1f
  }

  val planes: Array<ActiveAircraft> = Array(MAX_PLANES) { ActiveAircraft() }
  val debris: Array<ActiveDebris> = Array(MAX_DEBRIS) { ActiveDebris() }

  var activePlaneCount: Int = 0
    private set
  var activeDebrisCount: Int = 0
    private set
  var isAlchemyMode: Boolean = false

  private val rng = Random(System.nanoTime())
  private var cursor = 0
  private var debrisCursor = 0
  private var nextVoiceId = 1
  private var lastAircraftIndex = -1
  private var lastStyle: StreamerStyle? = null
  private val audioSlots = Array(AircraftAudioEngine.MAX_VOICES) { AircraftAudioTelemetry() }
  private val exhaustProjector = Aircraft3DProjector()

  /** Manually spawns 1–3 persistent 3D aircraft swooping onto screen from a random sky edge. */
  fun launchFlyby(width: Float, height: Float, density: Float) {
    if (width < 10f || height < 10f) return
    val safeDensity = density.coerceAtLeast(1f)

    // Pick non-repeating historical American aircraft or helicopter (~34% helicopter chance)
    val catalog = AmericanAircraftCatalog.all
    val wantHelicopter = rng.nextFloat() < 0.34f
    val pool =
      catalog.indices.filter { i ->
        val isHeli = catalog[i].era == AircraftEra.HELICOPTER
        isHeli == wantHelicopter && i != lastAircraftIndex
      }
    val idx =
      if (pool.isNotEmpty()) {
        pool[rng.nextInt(pool.size)]
      } else {
        var fallback = rng.nextInt(catalog.size)
        if (fallback == lastAircraftIndex) {
          fallback = (fallback + 1 + rng.nextInt(catalog.size - 1)) % catalog.size
        }
        fallback
      }
    lastAircraftIndex = idx
    val spec = catalog[idx]

    // Roll solo vs 2-craft wing vs rare 3-craft squadron (smaller if sky already busy)
    val formRoll = rng.nextFloat()
    val formationSize =
      when {
        activePlaneCount >= MAX_PLANES - 2 -> 1
        spec.type == AircraftType.B17_FLYING_FORTRESS ||
          spec.type == AircraftType.B2_SPIRIT ||
          spec.type == AircraftType.CH47_CHINOOK -> if (formRoll < 0.78f) 1 else 2
        formRoll < 0.62f -> 1
        formRoll < 0.86f -> 2
        else -> 3
      }

    val shortEdge = minOf(width, height)
    val wingspanPx =
      (spec.wingspanDp * 1.24f * safeDensity * (0.94f + rng.nextFloat() * 0.14f))
        .coerceIn(38f * safeDensity, shortEdge * 0.21f)

    // Spawn from any sky edge (left, right, or upper corners) aiming smoothly into the center sky
    val edgeRoll = rng.nextInt(4)
    val entryPad = wingspanPx * 0.85f
    val startX: Float
    val startY: Float
    when (edgeRoll) {
      0 -> {
        startX = -entryPad
        startY = height * (0.16f + rng.nextFloat() * 0.56f)
      }
      1 -> {
        startX = width + entryPad
        startY = height * (0.16f + rng.nextFloat() * 0.56f)
      }
      2 -> {
        startX = width * (0.18f + rng.nextFloat() * 0.64f)
        startY = -entryPad
      }
      else -> {
        startX = if (rng.nextBoolean()) -entryPad else width + entryPad
        startY = height * (0.20f + rng.nextFloat() * 0.45f)
      }
    }

    val aimX = width * (0.26f + rng.nextFloat() * 0.48f)
    val aimY = height * (0.22f + rng.nextFloat() * 0.46f)
    val initHeading = atan2(aimY - startY, aimX - startX)
    val fwdX = cos(initHeading)
    val fwdY = sin(initHeading)
    val perpX = -fwdY
    val perpY = fwdX

    // Moderate patrol speed so 3D rotation, banking, and firework targeting feel delicious & readable
    val baseCruise =
      (spec.baseSpeedDp * 0.62f * safeDensity * (0.90f + rng.nextFloat() * 0.22f))
        .coerceIn(72f * safeDensity, 240f * safeDensity)

    val baseStreamer = forgeStreamer(rng)
    val lateralStep = wingspanPx * 0.95f
    val trailStep = wingspanPx * 0.80f

    for (slot in 0 until formationSize) {
      val plane = acquirePlane()
      val side = when (slot) { 0 -> 0f; 1 -> -1f; else -> 1f }
      val back = if (slot == 0) 0f else 1f
      val ox = perpX * (side * lateralStep) - fwdX * (back * trailStep)
      val oy = perpY * (side * lateralStep) - fwdY * (back * trailStep)

      plane.active = true
      plane.voiceId = nextVoiceId++
      plane.spec = spec
      plane.formationSlot = slot
      plane.formationSize = formationSize
      plane.streamer = adaptStreamerForSlot(baseStreamer, slot, formationSize)

      plane.x = startX + ox
      plane.y = startY + oy
      plane.z = (rng.nextFloat() - 0.5f) * 0.26f
      plane.targetZ = (rng.nextFloat() - 0.5f) * 0.34f
      plane.baseCruiseSpeedPx = baseCruise
      plane.speedPx = baseCruise * 1.15f
      plane.headingRad = initHeading
      plane.vx = fwdX * plane.speedPx
      plane.vy = fwdY * plane.speedPx
      plane.vz = 0f
      plane.pitchRad = 0f
      plane.rollRad = (rng.nextFloat() - 0.5f) * 0.45f
      plane.turnRateRad = 0f
      plane.wingspanPx = wingspanPx
      plane.rotorPhaseRad = rng.nextFloat() * TWO_PI

      plane.agility = agilityFor(spec)
      plane.mood =
        if (spec.era == AircraftEra.HELICOPTER && rng.nextFloat() < 0.35f) PilotMood.HELI_HOVER_STRAFE
        else PilotMood.CRUISE_WANDER
      plane.moodTimerSec = 1.4f + rng.nextFloat() * 2.4f
      plane.wanderAngle = rng.nextFloat() * TWO_PI
      plane.wanderPhase = rng.nextFloat() * TWO_PI
      plane.maneuverPhase = 0f
      plane.maneuverDir = if (rng.nextBoolean()) 1f else -1f
      plane.maneuverDuration = 1.3f + rng.nextFloat() * 0.9f
      plane.heliHoverTargetX = aimX + ox * 0.5f
      plane.heliHoverTargetY = aimY + oy * 0.5f
      plane.ageSec = 0f
      plane.hasEnteredScreen = false

      val hpVal = maxHpFor(spec)
      plane.maxHp = hpVal
      plane.hp = hpVal
      plane.damageStage = AircraftDamageStage.HEALTHY
      plane.hitFlashSec = 0f
      plane.hitCooldownSec = 0f
      plane.smokeAccSec = 0f
      plane.spinoutTimerSec = 0f
      plane.spinoutDurationSec = 1.25f + rng.nextFloat() * 0.55f
      plane.spinYawVel = 0f
      plane.spinPitchVel = 0f
      plane.spinRollVel = 0f

      plane.emitAccSec = 0f
      plane.visible = true
      plane.overheadCooldownSec = 1.0f
    }

    recountActive()
    listener?.onFlybyLaunched(
      era = spec.era,
      engineCount = Aircraft3DCatalog.meshFor(spec.type).engines.size,
      formationSize = formationSize,
      startXNorm = (startX / width).coerceIn(0.05f, 0.95f),
      endXNorm = (aimX / width).coerceIn(0.05f, 0.95f),
    )
  }

  /**
   * Notifies airborne 3D aircraft of a firework detonation so nearby craft reactively jink,
   * take radial shockwave damage + kinetic knock, flash hot, and progress toward spinout/destruction.
   */
  fun notifyFireworkBurst(
    bx: Float,
    by: Float,
    blastRadiusPx: Float,
    energy: Float,
    width: Float,
    height: Float,
    density: Float,
    fireworksEngine: FireworksEngine,
  ) {
    if (activePlaneCount == 0) return
    val safeDensity = density.coerceAtLeast(1f)
    val effectiveRadius = blastRadiusPx.coerceAtLeast(88f * safeDensity)
    val evadeRadius = effectiveRadius * 2.15f

    for (i in 0 until MAX_PLANES) {
      val p = planes[i]
      if (!p.active || !p.visible) continue

      val dx = p.x - bx
      val dy = p.y - by
      val dist = hypot(dx, dy)
      val hullPad = p.wingspanPx * 0.44f

      if (dist < effectiveRadius + hullPad) {
        val prox = (1f - (dist / (effectiveRadius + hullPad)).coerceIn(0f, 1f))
        val invD = if (dist > 1f) 1f / dist else 1f
        val dirX = if (dist > 1f) dx * invD else cos(rng.nextFloat() * TWO_PI)
        val dirY = if (dist > 1f) dy * invD else sin(rng.nextFloat() * TWO_PI)

        // Direct or close blast deals chunky progressive damage; outer shockwave deals glancing knock
        val damage = (22f + prox * prox * 76f) * energy.coerceIn(0.45f, 1.45f)
        val knock = (65f + prox * 155f) * safeDensity
        applyDamageInternal(
          p = p,
          damage = damage,
          knockVx = dirX * knock,
          knockVy = dirY * knock,
          width = width,
          height = height,
          density = safeDensity,
          fw = fireworksEngine,
          forceInstantBreakIfSpinout = prox > 0.35f,
        )

        // Trigger immediate reactive evasive jink if still flying!
        if (p.active && p.damageStage != AircraftDamageStage.SPINOUT) {
          p.mood = PilotMood.EVADE_JINK
          p.moodTimerSec = 0.75f + rng.nextFloat() * 0.70f
          p.maneuverDir = if (rng.nextBoolean()) 1f else -1f
          p.targetZ = (p.z + (rng.nextFloat() - 0.5f) * 0.45f).coerceIn(-0.32f, 0.38f)
        }
      } else if (dist < evadeRadius && p.damageStage != AircraftDamageStage.SPINOUT && rng.nextFloat() < 0.65f) {
        // Organic non-scripted pilot reaction: notice nearby firework and bank/jink away!
        val awayHeading = atan2(dy, dx)
        val diff = wrapAngle(awayHeading - p.headingRad)
        p.turnRateRad += diff.coerceIn(-1.4f, 1.4f) * p.agility * 0.8f
        if (p.mood == PilotMood.CRUISE_WANDER) {
          p.mood = PilotMood.EVADE_JINK
          p.moodTimerSec = 0.65f + rng.nextFloat() * 0.60f
        }
      }
    }
  }

  /** Applies environmental damage (e.g., Alchemy lava/acid/fire/chain-pop) to a specific airborne craft. */
  fun applyEnvironmentalDamage(
    plane: ActiveAircraft,
    damage: Float,
    knockVx: Float,
    knockVy: Float,
    width: Float,
    height: Float,
    density: Float,
    fireworksEngine: FireworksEngine,
  ) {
    if (!plane.active || damage <= 0f) return
    applyDamageInternal(
      p = plane,
      damage = damage,
      knockVx = knockVx,
      knockVy = knockVy,
      width = width,
      height = height,
      density = density.coerceAtLeast(1f),
      fw = fireworksEngine,
      forceInstantBreakIfSpinout = false,
    )
  }

  /** Steps all persistent 3D aircraft, firework star/mortar impacts, spinouts, and 3D debris shards. */
  fun update(
    dtSeconds: Float,
    width: Float,
    height: Float,
    density: Float,
    fireworksEngine: FireworksEngine,
  ) {
    val dt = dtSeconds.coerceIn(0.0001f, 0.045f)
    val safeDensity = density.coerceAtLeast(1f)

    // 1. Update airborne 3D aircraft
    var livePlanes = 0
    for (i in 0 until MAX_PLANES) {
      val p = planes[i]
      if (!p.active) continue

      p.ageSec += dt
      if (p.hitFlashSec > 0f) p.hitFlashSec = (p.hitFlashSec - dt).coerceAtLeast(0f)
      if (p.hitCooldownSec > 0f) p.hitCooldownSec = (p.hitCooldownSec - dt).coerceAtLeast(0f)
      if (p.overheadCooldownSec > 0f) p.overheadCooldownSec = (p.overheadCooldownSec - dt).coerceAtLeast(0f)

      val marginX = (width * 0.10f).coerceAtLeast(p.wingspanPx * 0.65f)
      val marginY = (height * 0.10f).coerceAtLeast(p.wingspanPx * 0.65f)
      if (!p.hasEnteredScreen && p.x in marginX..(width - marginX) && p.y in marginY..(height - marginY)) {
        p.hasEnteredScreen = true
      }

      if (p.damageStage == AircraftDamageStage.SPINOUT) {
        updateSpinout(p, dt, width, height, safeDensity, fireworksEngine)
      } else {
        updateAutonomousFlight(p, i, dt, width, height, safeDensity)
        checkFireworkProjectiles(p, width, height, safeDensity, fireworksEngine)
      }

      if (!p.active) continue

      // Spin 3D rotors (slower & irregular during spinout!)
      val rotors = Aircraft3DCatalog.meshFor(p.spec.type).rotors
      if (rotors.isNotEmpty()) {
        val mainBlades = rotors[0].bladeCount
        val baseSpin = if (mainBlades <= 2) 23f else 31f
        val spinFactor = if (p.damageStage == AircraftDamageStage.SPINOUT) 0.42f else 1.0f
        p.rotorPhaseRad = (p.rotorPhaseRad + dt * baseSpin * spinFactor) % TWO_PI
      }

      // Emit pyrotechnic streamers from 3D engine nozzles + damage smoke/fire leaks
      emitFromAllEngines(p, dt, safeDensity, fireworksEngine)
      if (!isAlchemyMode && p.damageStage != AircraftDamageStage.HEALTHY) {
        emitDamagePlume(p, dt, safeDensity, fireworksEngine)
      }

      livePlanes++
    }
    activePlaneCount = livePlanes

    // 2. Update tumbling 3D debris shards from destroyed aircraft
    var liveDebris = 0
    val gravityPx = 210f * safeDensity
    for (i in 0 until MAX_DEBRIS) {
      val d = debris[i]
      if (!d.active) continue
      d.ageSec += dt
      if (d.ageSec >= d.lifetimeSec) {
        d.active = false
        continue
      }
      val dragMul = (1f - 0.85f * dt).coerceAtLeast(0.5f)
      d.vx *= dragMul
      d.vy = d.vy * dragMul + gravityPx * dt
      d.vz *= dragMul
      d.x += d.vx * dt
      d.y += d.vy * dt
      d.z += d.vz * dt
      d.rx += d.vrx * dt
      d.ry += d.vry * dt
      d.rz += d.vrz * dt
      d.emberHeat = (1f - d.ageSec / d.lifetimeSec).coerceIn(0f, 1f)
      liveDebris++
    }
    activeDebrisCount = liveDebris
  }

  /**
   * Non-scripted emergent 3D steering & aerobatic pilot AI.
   * Smoothly blends wander, altitude arcs, spontaneous barrel rolls/loops/dives, helicopter
   * hover-strafes, mutual separation, impromptu wing-pairing, and soft edge banking.
   */
  private fun updateAutonomousFlight(
    p: ActiveAircraft,
    selfIdx: Int,
    dt: Float,
    width: Float,
    height: Float,
    density: Float,
  ) {
    val isHeli = p.spec.era == AircraftEra.HELICOPTER

    // Mood transition with unconstrained organic timers
    p.moodTimerSec -= dt
    if (p.moodTimerSec <= 0f) {
      pickNextMood(p, width, height)
    }

    // Smooth wander perturbation (multi-frequency organic noise, never periodic)
    p.wanderPhase += dt * (0.95f + p.agility * 0.45f)
    p.wanderAngle += (rng.nextFloat() - 0.5f) * dt * 2.8f

    var desiredTurnRate = sin(p.wanderPhase) * 0.45f + sin(p.wanderPhase * 0.37f + p.wanderAngle) * 0.55f
    var desiredSpeed = p.baseCruiseSpeedPx
    var desiredPitch = (p.targetZ - p.z) * 1.9f + sin(p.wanderPhase * 0.85f) * (if (isHeli) 0.16f else 0.28f)
    var extraRoll = 0f

    when (p.mood) {
      PilotMood.CRUISE_WANDER -> {
        desiredTurnRate *= 0.92f * p.agility
      }
      PilotMood.SWEEP_BANK -> {
        desiredTurnRate = p.maneuverDir * (1.05f + 0.62f * p.agility)
        desiredSpeed = p.baseCruiseSpeedPx * 1.14f
        desiredPitch += sin(p.wanderPhase * 1.3f) * 0.32f
      }
      PilotMood.BARREL_ROLL -> {
        p.maneuverPhase += dt / p.maneuverDuration.coerceAtLeast(0.75f)
        val t = p.maneuverPhase.coerceIn(0f, 1f)
        // Smooth ease-in-out full 360-degree aileron roll!
        val smoothRoll = t * t * (3f - 2f * t)
        extraRoll = p.maneuverDir * TWO_PI * smoothRoll
        desiredTurnRate = p.maneuverDir * 0.42f
        desiredSpeed = p.baseCruiseSpeedPx * 1.18f
        desiredPitch = sin(t * PI.toFloat()) * 0.36f
        if (p.maneuverPhase >= 1f) {
          p.mood = PilotMood.CRUISE_WANDER
          p.moodTimerSec = 1.2f + rng.nextFloat() * 1.8f
        }
      }
      PilotMood.CLIMB_LOOP -> {
        p.maneuverPhase += dt / p.maneuverDuration.coerceAtLeast(1.1f)
        val t = p.maneuverPhase.coerceIn(0f, 1f)
        // Dramatic nose-high climbing pitch + inverted top-of-loop roll crest!
        desiredPitch = sin(t * TWO_PI) * 0.92f
        extraRoll = sin(t * PI.toFloat()) * PI.toFloat() * p.maneuverDir * 0.95f
        desiredTurnRate = p.maneuverDir * (1.30f + 0.60f * sin(t * PI.toFloat()))
        desiredSpeed = p.baseCruiseSpeedPx * (0.86f + 0.32f * cos(t * TWO_PI))
        p.targetZ = (0.38f * sin(t * PI.toFloat())).coerceIn(-0.34f, 0.42f)
        if (p.maneuverPhase >= 1f) {
          p.mood = PilotMood.DIVE_SWOOP
          p.moodTimerSec = 1.0f + rng.nextFloat() * 0.95f
          p.targetZ = -0.22f + rng.nextFloat() * 0.24f
        }
      }
      PilotMood.DIVE_SWOOP -> {
        desiredSpeed = p.baseCruiseSpeedPx * 1.34f
        desiredPitch = -0.52f
        desiredTurnRate = p.maneuverDir * 0.78f * p.agility
      }
      PilotMood.EVADE_JINK -> {
        desiredSpeed = p.baseCruiseSpeedPx * 1.30f
        desiredTurnRate = p.maneuverDir * 2.25f * p.agility
        desiredPitch = 0.40f * sin(p.ageSec * 5.2f)
        extraRoll = p.maneuverDir * 0.92f
      }
      PilotMood.HELI_HOVER_STRAFE -> {
        // Authentic rotorcraft behavior: flare nose-up to slow, orbit/strafe around hover spot, pedal-yaw!
        val toHx = p.heliHoverTargetX - p.x
        val toHy = p.heliHoverTargetY - p.y
        val distH = hypot(toHx, toHy)
        if (distH > p.wingspanPx * 1.4f) {
          val toAngle = atan2(toHy, toHx)
          val diff = wrapAngle(toAngle - p.headingRad)
          desiredTurnRate = diff.coerceIn(-2.2f, 2.2f)
          desiredSpeed = p.baseCruiseSpeedPx * 0.92f
          desiredPitch = -0.38f // Nose tilts forward during helicopter dash
        } else {
          // Orbit & pedal turn slowly while flaring nose up clearly!
          desiredTurnRate = p.maneuverDir * (0.95f + 0.45f * sin(p.ageSec * 1.8f))
          desiredSpeed = p.baseCruiseSpeedPx * 0.34f
          desiredPitch = 0.34f + 0.10f * sin(p.ageSec * 2.4f)
        }
      }
      PilotMood.WING_JOIN -> {
        // Loosely steer toward another healthy airborne craft without locking rigidly
        var nearestIdx = -1
        var nearestD = Float.MAX_VALUE
        for (j in 0 until MAX_PLANES) {
          if (j == selfIdx) continue
          val other = planes[j]
          if (!other.active || other.damageStage == AircraftDamageStage.SPINOUT) continue
          val d = hypot(other.x - p.x, other.y - p.y)
          if (d < nearestD) {
            nearestD = d
            nearestIdx = j
          }
        }
        if (nearestIdx >= 0 && nearestD > p.wingspanPx * 1.6f) {
          val other = planes[nearestIdx]
          val targetX = other.x - cos(other.headingRad) * p.wingspanPx * 1.2f
          val targetY = other.y - sin(other.headingRad) * p.wingspanPx * 1.2f
          val diff = wrapAngle(atan2(targetY - p.y, targetX - p.x) - p.headingRad)
          desiredTurnRate = diff.coerceIn(-1.7f, 1.7f) * p.agility
          desiredSpeed = (other.speedPx * 1.05f).coerceIn(p.baseCruiseSpeedPx * 0.75f, p.baseCruiseSpeedPx * 1.25f)
        }
      }
    }

    // Soft mutual separation so craft never stack directly on top of each other
    val sepDist = p.wingspanPx * 1.55f
    var sepX = 0f
    var sepY = 0f
    for (j in 0 until MAX_PLANES) {
      if (j == selfIdx) continue
      val o = planes[j]
      if (!o.active) continue
      val dx = p.x - o.x
      val dy = p.y - o.y
      val d = hypot(dx, dy)
      if (d > 1f && d < sepDist) {
        val push = (sepDist - d) / sepDist
        sepX += (dx / d) * push
        sepY += (dy / d) * push
      }
    }
    if (sepX != 0f || sepY != 0f) {
      val sepAngle = atan2(sepY, sepX)
      val diff = wrapAngle(sepAngle - p.headingRad)
      desiredTurnRate += diff.coerceIn(-1.4f, 1.4f) * 1.35f
    }

    // Smooth centripetal sky-edge containment (banks gracefully back into frame, zero wall-bounce!)
    val padX = (width * 0.14f).coerceAtLeast(p.wingspanPx * 0.90f)
    val padY = (height * 0.13f).coerceAtLeast(p.wingspanPx * 0.85f)
    val softWallX =
      when {
        p.x < padX -> (padX - p.x) / padX
        p.x > width - padX -> -((p.x - (width - padX)) / padX)
        else -> 0f
      }
    val softWallY =
      when {
        p.y < padY -> (padY - p.y) / padY
        p.y > height - padY -> -((p.y - (height - padY)) / padY)
        else -> 0f
      }
    if (softWallX != 0f || softWallY != 0f) {
      val urgency = hypot(softWallX, softWallY).coerceIn(0f, 1.8f)
      val centerAngle = atan2(height * 0.48f - p.y, width * 0.50f - p.x)
      val diff = wrapAngle(centerAngle - p.headingRad)
      // Once inside screen, steer back smoothly; while first entering, gently guide inward
      val edgeGain = if (p.hasEnteredScreen) (1.8f + urgency * 2.8f) * p.agility else 0.9f
      desiredTurnRate += diff * edgeGain
    }

    // Damaged wobble adds tactile visual vulnerability
    if (p.damageStage == AircraftDamageStage.DAMAGED) {
      desiredTurnRate += sin(p.ageSec * 7.5f + p.voiceId) * 0.42f
      desiredSpeed *= 0.88f
    }

    // Integrate smooth heading, speed, 3D altitude, and realistic aerodynamic bank/pitch
    val turnBlend = (dt * (4.2f + p.agility * 1.8f)).coerceIn(0f, 1f)
    val maxTurn = (2.8f + p.agility * 1.3f)
    p.turnRateRad += (desiredTurnRate.coerceIn(-maxTurn, maxTurn) - p.turnRateRad) * turnBlend
    p.headingRad = wrapAngle(p.headingRad + p.turnRateRad * dt)

    p.speedPx += (desiredSpeed - p.speedPx) * (dt * 2.6f).coerceIn(0f, 1f)
    val fwdX = cos(p.headingRad)
    val fwdY = sin(p.headingRad)

    // Blend current velocity toward forward nose (allowing brief blast-knock drift & helicopter side-slip!)
    val alignRate = if (isHeli) 3.4f else 5.2f
    p.vx += (fwdX * p.speedPx - p.vx) * (dt * alignRate).coerceIn(0f, 1f)
    p.vy += (fwdY * p.speedPx - p.vy) * (dt * alignRate).coerceIn(0f, 1f)

    p.x += p.vx * dt
    p.y += p.vy * dt

    // Hard safety net only far outside screen once entered (keeps every craft on screen even during extreme knock)
    if (p.hasEnteredScreen) {
      val clampPad = p.wingspanPx * 0.35f
      if (p.x < -clampPad) { p.x = -clampPad; p.vx = abs(p.vx) * 0.5f }
      if (p.x > width + clampPad) { p.x = width + clampPad; p.vx = -abs(p.vx) * 0.5f }
      if (p.y < -clampPad) { p.y = -clampPad; p.vy = abs(p.vy) * 0.5f }
      if (p.y > height + clampPad) { p.y = height + clampPad; p.vy = -abs(p.vy) * 0.5f }
    }

    // Smooth 3D altitude oscillation (subtle perspective scale breathing)
    p.vz += ((p.targetZ - p.z) * 1.8f - p.vz * 2.2f) * dt
    p.z = (p.z + p.vz * dt).coerceIn(-0.36f, 0.42f)

    // Physically coupled 3D bank roll (turns visibly tilt the wings in 3D!) + maneuver rolls
    val bankFromTurn = (p.turnRateRad * (if (isHeli) 0.44f else 0.74f)).coerceIn(-1.28f, 1.28f)
    val targetRoll =
      if (p.mood == PilotMood.BARREL_ROLL) {
        extraRoll
      } else {
        bankFromTurn + extraRoll + (if (p.damageStage == AircraftDamageStage.DAMAGED) sin(p.ageSec * 9.5f) * 0.22f else 0f)
      }
    if (p.mood == PilotMood.BARREL_ROLL) {
      p.rollRad = targetRoll
    } else {
      val rollDiff = wrapAngle(targetRoll - p.rollRad)
      p.rollRad = wrapAngle(p.rollRad + rollDiff * (dt * 6.5f).coerceIn(0f, 1f))
    }

    // Physically coupled 3D nose pitch
    val heliDashPitch = if (isHeli) -(p.speedPx / p.baseCruiseSpeedPx.coerceAtLeast(1f) - 0.55f) * 0.36f else 0f
    val targetPitch = (desiredPitch + heliDashPitch + p.vz * 0.90f).coerceIn(-0.95f, 0.95f)
    p.pitchRad += (targetPitch - p.pitchRad) * (dt * 5.0f).coerceIn(0f, 1f)

    // Subtle overhead rumble when a swooping craft passes close across the middle of the sky
    if (p.overheadCooldownSec <= 0f && p.z > 0.16f && abs(p.x - width * 0.5f) < width * 0.10f) {
      p.overheadCooldownSec = 6.5f
      listener?.onAircraftOverheadPass(p.spec.era, 1)
    }
  }

  private fun pickNextMood(p: ActiveAircraft, width: Float, height: Float) {
    val isHeli = p.spec.era == AircraftEra.HELICOPTER
    p.maneuverPhase = 0f
    p.maneuverDir = if (rng.nextBoolean()) 1f else -1f
    p.targetZ = -0.32f + rng.nextFloat() * 0.72f

    val roll = rng.nextFloat()
    if (isHeli) {
      p.mood =
        when {
          roll < 0.34f -> {
            p.heliHoverTargetX = width * (0.20f + rng.nextFloat() * 0.60f)
            p.heliHoverTargetY = height * (0.18f + rng.nextFloat() * 0.58f)
            PilotMood.HELI_HOVER_STRAFE
          }
          roll < 0.58f -> PilotMood.CRUISE_WANDER
          roll < 0.82f -> PilotMood.SWEEP_BANK
          roll < 0.92f && activePlaneCount > 1 -> PilotMood.WING_JOIN
          else -> PilotMood.DIVE_SWOOP
        }
      p.moodTimerSec = 1.4f + rng.nextFloat() * 2.4f
    } else {
      val canAerobatic = p.spec.type != AircraftType.B17_FLYING_FORTRESS && p.spec.type != AircraftType.B2_SPIRIT
      p.mood =
        when {
          roll < 0.18f -> PilotMood.CRUISE_WANDER
          roll < 0.38f -> PilotMood.SWEEP_BANK
          canAerobatic && roll < 0.62f -> {
            p.maneuverDuration = 1.0f + rng.nextFloat() * 0.60f
            PilotMood.BARREL_ROLL
          }
          canAerobatic && roll < 0.80f -> {
            p.maneuverDuration = 1.35f + rng.nextFloat() * 0.80f
            PilotMood.CLIMB_LOOP
          }
          roll < 0.92f -> PilotMood.DIVE_SWOOP
          activePlaneCount > 1 -> PilotMood.WING_JOIN
          else -> PilotMood.SWEEP_BANK
        }
      p.moodTimerSec =
        when (p.mood) {
          PilotMood.BARREL_ROLL, PilotMood.CLIMB_LOOP -> p.maneuverDuration + 0.25f
          else -> 1.2f + rng.nextFloat() * 2.1f
        }
    }
  }

  /** Checks active rising mortars and fast firework stars for physical impacts against the 3D hull. */
  private fun checkFireworkProjectiles(
    p: ActiveAircraft,
    width: Float,
    height: Float,
    density: Float,
    fw: FireworksEngine,
  ) {
    if (p.hitCooldownSec > 0f) return
    val hitR = p.wingspanPx * 0.46f
    val hitR2 = hitR * hitR

    // 1. Direct mortar strike (heavy impact + instant mortar detonation!)
    if (fw.activeMortarCount > 0) {
      val mortars = fw.mortars
      for (m in mortars.indices) {
        val mortar = mortars[m]
        if (!mortar.active) continue
        val dx = p.x - mortar.x
        val dy = p.y - mortar.y
        if (dx * dx + dy * dy <= hitR2 * 1.15f) {
          mortar.detonateAtSec = mortar.age // Trigger immediate mid-air mortar detonation next tick!
          applyDamageInternal(
            p = p,
            damage = 44f + mortar.launchEnergy * 24f,
            knockVx = mortar.vx * 0.35f,
            knockVy = mortar.vy * 0.35f,
            width = width,
            height = height,
            density = density,
            fw = fw,
            forceInstantBreakIfSpinout = true,
          )
          return
        }
      }
    }

    // 2. Struck by high-energy non-sub firework stars (sampled stride for locked 60fps even at 4000 stars!)
    val maxIdx = fw.highestActiveParticleIdx
    if (maxIdx < 0) return
    val particles = fw.particles
    var starHits = 0
    var knockX = 0f
    var knockY = 0f
    var i = 0
    while (i <= maxIdx) {
      val pt = particles[i]
      if (pt.active && !pt.isSubParticle && pt.age >= pt.igniteDelaySec && pt.age < pt.lifetime * 0.72f) {
        val dx = p.x - pt.x
        val dy = p.y - pt.y
        if (dx * dx + dy * dy <= hitR2) {
          starHits++
          knockX += pt.vx * 0.12f
          knockY += pt.vy * 0.12f
          // Deflect the firework star off the 3D airframe like a hot metallic ricochet!
          pt.vx = -pt.vx * 0.55f + (rng.nextFloat() - 0.5f) * 90f * density
          pt.vy = -pt.vy * 0.55f + (rng.nextFloat() - 0.5f) * 90f * density
          if (starHits >= 4) break
        }
      }
      i += 2
    }

    if (starHits > 0) {
      val dmg = (starHits * 7.5f).coerceAtMost(28f)
      applyDamageInternal(
        p = p,
        damage = dmg,
        knockVx = knockX.coerceIn(-120f * density, 120f * density),
        knockVy = knockY.coerceIn(-120f * density, 120f * density),
        width = width,
        height = height,
        density = density,
        fw = fw,
        forceInstantBreakIfSpinout = starHits >= 3,
      )
      p.hitCooldownSec = 0.085f
    }
  }

  private fun applyDamageInternal(
    p: ActiveAircraft,
    damage: Float,
    knockVx: Float,
    knockVy: Float,
    width: Float,
    height: Float,
    density: Float,
    fw: FireworksEngine,
    forceInstantBreakIfSpinout: Boolean,
  ) {
    if (!p.active) return

    p.vx += knockVx
    p.vy += knockVy
    p.hitFlashSec = 0.11f

    if (p.damageStage == AircraftDamageStage.SPINOUT) {
      p.spinoutTimerSec += if (forceInstantBreakIfSpinout) p.spinoutDurationSec else 0.35f
      if (p.spinoutTimerSec >= p.spinoutDurationSec) {
        detonateAircraft(p, width, height, density, fw)
      }
      return
    }

    p.hp = (p.hp - damage).coerceAtLeast(0f)
    val xNorm = (p.x / width.coerceAtLeast(1f)).coerceIn(0.02f, 0.98f)
    val yNorm = (p.y / height.coerceAtLeast(1f)).coerceIn(0.02f, 0.98f)

    if (p.hp <= 0f) {
      // Enter dramatic 3D uncontrolled spinout before final mid-air breakup!
      p.damageStage = AircraftDamageStage.SPINOUT
      p.spinoutTimerSec = 0f
      p.spinoutDurationSec = 1.10f + rng.nextFloat() * 0.65f
      val dir = if (rng.nextBoolean()) 1f else -1f
      p.spinYawVel = dir * (4.8f + rng.nextFloat() * 4.2f)
      p.spinPitchVel = (rng.nextFloat() - 0.35f) * 5.2f
      p.spinRollVel = dir * (7.5f + rng.nextFloat() * 5.5f)
      listener?.onAircraftDamaged(xNorm, yNorm, enteredSpinout = true)
    } else if (p.hp <= p.maxHp * 0.66f) {
      if (p.damageStage == AircraftDamageStage.HEALTHY) {
        p.damageStage = AircraftDamageStage.DAMAGED
      }
      listener?.onAircraftDamaged(xNorm, yNorm, enteredSpinout = false)
    } else {
      listener?.onAircraftDamaged(xNorm, yNorm, enteredSpinout = false)
    }
  }

  /** Steps a critically damaged aircraft through an uncontrolled 3D corkscrew spinout until breakup. */
  private fun updateSpinout(
    p: ActiveAircraft,
    dt: Float,
    width: Float,
    height: Float,
    density: Float,
    fw: FireworksEngine,
  ) {
    p.spinoutTimerSec += dt
    val progress = (p.spinoutTimerSec / p.spinoutDurationSec.coerceAtLeast(0.5f)).coerceIn(0f, 1f)

    // Wild 3-axis aerodynamic tumble + downward corkscrew drift
    p.headingRad = wrapAngle(p.headingRad + p.spinYawVel * (1f + progress * 0.6f) * dt)
    p.pitchRad = wrapAngle(p.pitchRad + p.spinPitchVel * dt)
    p.rollRad = wrapAngle(p.rollRad + p.spinRollVel * dt)

    val spiralDrag = (1f - 1.25f * dt).coerceAtLeast(0.5f)
    p.vx = p.vx * spiralDrag + cos(p.headingRad) * 90f * density * dt
    p.vy = p.vy * spiralDrag + (130f * density + sin(p.headingRad) * 65f * density) * dt
    p.x = (p.x + p.vx * dt).coerceIn(p.wingspanPx * 0.3f, width - p.wingspanPx * 0.3f)
    p.y = (p.y + p.vy * dt).coerceIn(p.wingspanPx * 0.3f, height - p.wingspanPx * 0.3f)
    p.z = (p.z - 0.18f * dt).coerceIn(-0.40f, 0.42f)

    // Check if another blast/star finishes it mid-spinout
    checkFireworkProjectiles(p, width, height, density, fw)
    if (!p.active) return

    if (p.spinoutTimerSec >= p.spinoutDurationSec) {
      detonateAircraft(p, width, height, density, fw)
    }
  }

  /** Shatters an aircraft mid-air into a fiery explosion burst + spinning 3D hull debris shards! */
  private fun detonateAircraft(
    p: ActiveAircraft,
    width: Float,
    height: Float,
    density: Float,
    fw: FireworksEngine,
  ) {
    val bx = p.x
    val by = p.y
    val bz = p.z
    val era = p.spec.era
    val span = p.wingspanPx
    val accentArgb = p.streamer.primaryMaterial.primaryArgb
    val secondaryArgb = p.streamer.secondaryMaterial.primaryArgb

    p.active = false
    p.visible = false

    // Alchemy mode handles the explosion purely via cellular physics in onAircraftDestroyed
    if (!isAlchemyMode) {
      // 1. Bright incandescent flash + expanding shockwave ring
      fw.spawnFlash(
        x = bx,
        y = by,
        maxRadius = (span * 2.15f).coerceIn(95f * density, 240f * density),
        lifetime = 0.24f,
        colorArgb = 0xFFFFB24A.toInt(),
        isShockwaveRing = false,
      )
      fw.spawnFlash(
        x = bx,
        y = by,
        maxRadius = (span * 2.75f).coerceIn(130f * density, 290f * density),
        lifetime = 0.36f,
        colorArgb = accentArgb,
        isShockwaveRing = true,
      )

      // 2. Fiery pyrotechnic explosion burst & burning wreckage embers
      val sparkCount = 46
      for (k in 0 until sparkCount) {
        val pt = fw.acquireParticle() ?: break
        val ang = rng.nextFloat() * TWO_PI
        val spd = (75f + rng.nextFloat() * 255f) * density
        val isCoreFire = k < 20
        fw.initParticle(
          p = pt,
          x = bx + (rng.nextFloat() - 0.5f) * span * 0.25f,
          y = by + (rng.nextFloat() - 0.5f) * span * 0.25f,
          z = (rng.nextFloat() - 0.5f) * 50f,
          vx = p.vx * 0.25f + cos(ang) * spd,
          vy = p.vy * 0.25f + sin(ang) * spd,
          vz = (rng.nextFloat() - 0.5f) * 80f * density,
          lifetime = if (isCoreFire) 0.42f + rng.nextFloat() * 0.45f else 0.78f + rng.nextFloat() * 0.85f,
          drag = if (isCoreFire) 2.6f else 1.55f,
          gravity = (if (isCoreFire) 40f else 135f) * density,
          radius = (if (isCoreFire) 3.4f else 2.1f) * density * (0.8f + rng.nextFloat() * 0.5f),
          startColor = if (isCoreFire) fw.whiteCoreArgb else accentArgb,
          endColor = if (isCoreFire) 0xFFFF5518.toInt() else secondaryArgb,
          tailColor = 0xFFFF8822.toInt(),
          tertiaryColor = 0xFFCC3311.toInt(),
          coreHeatFraction = if (isCoreFire) 0.48f else 0.22f,
          strobeFreq = if (k % 5 == 0) 20f else 0f,
          trailSteps = if (isCoreFire) 5 else 7,
          triggerType = if (k % 7 == 0) FireworksEngine.TRIGGER_CRACKLE else FireworksEngine.TRIGGER_NONE,
          isSubParticle = true,
        )
      }

      // 3. Spawn 12–16 tumbling 3D debris shards (non-alchemy modes only)
      val shardCount = 14
      for (s in 0 until shardCount) {
        val d = acquireDebris()
        val ang = (s.toFloat() / shardCount) * TWO_PI + (rng.nextFloat() - 0.5f) * 0.45f
        val spd = (68f + rng.nextFloat() * 190f) * density
        d.active = true
        d.x = bx + (rng.nextFloat() - 0.5f) * span * 0.35f
        d.y = by + (rng.nextFloat() - 0.5f) * span * 0.35f
        d.z = bz
        d.vx = p.vx * 0.30f + cos(ang) * spd
        d.vy = p.vy * 0.30f + sin(ang) * spd - 35f * density
        d.vz = (rng.nextFloat() - 0.5f) * 0.6f
        d.rx = rng.nextFloat() * TWO_PI
        d.ry = rng.nextFloat() * TWO_PI
        d.rz = rng.nextFloat() * TWO_PI
        d.vrx = (rng.nextFloat() - 0.5f) * 16f
        d.vry = (rng.nextFloat() - 0.5f) * 16f
        d.vrz = (rng.nextFloat() - 0.5f) * 16f
        d.sizePx = (span * (0.12f + rng.nextFloat() * 0.14f)).coerceIn(6f * density, 18f * density)
        d.ageSec = 0f
        d.lifetimeSec = 1.05f + rng.nextFloat() * 0.95f
        d.accentArgb = if (s % 3 == 0) accentArgb else 0xFFFF9944.toInt()
        d.emberHeat = 1f
      }
    }

    recountActive()
    listener?.onAircraftDestroyed(
      x = bx,
      y = by,
      xNorm = (bx / width.coerceAtLeast(1f)).coerceIn(0.02f, 0.98f),
      yNorm = (by / height.coerceAtLeast(1f)).coerceIn(0.02f, 0.98f),
      era = era,
      wingspanPx = span,
    )
  }

  /** Smoothly remaps active 3D aircraft and debris across portrait <-> landscape rotations. */
  fun remapForResize(oldW: Float, oldH: Float, newW: Float, newH: Float) {
    if (oldW < 10f || oldH < 10f || newW < 10f || newH < 10f) return
    val sx = newW / oldW
    val sy = newH / oldH
    val shortNew = minOf(newW, newH)
    for (i in 0 until MAX_PLANES) {
      val p = planes[i]
      if (!p.active) continue
      p.x *= sx
      p.y *= sy
      p.heliHoverTargetX *= sx
      p.heliHoverTargetY *= sy
      p.wingspanPx = p.wingspanPx.coerceAtMost(shortNew * 0.21f)
    }
    for (i in 0 until MAX_DEBRIS) {
      val d = debris[i]
      if (!d.active) continue
      d.x *= sx
      d.y *= sy
    }
  }

  /**
   * Publishes softer, multi-craft-normalized ambient looping patrol telemetry + gentle Doppler
   * swoops + spinout sputtering cues to [AircraftAudioEngine].
   */
  fun syncAudio(audioEngine: AircraftAudioEngine, width: Float, height: Float) {
    for (j in 0 until AircraftAudioEngine.MAX_VOICES) {
      audioSlots[j].active = false
      audioSlots[j].proximityGain = 0f
      audioSlots[j].spinoutProgress = 0f
      audioSlots[j].damageRatio = 0f
    }
    if (width < 10f || height < 10f) {
      audioEngine.syncTelemetry(0, audioSlots)
      return
    }

    val liveTotal = activePlaneCount.coerceAtLeast(1)
    // Gentle ambient patrol normalization so multiple persistent craft stay soothing & non-fatiguing
    val crowdNorm = (1.0f / sqrt(liveTotal.toFloat())).coerceIn(0.36f, 1.0f)

    var activeVoices = 0
    for (i in 0 until MAX_PLANES) {
      val p = planes[i]
      if (!p.active || !p.visible) continue

      val xNorm = (p.x / width).coerceIn(0f, 1f)
      val yNorm = (p.y / height).coerceIn(0f, 1f)
      val isJet = p.spec.era == AircraftEra.COLD_WAR_JET || p.spec.era == AircraftEra.MODERN_STEALTH

      val zAlt = ((if (isJet) 0.34f else 0.38f) - p.z * 0.28f).coerceIn(0.18f, 0.55f)
      val dx = 0.50f - xNorm
      val dy = (0.52f - yNorm) * 0.58f
      val dist3D = sqrt(dx * dx + dy * dy + zAlt * zAlt).coerceAtLeast(0.18f)

      val vxNorm = p.vx / width
      val vyNorm = (p.vy / height) * 0.58f
      val speedNorm = hypot(vxNorm, vyNorm).coerceAtLeast(0.001f)
      val cosTheta = ((vxNorm * dx + vyNorm * dy) / (speedNorm * dist3D)).coerceIn(-1f, 1f)

      val eraMach =
        when (p.spec.era) {
          AircraftEra.WWI_BIPLANE -> 0.11f
          AircraftEra.HELICOPTER -> 0.13f
          AircraftEra.WWII_PISTON -> 0.16f
          AircraftEra.COLD_WAR_JET -> 0.22f
          AircraftEra.MODERN_STEALTH -> 0.24f
        }
      val spinProg =
        if (p.damageStage == AircraftDamageStage.SPINOUT) {
          (p.spinoutTimerSec / p.spinoutDurationSec.coerceAtLeast(0.5f)).coerceIn(0f, 1f)
        } else {
          0f
        }
      val dopplerBase = (1.0f / (1.0f - eraMach * cosTheta)).coerceIn(0.76f, 1.28f)
      // Engine pitch drops noticeably into a dying stall whine during spinout!
      val dopplerRatio = (dopplerBase * (1.0f - spinProg * 0.42f)).coerceIn(0.42f, 1.32f)

      // Smooth fade-in on spawn + softer ambient patrol floor (0.36x) swelling gently on close swoops
      val fadeIn = (p.ageSec / 0.55f).coerceIn(0f, 1f)
      val swoopBoost = (0.28f / (dist3D + 0.24f)).coerceIn(0.24f, 0.62f)
      val spinBoost = if (spinProg > 0f) 1.35f else 1.0f
      val ambientGain = (swoopBoost * 0.48f * crowdNorm * fadeIn * spinBoost).coerceIn(0f, 0.55f)

      val azX = (xNorm - 0.50f) * 2.0f
      val azimuthSin = (azX / sqrt(azX * azX + zAlt * zAlt * 1.85f)).coerceIn(-0.94f, 0.94f)
      val elevationNorm = (1.0f - yNorm).coerceIn(0.05f, 0.98f)
      val rearExhaust = (-cosTheta).coerceIn(0f, 1f)
      val brightness = (0.28f / (dist3D + 0.18f)).coerceIn(0.14f, 0.85f)

      val stableSlot = (p.voiceId and 0x7FFFFFFF) % AircraftAudioEngine.MAX_VOICES
      val slot = audioSlots[stableSlot]
      slot.active = true
      slot.era = p.spec.era
      val mesh = Aircraft3DCatalog.meshFor(p.spec.type)
      slot.engineCount = mesh.engines.size
      slot.rotorBladeCount =
        if (mesh.rotors.isEmpty()) 0
        else mesh.rotors.sumOf { it.bladeCount }
      slot.formationSize = 1
      slot.dopplerRatio = dopplerRatio
      slot.proximityGain = ambientGain
      slot.azimuthSin = azimuthSin
      slot.elevationNorm = elevationNorm
      slot.distance3D = dist3D
      slot.brightness = brightness
      slot.rearExhaust = rearExhaust
      slot.voiceId = p.voiceId
      slot.spinoutProgress = spinProg
      slot.damageRatio = (1f - (p.hp / p.maxHp.coerceAtLeast(1f))).coerceIn(0f, 1f)
      activeVoices++
    }

    audioEngine.syncTelemetry(activeVoices, audioSlots)
  }

  fun clear() {
    for (p in planes) {
      p.active = false
      p.visible = false
    }
    for (d in debris) {
      d.active = false
    }
    activePlaneCount = 0
    activeDebrisCount = 0
  }

  private fun emitFromAllEngines(
    plane: ActiveAircraft,
    dt: Float,
    density: Float,
    fw: FireworksEngine,
  ) {
    plane.emitAccSec += dt
    val interval = plane.streamer.emitIntervalSec * 1.25f
    if (plane.emitAccSec < interval) return
    plane.emitAccSec -= interval
    if (plane.emitAccSec > interval) plane.emitAccSec = 0f

    val mesh = Aircraft3DCatalog.meshFor(plane.spec.type)
    val scalePx = plane.wingspanPx * 0.54f * (1f + plane.z * 0.38f)
    exhaustProjector.setOrientation(plane.headingRad, plane.pitchRad, plane.rollRad)
    val st = plane.streamer
    val engines = mesh.engines

    // True 3D rear tailpipe exhaust vector (-forward axis) and lateral right-wing vector
    val backX = -exhaustProjector.m00
    val backY = -exhaustProjector.m10
    val rightX = exhaustProjector.m01
    val rightY = exhaustProjector.m11

    val isJet = plane.spec.era == AircraftEra.COLD_WAR_JET || plane.spec.era == AircraftEra.MODERN_STEALTH
    val exhaustBaseSpeed = (if (isJet) 84f else 48f) * density

    for (eIdx in engines.indices) {
      val mount = engines[eIdx]
      var wx = plane.x
      var wy = plane.y
      exhaustProjector.projectPoint(mount.x, mount.y, mount.z, plane.x, plane.y, scalePx) { px, py, _ ->
        wx = px
        wy = py
      }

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

      val streamerP = fw.acquireParticle()
      if (streamerP != null) {
        val spread = (rng.nextFloat() - 0.5f) * (if (isJet) 20f else 15f) * density
        val spd = exhaustBaseSpeed * (0.42f + rng.nextFloat() * 0.45f)
        val motionMode =
          if (st.style == StreamerStyle.HELICAL_VORTEX) FireworksEngine.MOTION_BEE_SPIRAL
          else FireworksEngine.MOTION_BALLISTIC

        fw.initParticle(
          p = streamerP,
          x = wx,
          y = wy,
          z = plane.z * 40f,
          vx = backX * spd + rightX * spread,
          vy = backY * spd + rightY * spread,
          vz = (rng.nextFloat() - 0.5f) * 14f * density,
          lifetime = st.lifetimeSec * 0.68f * (0.82f + rng.nextFloat() * 0.32f) * mat.lifeBias,
          drag = st.drag * mat.dragBias,
          gravity = st.gravityDp * density,
          radius = st.radiusDp * density * (0.80f + rng.nextFloat() * 0.25f),
          startColor = mat.primaryArgb,
          endColor = endArgb,
          tailColor = mat.tailArgb,
          tertiaryColor = st.tertiaryMaterial.primaryArgb,
          coreHeatFraction = if (isJet) 0.22f else 0.14f,
          strobeFreq = if (st.strobeFreqHz > 0f) st.strobeFreqHz else mat.intrinsicStrobeHz,
          trailSteps = (st.trailSteps - 1).coerceIn(3, FireworksEngine.MAX_TRAIL_POINTS),
          triggerType = FireworksEngine.TRIGGER_NONE,
          motionMode = motionMode,
          oscFreq = if (motionMode == FireworksEngine.MOTION_BEE_SPIRAL) 14f else 0f,
          oscAmp = if (motionMode == FireworksEngine.MOTION_BEE_SPIRAL) 110f else 0f,
          isSubParticle = true,
        )
      }
    }
  }

  /** Emits trailing ember smoke & sputtering flames from damaged or spinning-out aircraft. */
  private fun emitDamagePlume(
    p: ActiveAircraft,
    dt: Float,
    density: Float,
    fw: FireworksEngine,
  ) {
    p.smokeAccSec += dt
    val interval = if (p.damageStage == AircraftDamageStage.SPINOUT) 0.018f else 0.048f
    if (p.smokeAccSec < interval) return
    p.smokeAccSec -= interval
    if (p.smokeAccSec > interval) p.smokeAccSec = 0f

    val isSpin = p.damageStage == AircraftDamageStage.SPINOUT
    val count = if (isSpin) 2 else 1
    for (k in 0 until count) {
      val pt = fw.acquireParticle() ?: break
      val hotFlame = isSpin && (k == 0 || rng.nextFloat() < 0.65f) || rng.nextFloat() < 0.35f
      fw.initParticle(
        p = pt,
        x = p.x + (rng.nextFloat() - 0.5f) * p.wingspanPx * 0.24f,
        y = p.y + (rng.nextFloat() - 0.5f) * p.wingspanPx * 0.24f,
        z = p.z * 30f,
        vx = -p.vx * 0.12f + (rng.nextFloat() - 0.5f) * 32f * density,
        vy = -p.vy * 0.12f - (if (hotFlame) 14f else 26f) * density + (rng.nextFloat() - 0.5f) * 24f * density,
        vz = 0f,
        lifetime = if (hotFlame) 0.26f + rng.nextFloat() * 0.22f else 0.65f + rng.nextFloat() * 0.55f,
        drag = if (hotFlame) 2.2f else 1.4f,
        gravity = (if (hotFlame) 20f else -24f) * density,
        radius = (if (hotFlame) 2.8f else 4.2f) * density,
        startColor = if (hotFlame) 0xFFFFB844.toInt() else 0xFF6B6560.toInt(),
        endColor = if (hotFlame) 0xFFD83310.toInt() else 0xFF282628.toInt(),
        tailColor = if (hotFlame) 0xFFFF6618.toInt() else 0xFF3E3B3C.toInt(),
        tertiaryColor = 0xFF222022.toInt(),
        coreHeatFraction = if (hotFlame) 0.45f else 0.0f,
        strobeFreq = 0f,
        trailSteps = if (hotFlame) 4 else 2,
        triggerType = FireworksEngine.TRIGGER_NONE,
        isSubParticle = true,
      )
    }
  }

  private fun maxHpFor(spec: AircraftSpec): Float =
    when (spec.type) {
      AircraftType.B17_FLYING_FORTRESS,
      AircraftType.B2_SPIRIT,
      AircraftType.CH47_CHINOOK -> 190f
      AircraftType.AH64_APACHE,
      AircraftType.F4_PHANTOM_II,
      AircraftType.F14_TOMCAT,
      AircraftType.SR71_BLACKBIRD -> 145f
      AircraftType.CURTISS_JN4_JENNY,
      AircraftType.THOMAS_MORSE_S4_SCOUT -> 90f
      else -> 118f
    }

  private fun agilityFor(spec: AircraftSpec): Float =
    when (spec.type) {
      AircraftType.F22_RAPTOR,
      AircraftType.F16_FIGHTING_FALCON,
      AircraftType.F35_LIGHTNING_II -> 1.32f
      AircraftType.P51D_MUSTANG,
      AircraftType.F4U_CORSAIR,
      AircraftType.F86_SABRE,
      AircraftType.AH64_APACHE -> 1.15f
      AircraftType.B17_FLYING_FORTRESS,
      AircraftType.B2_SPIRIT,
      AircraftType.CH47_CHINOOK -> 0.68f
      else -> 1.0f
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
          lifetimeSec = 1.45f,
          drag = 1.35f,
          gravityDp = 115f,
          trailSteps = 8,
          radiusDp = 1.9f,
          strobeFreqHz = if (rng.nextFloat() < 0.4f) 14f else 0f,
          emitIntervalSec = 0.025f,
          sparkDensity = 1,
        )
      StreamerStyle.GLITTER_STROBE ->
        StreamerBlueprint(
          style = style,
          primaryMaterial = primary,
          secondaryMaterial = secondary,
          tertiaryMaterial = tertiary,
          lifetimeSec = 1.15f,
          drag = 1.75f,
          gravityDp = 42f,
          trailSteps = 6,
          radiusDp = 2.0f,
          strobeFreqHz = 24f,
          emitIntervalSec = 0.024f,
          sparkDensity = 1,
        )
      StreamerStyle.HELICAL_VORTEX ->
        StreamerBlueprint(
          style = style,
          primaryMaterial = primary,
          secondaryMaterial = secondary,
          tertiaryMaterial = tertiary,
          lifetimeSec = 1.10f,
          drag = 1.45f,
          gravityDp = 32f,
          trailSteps = 7,
          radiusDp = 1.85f,
          strobeFreqHz = 0f,
          emitIntervalSec = 0.024f,
          sparkDensity = 1,
        )
      else ->
        StreamerBlueprint(
          style = style,
          primaryMaterial = primary,
          secondaryMaterial = secondary,
          tertiaryMaterial = tertiary,
          lifetimeSec = 1.05f,
          drag = 1.65f,
          gravityDp = 44f,
          trailSteps = 7,
          radiusDp = 1.95f,
          strobeFreqHz = 0f,
          emitIntervalSec = 0.022f,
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

  private fun acquireDebris(): ActiveDebris {
    for (n in 0 until MAX_DEBRIS) {
      val idx = (debrisCursor + n) % MAX_DEBRIS
      if (!debris[idx].active) {
        debrisCursor = (idx + 1) % MAX_DEBRIS
        return debris[idx]
      }
    }
    val fallback = debris[debrisCursor]
    debrisCursor = (debrisCursor + 1) % MAX_DEBRIS
    return fallback
  }

  private fun recountActive() {
    var live = 0
    for (i in 0 until MAX_PLANES) {
      if (planes[i].active) live++
    }
    activePlaneCount = live
  }
}
