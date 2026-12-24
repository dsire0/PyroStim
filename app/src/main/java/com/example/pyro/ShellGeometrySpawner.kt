package com.example.pyro

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Modular 3D-projected geometry spawner covering all 26+ firework structures and concentric
 * pistils, using decoupled primary, secondary, and tertiary BurnableMaterials from ShellBlueprint.
 */
object ShellGeometrySpawner {
  private const val TWO_PI = (PI * 2.0).toFloat()
  private const val GOLDEN_ANGLE = 2.3999632f

  fun spawnStructure(
    engine: FireworksEngine,
    x: Float,
    y: Float,
    density: Float,
    blueprint: ShellBlueprint,
    isRapidBarrage: Boolean,
  ) {
    val speedPx = blueprint.baseSpeedDp * density * blueprint.scale
    val gravityPx = blueprint.gravityDp * density
    val radiusPx = blueprint.starRadiusDp * density * (0.86f + 0.22f * blueprint.scale)

    when (blueprint.morphology) {
      ShellMorphology.HORSETAIL ->
        spawnHorsetail(engine, x, y, blueprint, speedPx, gravityPx, radiusPx)
      ShellMorphology.PALM ->
        spawnPalm(engine, x, y, blueprint, speedPx, gravityPx, radiusPx)
      ShellMorphology.FISH_SWIMMERS ->
        spawnKineticSwarm(
          engine,
          x,
          y,
          blueprint,
          speedPx,
          gravityPx,
          radiusPx,
          FireworksEngine.MOTION_FISH_DART,
        )
      ShellMorphology.BEES_TOURBILLIONS ->
        spawnKineticSwarm(
          engine,
          x,
          y,
          blueprint,
          speedPx,
          gravityPx,
          radiusPx,
          FireworksEngine.MOTION_BEE_SPIRAL,
        )
      ShellMorphology.FALLING_LEAVES ->
        spawnKineticSwarm(
          engine,
          x,
          y,
          blueprint,
          speedPx,
          gravityPx,
          radiusPx,
          FireworksEngine.MOTION_FALLING_LEAF,
        )
      ShellMorphology.SPINNER_PINWHEEL ->
        spawnSpinnerPinwheel(engine, x, y, blueprint, speedPx, gravityPx, radiusPx)
      ShellMorphology.SATURN_RING ->
        spawnRing(
          engine,
          x,
          y,
          blueprint,
          speedPx,
          gravityPx,
          radiusPx,
          blueprint.tiltXRad,
          blueprint.tiltYRad,
          blueprint.primaryMaterial,
        )
      ShellMorphology.DOUBLE_RING_ATOMIC ->
        spawnAtomicRings(engine, x, y, blueprint, speedPx, gravityPx, radiusPx)
      ShellMorphology.HEART_PATTERN,
      ShellMorphology.STAR_PATTERN,
      ShellMorphology.BOWTIE_FARFALLE,
      ShellMorphology.BUTTERFLY_PATTERN,
      ShellMorphology.SMILEY_PATTERN,
      ShellMorphology.CLOVER_PATTERN ->
        spawnFigurePattern(engine, x, y, blueprint, speedPx, gravityPx, radiusPx)
      ShellMorphology.STUTATA_MULTI_BREAK ->
        spawnMultiBreak(engine, x, y, blueprint, speedPx, gravityPx, radiusPx, isThousand = false)
      ShellMorphology.THOUSAND_CHRYSANTHEMUMS ->
        spawnMultiBreak(engine, x, y, blueprint, speedPx, gravityPx, radiusPx, isThousand = true)
      else ->
        spawnSpherical(engine, x, y, blueprint, speedPx, gravityPx, radiusPx)
    }

    // Spawn 1 or 2 concentric contrasting inner pistils (Warimono layers!)
    if (blueprint.pistilLayers >= 1) {
      spawnInnerPistil(
        engine = engine,
        x = x,
        y = y,
        bp = blueprint,
        material = blueprint.pistilMaterial,
        speedPx = speedPx * 0.48f,
        gravityPx = gravityPx * 0.88f,
        radiusPx = radiusPx * 0.82f,
      )
    }
    if (blueprint.pistilLayers >= 2) {
      spawnInnerPistil(
        engine = engine,
        x = x,
        y = y,
        bp = blueprint,
        material = blueprint.innerPistilMaterial2,
        speedPx = speedPx * 0.25f,
        gravityPx = gravityPx * 0.80f,
        radiusPx = radiusPx * 0.72f,
      )
    }

    // Crisp incandescent center flash sparks right at break core
    val coreCount =
      when {
        blueprint.morphology == ShellMorphology.SALUTE_REPORT -> 26
        isRapidBarrage -> 6
        else -> 12
      }
    for (i in 0 until coreCount) {
      val p = engine.acquireParticle() ?: break
      val angle = engine.rng.nextFloat() * TWO_PI
      val spd = speedPx * (0.14f + engine.rng.nextFloat() * 0.34f)
      engine.initParticle(
        p = p,
        x = x,
        y = y,
        z = 0f,
        vx = cos(angle) * spd,
        vy = sin(angle) * spd,
        vz = (engine.rng.nextFloat() - 0.5f) * spd * 0.5f,
        lifetime = 0.20f + engine.rng.nextFloat() * 0.24f,
        drag = 3.2f,
        gravity = gravityPx * 0.5f,
        radius = (1.3f + engine.rng.nextFloat() * 0.9f) * density,
        startColor = engine.whiteCoreArgb,
        endColor = blueprint.primaryMaterial.tailArgb,
        tailColor = blueprint.primaryMaterial.tailArgb,
        tertiaryColor = blueprint.tertiaryMaterial.primaryArgb,
        coreHeatFraction = 0.50f,
        strobeFreq = 0f,
        trailSteps = 3,
        triggerType = FireworksEngine.TRIGGER_NONE,
        isSubParticle = true,
      )
    }
  }

  private fun spawnSpherical(
    engine: FireworksEngine,
    x: Float,
    y: Float,
    bp: ShellBlueprint,
    speedPx: Float,
    gravityPx: Float,
    radiusPx: Float,
  ) {
    val rng = engine.rng
    val count = bp.starCount
    val isBicolor =
      bp.morphology == ShellMorphology.HALF_AND_HALF_BICOLOR ||
        bp.secondaryEffect == SecondaryEffect.BICOLOR_HEMISPHERE
    val isGhost =
      bp.morphology == ShellMorphology.GHOST_SHELL ||
        bp.secondaryEffect == SecondaryEffect.GHOST_WAVE_DELAY
    val isTimeRain = bp.morphology == ShellMorphology.TIME_RAIN

    // Random 3D plane normal for Bicolor Split or Ghost Wave sweep direction
    val planeAngle = rng.nextFloat() * TWO_PI
    val planeNx = cos(planeAngle)
    val planeNy = sin(planeAngle)

    val triggerBase = resolveParticleTrigger(bp)

    for (i in 0 until count) {
      val p = engine.acquireParticle() ?: break
      val u = ((i + 0.5f) / count) * 2f - 1f
      val jitterU = (u + (rng.nextFloat() - 0.5f) * (2.2f / count)).coerceIn(-1f, 1f)
      val phi = acos(jitterU)
      val theta = i * GOLDEN_ANGLE + (rng.nextFloat() - 0.5f) * 0.30f

      val sinPhi = sin(phi)
      val dx = sinPhi * cos(theta)
      val dy = sinPhi * sin(theta)
      val dz = cos(phi)

      val speedVar =
        when (bp.morphology) {
          ShellMorphology.WILLOW,
          ShellMorphology.KAMURO -> 0.70f + rng.nextFloat() * 0.44f
          ShellMorphology.SPIDER -> 0.88f + rng.nextFloat() * 0.24f
          ShellMorphology.SALUTE_REPORT -> 0.55f + rng.nextFloat() * 0.70f
          else -> 0.82f + rng.nextFloat() * 0.30f
        }
      val spd = speedPx * speedVar

      val mat =
        when {
          bp.isMultiSalt -> ShellForge.randomMaterial(rng)
          isBicolor -> {
            val side = dx * planeNx + dy * planeNy
            if (side >= 0f) bp.primaryMaterial else bp.secondaryMaterial
          }
          else -> bp.primaryMaterial
        }

      val endArgb =
        if (bp.secondaryEffect == SecondaryEffect.COLOR_TIP_SHIFT && !isBicolor && !bp.isMultiSalt) {
          bp.secondaryMaterial.primaryArgb
        } else {
          mat.secondaryArgb
        }

      val delaySec =
        when {
          isTimeRain -> 0.14f + rng.nextFloat() * 0.52f
          isGhost -> {
            val sweepPos = ((dx * planeNx + dy * planeNy) * 0.5f + 0.5f).coerceIn(0f, 1f)
            0.12f + sweepPos * bp.ghostSweepSec
          }
          else -> 0f
        }

      val starTrigger = thinTriggerForStar(triggerBase, rng)
      val life = bp.minLifeSec + rng.nextFloat() * (bp.maxLifeSec - bp.minLifeSec)

      engine.initParticle(
        p = p,
        x = x,
        y = y,
        z = 0f,
        vx = dx * spd,
        vy = dy * spd,
        vz = dz * spd,
        lifetime = life,
        drag = bp.drag * (0.92f + rng.nextFloat() * 0.16f),
        gravity = gravityPx,
        radius = radiusPx * (0.85f + rng.nextFloat() * 0.30f),
        startColor = mat.primaryArgb,
        endColor = endArgb,
        tailColor = mat.tailArgb,
        tertiaryColor = bp.tertiaryMaterial.primaryArgb,
        coreHeatFraction = if (bp.morphology == ShellMorphology.WILLOW) 0.14f else 0.22f,
        strobeFreq =
          if (bp.strobeFreqHz > 0f) bp.strobeFreqHz * (0.8f + rng.nextFloat() * 0.4f) else 0f,
        trailSteps = bp.trailSteps,
        triggerType = starTrigger,
        triggerRatio = bp.tertiaryTriggerRatio,
        shedChance = (mat.shedEmberChance + 0.28f).coerceIn(0.25f, 0.72f),
        igniteDelaySec = delaySec,
      )
    }
  }

  /** Horsetail (Waterfall): tight low-expansion burst whose heavy glowing tails plunge straight down. */
  private fun spawnHorsetail(
    engine: FireworksEngine,
    x: Float,
    y: Float,
    bp: ShellBlueprint,
    speedPx: Float,
    gravityPx: Float,
    radiusPx: Float,
  ) {
    val rng = engine.rng
    val mat = bp.primaryMaterial
    val count = bp.starCount

    for (i in 0 until count) {
      val p = engine.acquireParticle() ?: break
      val angle = rng.nextFloat() * TWO_PI
      val radial = speedPx * (0.25f + rng.nextFloat() * 0.95f)
      val life = bp.minLifeSec + rng.nextFloat() * (bp.maxLifeSec - bp.minLifeSec)

      engine.initParticle(
        p = p,
        x = x + (rng.nextFloat() - 0.5f) * 8f,
        y = y,
        z = 0f,
        vx = cos(angle) * radial,
        vy = sin(angle) * radial * 0.65f + speedPx * 0.22f,
        vz = (rng.nextFloat() - 0.5f) * radial * 0.6f,
        lifetime = life,
        drag = bp.drag * (0.90f + rng.nextFloat() * 0.20f),
        gravity = gravityPx * (0.92f + rng.nextFloat() * 0.20f),
        radius = radiusPx * (0.85f + rng.nextFloat() * 0.30f),
        startColor = mat.primaryArgb,
        endColor =
          if (bp.secondaryEffect == SecondaryEffect.COLOR_TIP_SHIFT) bp.secondaryMaterial.primaryArgb
          else mat.secondaryArgb,
        tailColor = mat.tailArgb,
        tertiaryColor = bp.tertiaryMaterial.primaryArgb,
        coreHeatFraction = 0.14f,
        strobeFreq = bp.strobeFreqHz,
        trailSteps = FireworksEngine.MAX_TRAIL_POINTS,
        triggerType = FireworksEngine.TRIGGER_SHED_EMBERS,
        shedChance = (mat.shedEmberChance + 0.32f).coerceIn(0.30f, 0.75f),
      )
    }
  }

  /**
   * Palm: wide procedural frond knob from 6 up to 64 bold arching comets, burning ANY of the 11
   * elements/salts with optional multi-salt, tip-shift, ember-shedding, or crackle tips.
   */
  private fun spawnPalm(
    engine: FireworksEngine,
    x: Float,
    y: Float,
    bp: ShellBlueprint,
    speedPx: Float,
    gravityPx: Float,
    radiusPx: Float,
  ) {
    val rng = engine.rng
    val count = bp.starCount // 6..64 randomized arching comets!
    val triggerBase = resolveParticleTrigger(bp)
    val liftBias = bp.kineticStrength // randomized upward palm frond lift

    for (i in 0 until count) {
      val p = engine.acquireParticle() ?: break
      // Distribute in 3D dome with graceful arching frond angles
      val u = ((i + 0.5f) / count) * 2f - 1f
      val phi = acos(u.coerceIn(-1f, 1f))
      val theta = i * GOLDEN_ANGLE + (rng.nextFloat() - 0.5f) * 0.22f
      val sinPhi = sin(phi)

      val dx = sinPhi * cos(theta)
      val dy = sinPhi * sin(theta) - liftBias
      val dz = cos(phi) * 0.75f
      val spd = speedPx * (0.82f + rng.nextFloat() * 0.34f)

      val mat = if (bp.isMultiSalt) ShellForge.randomMaterial(rng) else bp.primaryMaterial
      val endArgb =
        if (bp.secondaryEffect == SecondaryEffect.COLOR_TIP_SHIFT && !bp.isMultiSalt) {
          bp.secondaryMaterial.primaryArgb
        } else {
          mat.secondaryArgb
        }
      val life = bp.minLifeSec + rng.nextFloat() * (bp.maxLifeSec - bp.minLifeSec)

      engine.initParticle(
        p = p,
        x = x,
        y = y,
        z = 0f,
        vx = dx * spd,
        vy = dy * spd,
        vz = dz * spd,
        lifetime = life,
        drag = bp.drag * (0.94f + rng.nextFloat() * 0.14f),
        gravity = gravityPx,
        radius = radiusPx * (0.82f + rng.nextFloat() * 0.34f),
        startColor = mat.primaryArgb,
        endColor = endArgb,
        tailColor = mat.tailArgb,
        tertiaryColor = bp.tertiaryMaterial.primaryArgb,
        coreHeatFraction = 0.20f,
        strobeFreq = bp.strobeFreqHz,
        trailSteps = FireworksEngine.MAX_TRAIL_POINTS,
        triggerType = thinTriggerForStar(triggerBase, rng),
        triggerRatio = bp.tertiaryTriggerRatio,
        shedChance = (mat.shedEmberChance + 0.34f).coerceIn(0.32f, 0.78f),
      )
    }
  }

  /** Kinetic swarm structures: Fish/Swimmers, Bees/Tourbillions, and Falling Leaves. */
  private fun spawnKineticSwarm(
    engine: FireworksEngine,
    x: Float,
    y: Float,
    bp: ShellBlueprint,
    speedPx: Float,
    gravityPx: Float,
    radiusPx: Float,
    motionMode: Int,
  ) {
    val rng = engine.rng
    val count = bp.starCount
    val triggerBase = resolveParticleTrigger(bp)

    for (i in 0 until count) {
      val p = engine.acquireParticle() ?: break
      val angle = (i.toFloat() / count) * TWO_PI + (rng.nextFloat() - 0.5f) * 0.45f
      val spd = speedPx * (0.55f + rng.nextFloat() * 0.65f)
      val mat = if (bp.isMultiSalt) ShellForge.randomMaterial(rng) else bp.primaryMaterial

      val oscFreq =
        when (motionMode) {
          FireworksEngine.MOTION_FISH_DART -> 7.5f + rng.nextFloat() * 8.5f
          FireworksEngine.MOTION_BEE_SPIRAL -> 16f + rng.nextFloat() * 14f
          else -> 2.8f + rng.nextFloat() * 3.0f // Falling leaves gentle flutter
        }
      val oscAmp = bp.kineticStrength * (0.72f + rng.nextFloat() * 0.58f)
      val life = bp.minLifeSec + rng.nextFloat() * (bp.maxLifeSec - bp.minLifeSec)

      engine.initParticle(
        p = p,
        x = x,
        y = y,
        z = 0f,
        vx = cos(angle) * spd,
        vy = sin(angle) * spd,
        vz = (rng.nextFloat() - 0.5f) * spd * 0.5f,
        lifetime = life,
        drag = bp.drag,
        gravity = gravityPx,
        radius = radiusPx * (0.85f + rng.nextFloat() * 0.30f),
        startColor = mat.primaryArgb,
        endColor =
          if (bp.secondaryEffect == SecondaryEffect.COLOR_TIP_SHIFT) bp.secondaryMaterial.primaryArgb
          else mat.secondaryArgb,
        tailColor = mat.tailArgb,
        tertiaryColor = bp.tertiaryMaterial.primaryArgb,
        coreHeatFraction = 0.20f,
        strobeFreq = bp.strobeFreqHz,
        trailSteps = bp.trailSteps,
        triggerType = thinTriggerForStar(triggerBase, rng),
        triggerRatio = bp.tertiaryTriggerRatio,
        motionMode = motionMode,
        oscFreq = oscFreq,
        oscAmp = oscAmp,
      )
    }
  }

  /** Spinner / Pinwheel: rotating spiral arms radiating outward with tangential curl. */
  private fun spawnSpinnerPinwheel(
    engine: FireworksEngine,
    x: Float,
    y: Float,
    bp: ShellBlueprint,
    speedPx: Float,
    gravityPx: Float,
    radiusPx: Float,
  ) {
    val rng = engine.rng
    val arms = bp.ringCount.coerceIn(3, 7)
    val count = bp.starCount
    val spinRate = bp.kineticStrength // signed rad/s rotational curl

    for (i in 0 until count) {
      val p = engine.acquireParticle() ?: break
      val armIndex = i % arms
      val alongArm = (i / arms).toFloat() / (count / arms).coerceAtLeast(1).toFloat()
      val baseAngle = bp.tiltZRad + (armIndex.toFloat() / arms) * TWO_PI + alongArm * 0.55f
      val spd = speedPx * (0.38f + alongArm * 0.78f)
      val mat = if (armIndex % 2 == 0) bp.primaryMaterial else bp.secondaryMaterial
      val life = bp.minLifeSec + rng.nextFloat() * (bp.maxLifeSec - bp.minLifeSec)

      engine.initParticle(
        p = p,
        x = x,
        y = y,
        z = 0f,
        vx = cos(baseAngle) * spd,
        vy = sin(baseAngle) * spd,
        vz = (rng.nextFloat() - 0.5f) * spd * 0.25f,
        lifetime = life,
        drag = bp.drag,
        gravity = gravityPx,
        radius = radiusPx,
        startColor = mat.primaryArgb,
        endColor = mat.secondaryArgb,
        tailColor = mat.tailArgb,
        tertiaryColor = bp.tertiaryMaterial.primaryArgb,
        coreHeatFraction = 0.22f,
        strobeFreq = bp.strobeFreqHz,
        trailSteps = bp.trailSteps,
        triggerType = thinTriggerForStar(resolveParticleTrigger(bp), rng),
        triggerRatio = bp.tertiaryTriggerRatio,
        motionMode = FireworksEngine.MOTION_SPINNER_SWIRL,
        oscAmp = spinRate,
      )
    }
  }

  private fun spawnAtomicRings(
    engine: FireworksEngine,
    x: Float,
    y: Float,
    bp: ShellBlueprint,
    speedPx: Float,
    gravityPx: Float,
    radiusPx: Float,
  ) {
    val rings = bp.ringCount.coerceIn(2, 3)
    val materials = arrayOf(bp.primaryMaterial, bp.secondaryMaterial, bp.tertiaryMaterial)
    for (r in 0 until rings) {
      val angleOffset = (r.toFloat() / rings) * PI.toFloat()
      spawnRing(
        engine = engine,
        x = x,
        y = y,
        bp = bp,
        speedPx = speedPx,
        gravityPx = gravityPx,
        radiusPx = radiusPx,
        tiltX = bp.tiltXRad + 0.55f,
        tiltY = bp.tiltYRad + angleOffset,
        material = materials[r % materials.size],
      )
    }
  }

  private fun spawnRing(
    engine: FireworksEngine,
    x: Float,
    y: Float,
    bp: ShellBlueprint,
    speedPx: Float,
    gravityPx: Float,
    radiusPx: Float,
    tiltX: Float,
    tiltY: Float,
    material: BurnableMaterial,
  ) {
    val rng = engine.rng
    val count = bp.starCount
    val cosX = cos(tiltX)
    val sinX = sin(tiltX)
    val cosY = cos(tiltY)
    val sinY = sin(tiltY)

    for (i in 0 until count) {
      val p = engine.acquireParticle() ?: break
      val angle = (i.toFloat() / count) * TWO_PI + (rng.nextFloat() - 0.5f) * 0.05f
      val spd = speedPx * (0.94f + rng.nextFloat() * 0.12f)

      val rx = cos(angle)
      val ry = (rng.nextFloat() - 0.5f) * 0.06f
      val rz = sin(angle)

      val y1 = ry * cosX - rz * sinX
      val z1 = ry * sinX + rz * cosX
      val x2 = rx * cosY + z1 * sinY
      val z2 = -rx * sinY + z1 * cosY

      val life = bp.minLifeSec + rng.nextFloat() * (bp.maxLifeSec - bp.minLifeSec)

      engine.initParticle(
        p = p,
        x = x,
        y = y,
        z = 0f,
        vx = x2 * spd,
        vy = y1 * spd,
        vz = z2 * spd,
        lifetime = life,
        drag = bp.drag,
        gravity = gravityPx,
        radius = radiusPx,
        startColor = material.primaryArgb,
        endColor = bp.secondaryMaterial.primaryArgb,
        tailColor = material.tailArgb,
        tertiaryColor = bp.tertiaryMaterial.primaryArgb,
        coreHeatFraction = 0.24f,
        strobeFreq = bp.strobeFreqHz,
        trailSteps = bp.trailSteps,
        triggerType = thinTriggerForStar(resolveParticleTrigger(bp), rng),
        triggerRatio = bp.tertiaryTriggerRatio,
      )
    }
  }

  /**
   * 3D-tilted planar Pattern / Figure Shells: Heart, 5-Point Star, Bowtie (Farfalle), Butterfly,
   * Smiley Face, and 4-Leaf Clover.
   */
  private fun spawnFigurePattern(
    engine: FireworksEngine,
    x: Float,
    y: Float,
    bp: ShellBlueprint,
    speedPx: Float,
    gravityPx: Float,
    radiusPx: Float,
  ) {
    val rng = engine.rng
    val count = bp.starCount
    val cosX = cos(bp.tiltXRad)
    val sinX = sin(bp.tiltXRad)
    val cosY = cos(bp.tiltYRad)
    val sinY = sin(bp.tiltYRad)
    val cosZ = cos(bp.tiltZRad)
    val sinZ = sin(bp.tiltZRad)

    for (i in 0 until count) {
      val p = engine.acquireParticle() ?: break
      val frac = i.toFloat() / count.toFloat()
      val t = frac * TWO_PI

      var px = 0f
      var py = 0f
      var mat = bp.primaryMaterial

      when (bp.morphology) {
        ShellMorphology.HEART_PATTERN -> {
          val s = sin(t)
          px = (16f * s * s * s) / 17f
          py = -(13f * cos(t) - 5f * cos(2f * t) - 2f * cos(3f * t) - cos(4f * t)) / 17f
        }
        ShellMorphology.STAR_PATTERN -> {
          val edges = 10
          val edgePos = frac * edges
          val edgeIdx = edgePos.toInt().coerceIn(0, edges - 1)
          val localT = edgePos - edgeIdx
          val a0 = -PI.toFloat() * 0.5f + edgeIdx * (TWO_PI / edges)
          val a1 = -PI.toFloat() * 0.5f + ((edgeIdx + 1) % edges) * (TWO_PI / edges)
          val r0 = if (edgeIdx % 2 == 0) 1.0f else 0.42f
          val r1 = if ((edgeIdx + 1) % 2 == 0) 1.0f else 0.42f
          px = cos(a0) * r0 * (1f - localT) + cos(a1) * r1 * localT
          py = sin(a0) * r0 * (1f - localT) + sin(a1) * r1 * localT
        }
        ShellMorphology.BOWTIE_FARFALLE -> {
          px = cos(t)
          py = sin(t) * cos(t) * 1.35f
          if (abs(px) < 0.24f) mat = bp.secondaryMaterial
        }
        ShellMorphology.BUTTERFLY_PATTERN -> {
          val s = sin(t / 12f)
          val r = (exp(cos(t)) - 2f * cos(4f * t) - s.pow(5)) * 0.29f
          px = sin(t) * r
          py = -cos(t) * r
          if (abs(px) < 0.20f) mat = bp.secondaryMaterial
        }
        ShellMorphology.SMILEY_PATTERN -> {
          when {
            frac < 0.62f -> {
              val ringT = (frac / 0.62f) * TWO_PI
              px = cos(ringT)
              py = sin(ringT)
            }
            frac < 0.72f -> {
              // Left eye
              val eyeT = ((frac - 0.62f) / 0.10f) * TWO_PI
              px = -0.34f + cos(eyeT) * 0.09f
              py = -0.26f + sin(eyeT) * 0.09f
              mat = bp.secondaryMaterial
            }
            frac < 0.82f -> {
              // Right eye
              val eyeT = ((frac - 0.72f) / 0.10f) * TWO_PI
              px = 0.34f + cos(eyeT) * 0.09f
              py = -0.26f + sin(eyeT) * 0.09f
              mat = bp.secondaryMaterial
            }
            else -> {
              // Smile arc
              val smileFrac = (frac - 0.82f) / 0.18f
              val smileA = 0.45f + smileFrac * (PI.toFloat() - 0.90f)
              px = cos(smileA) * 0.56f
              py = sin(smileA) * 0.54f
              mat = bp.secondaryMaterial
            }
          }
        }
        else -> {
          // 4-Leaf Clover
          val r = 0.20f + 0.82f * abs(sin(2f * t))
          px = cos(t) * r
          py = sin(t) * r
        }
      }

      // Apply Z -> X -> Y 3D rotation for realistic aerial orientation
      val rx = px * cosZ - py * sinZ
      val ry = px * sinZ + py * cosZ
      val y1 = ry * cosX
      val z1 = ry * sinX
      val x2 = rx * cosY + z1 * sinY
      val z2 = -rx * sinY + z1 * cosY

      val spd = speedPx * (0.95f + rng.nextFloat() * 0.10f)
      val life = bp.minLifeSec + rng.nextFloat() * (bp.maxLifeSec - bp.minLifeSec)

      engine.initParticle(
        p = p,
        x = x,
        y = y,
        z = 0f,
        vx = x2 * spd,
        vy = y1 * spd,
        vz = z2 * spd,
        lifetime = life,
        drag = bp.drag,
        gravity = gravityPx,
        radius = radiusPx,
        startColor = mat.primaryArgb,
        endColor =
          if (bp.secondaryEffect == SecondaryEffect.COLOR_TIP_SHIFT) bp.secondaryMaterial.primaryArgb
          else mat.secondaryArgb,
        tailColor = mat.tailArgb,
        tertiaryColor = bp.tertiaryMaterial.primaryArgb,
        coreHeatFraction = 0.24f,
        strobeFreq = bp.strobeFreqHz,
        trailSteps = bp.trailSteps,
        triggerType = thinTriggerForStar(resolveParticleTrigger(bp), rng),
        triggerRatio = bp.tertiaryTriggerRatio,
      )
    }
  }

  /**
   * Stutata Multi-Break & Thousand Chrysanthemums (Senrin): scatters glowing dispersal sparks plus
   * delayed sub-shell inserts that travel outward and erupt sequentially across the sky.
   */
  private fun spawnMultiBreak(
    engine: FireworksEngine,
    x: Float,
    y: Float,
    bp: ShellBlueprint,
    speedPx: Float,
    gravityPx: Float,
    radiusPx: Float,
    isThousand: Boolean,
  ) {
    val rng = engine.rng
    val insertTotal = bp.insertCount.coerceIn(3, 20)

    // Initial light dispersal halo
    val haloStars = if (isThousand) 18 else bp.starCount
    for (i in 0 until haloStars) {
      val p = engine.acquireParticle() ?: break
      val angle = (i.toFloat() / haloStars) * TWO_PI + rng.nextFloat() * 0.25f
      val spd = speedPx * (0.45f + rng.nextFloat() * 0.55f)
      engine.initParticle(
        p = p,
        x = x,
        y = y,
        z = 0f,
        vx = cos(angle) * spd,
        vy = sin(angle) * spd,
        vz = (rng.nextFloat() - 0.5f) * spd * 0.4f,
        lifetime = 0.45f + rng.nextFloat() * 0.45f,
        drag = 1.9f,
        gravity = gravityPx * 0.8f,
        radius = radiusPx * 0.85f,
        startColor = bp.primaryMaterial.primaryArgb,
        endColor = bp.primaryMaterial.tailArgb,
        tailColor = bp.primaryMaterial.tailArgb,
        tertiaryColor = bp.tertiaryMaterial.primaryArgb,
        coreHeatFraction = 0.30f,
        strobeFreq = 18f,
        trailSteps = 4,
        triggerType = FireworksEngine.TRIGGER_NONE,
        isSubParticle = true,
      )
    }

    // Queue delayed sub-shell inserts that burst across the sky
    for (k in 0 until insertTotal) {
      val ins = engine.acquireInsert()
      val angle = (k.toFloat() / insertTotal) * TWO_PI + (rng.nextFloat() - 0.5f) * 0.45f
      val distSpeed = speedPx * (if (isThousand) 0.55f + rng.nextFloat() * 0.85f else 0.65f + rng.nextFloat() * 0.55f)

      ins.active = true
      ins.x = x
      ins.y = y
      ins.vx = cos(angle) * distSpeed
      ins.vy = sin(angle) * distSpeed - speedPx * 0.12f
      ins.age = 0f
      ins.detonateAtSec =
        if (isThousand) {
          0.26f + rng.nextFloat() * 0.28f // Nearly synchronized shimmering sky bloom!
        } else {
          0.24f + k * 0.085f + rng.nextFloat() * 0.09f // Rolling sequential Stutata cascade!
        }
      ins.gravity = gravityPx * 0.9f
      ins.drag = 1.35f
      ins.starCount = if (isThousand) bp.starCount else rng.nextInt(26, 44)
      ins.speedPx = speedPx * (if (isThousand) 0.36f else 0.54f)
      ins.radiusPx = radiusPx * (if (isThousand) 0.82f else 0.96f)
      ins.primaryMaterial = if (bp.isMultiSalt) ShellForge.randomMaterial(rng) else bp.primaryMaterial
      ins.secondaryMaterial = ShellForge.randomMaterial(rng, exclude = ins.primaryMaterial)
      ins.isCrackleInsert = !isThousand && rng.nextFloat() < 0.45f
      ins.trailSteps = if (isThousand) 5 else 6
    }
  }

  private fun spawnInnerPistil(
    engine: FireworksEngine,
    x: Float,
    y: Float,
    bp: ShellBlueprint,
    material: BurnableMaterial,
    speedPx: Float,
    gravityPx: Float,
    radiusPx: Float,
  ) {
    val rng = engine.rng
    val pistilCount = (bp.starCount * 0.38f).toInt().coerceIn(18, 46)

    for (i in 0 until pistilCount) {
      val p = engine.acquireParticle() ?: break
      val u = ((i + 0.5f) / pistilCount) * 2f - 1f
      val phi = acos(u.coerceIn(-1f, 1f))
      val theta = i * GOLDEN_ANGLE + rng.nextFloat() * 0.25f
      val sinPhi = sin(phi)
      val spd = speedPx * (0.86f + rng.nextFloat() * 0.24f)

      engine.initParticle(
        p = p,
        x = x,
        y = y,
        z = 0f,
        vx = sinPhi * cos(theta) * spd,
        vy = sinPhi * sin(theta) * spd,
        vz = cos(phi) * spd,
        lifetime = bp.minLifeSec * (0.70f + rng.nextFloat() * 0.28f),
        drag = bp.drag * 1.12f,
        gravity = gravityPx,
        radius = radiusPx,
        startColor = material.primaryArgb,
        endColor = material.secondaryArgb,
        tailColor = material.tailArgb,
        tertiaryColor = bp.tertiaryMaterial.primaryArgb,
        coreHeatFraction = 0.28f,
        strobeFreq = material.intrinsicStrobeHz,
        trailSteps = (4 + material.trailBoost).coerceAtMost(8),
        triggerType = FireworksEngine.TRIGGER_NONE,
      )
    }
  }

  private fun resolveParticleTrigger(bp: ShellBlueprint): Int {
    if (bp.secondaryEffect == SecondaryEffect.CROSSETTE_SPLIT) {
      return FireworksEngine.TRIGGER_CROSSETTE
    }
    return when (bp.tertiaryEffect) {
      TertiaryEffect.DRAGON_EGG_CRACKLE -> FireworksEngine.TRIGGER_CRACKLE
      TertiaryEffect.TIME_RAIN_DROPS -> FireworksEngine.TRIGGER_TIME_RAIN
      TertiaryEffect.EMBER_SHEDDING -> FireworksEngine.TRIGGER_SHED_EMBERS
      TertiaryEffect.MICRO_POP_FINALE -> FireworksEngine.TRIGGER_MICRO_POP
      TertiaryEffect.NONE -> FireworksEngine.TRIGGER_NONE
    }
  }

  private fun thinTriggerForStar(triggerBase: Int, rng: Random): Int =
    when (triggerBase) {
      FireworksEngine.TRIGGER_CRACKLE ->
        if (rng.nextFloat() < 0.45f) triggerBase else FireworksEngine.TRIGGER_NONE
      FireworksEngine.TRIGGER_TIME_RAIN ->
        if (rng.nextFloat() < 0.40f) triggerBase else FireworksEngine.TRIGGER_NONE
      FireworksEngine.TRIGGER_MICRO_POP ->
        if (rng.nextFloat() < 0.22f) triggerBase else FireworksEngine.TRIGGER_NONE
      else -> triggerBase
    }
}
