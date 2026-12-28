package com.example.pyro

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Reusable per-frame reaction telemetry reported by [PixelAlchemyEngine] so audio and haptics
 * respond organically in stereo to live fires, steam hisses, acid fizz, splashes, and gunpowder
 * chain-reaction cook-offs happening anywhere in the simulated pixel world.
 */
class AlchemyReactionTelemetry {
  var chainPopCount: Int = 0
  var chainPopXSum: Float = 0f
  var steamHissCount: Int = 0
  var steamHissXSum: Float = 0f
  var acidFizzCount: Int = 0
  var acidFizzXSum: Float = 0f
  var fireCrackleCount: Int = 0
  var fireCrackleXSum: Float = 0f
  var splashCount: Int = 0
  var splashXSum: Float = 0f
  var airframeHitCount: Int = 0
  var airframeHitXSum: Float = 0f

  fun reset() {
    chainPopCount = 0
    chainPopXSum = 0f
    steamHissCount = 0
    steamHissXSum = 0f
    acidFizzCount = 0
    acidFizzXSum = 0f
    fireCrackleCount = 0
    fireCrackleXSum = 0f
    splashCount = 0
    splashXSum = 0f
    airframeHitCount = 0
    airframeHitXSum = 0f
  }
}

/**
 * Noita-inspired "Falling Everything" cellular automata physics and chemistry engine for Pyro's
 * 4th presentation mode ([PresentationMode.PIXEL_ALCHEMY]).
 *
 * Simulates ~18,000–22,000 individual physical pixels in zero-allocation primitive arrays:
 * - Granular powders (Gunpowder, Ash) settling into 45° slopes
 * - Density-stratified liquids (Lava > Acid > Water > Oil > Alcohol) that flow, splash, and float
 * - Buoyant gases (Smoke, Steam, Flammable Gas) that billow, condense, ignite, or vent out the sky
 * - Solid volcanic Basalt Crust formed when lava meets water, destructible by acid and explosions
 * - Coarse 2D velocity/pressure field coupling blast shockwaves, helicopter downwash, and jet wakes
 * - Unconstrained procedural firework payloads with pyrotechnic coherence guardrails
 */
class PixelAlchemyEngine {
  companion object {
    // Material IDs
    const val MAT_EMPTY: Byte = 0
    const val MAT_FIRE: Byte = 1
    const val MAT_BLUE_FIRE: Byte = 2
    const val MAT_SPARK: Byte = 3
    const val MAT_SMOKE: Byte = 4
    const val MAT_STEAM: Byte = 5
    const val MAT_FLAMMABLE_GAS: Byte = 6
    const val MAT_WATER: Byte = 7
    const val MAT_OIL: Byte = 8
    const val MAT_ALCOHOL: Byte = 9
    const val MAT_ACID: Byte = 10
    const val MAT_LAVA: Byte = 11
    const val MAT_GUNPOWDER: Byte = 12
    const val MAT_ASH: Byte = 13
    const val MAT_CRUST: Byte = 14

    private const val CELL_DP = 4.2f
    private const val MAX_CELLS = 22_000
    private const val FIELD_DIV = 4 // Coarse velocity field stride (1/4 grid resolution)
    private const val TWO_PI = (PI * 2.0).toFloat()
    const val VOID_SWEEP_DURATION_SEC = 0.88f

    // Valid reactive materials eligible for unconstrained procedural firework rides
    private val PAYLOAD_POOL =
      byteArrayOf(
        MAT_GUNPOWDER,
        MAT_OIL,
        MAT_ALCOHOL,
        MAT_FLAMMABLE_GAS,
        MAT_ACID,
        MAT_LAVA,
        MAT_WATER,
        MAT_STEAM,
        MAT_SMOKE,
      )

    private val WAND_ELEMENTS =
      byteArrayOf(
        MAT_SPARK,
        MAT_FIRE,
        MAT_GUNPOWDER,
        MAT_OIL,
        MAT_ALCOHOL,
        MAT_FLAMMABLE_GAS,
        MAT_WATER,
        MAT_ACID,
        MAT_LAVA,
      )

    /** Fluid density for stratification: heavier liquids sink cleanly beneath lighter ones. */
    fun liquidDensity(mat: Byte): Int =
      when (mat) {
        MAT_ALCOHOL -> 1
        MAT_OIL -> 2
        MAT_WATER -> 3
        MAT_ACID -> 4
        MAT_LAVA -> 5
        else -> 0
      }

    fun isLiquid(mat: Byte): Boolean = mat in MAT_WATER..MAT_LAVA
    fun isPowder(mat: Byte): Boolean = mat == MAT_GUNPOWDER || mat == MAT_ASH
    fun isGas(mat: Byte): Boolean = mat in MAT_SMOKE..MAT_FLAMMABLE_GAS
    fun isFireLike(mat: Byte): Boolean = mat == MAT_FIRE || mat == MAT_BLUE_FIRE || mat == MAT_SPARK
    fun isFlammable(mat: Byte): Boolean =
      mat == MAT_GUNPOWDER || mat == MAT_OIL || mat == MAT_ALCOHOL || mat == MAT_FLAMMABLE_GAS
  }

  var gridW: Int = 0
    private set
  var gridH: Int = 0
    private set
  var cellPx: Float = 12f
    private set

  var material: ByteArray = ByteArray(0)
    private set
  var life: ByteArray = ByteArray(0) // 0..127 remaining lifetime or burn timer
    private set
  var tint: ByteArray = ByteArray(0) // 0..127 color jitter / salt palette index
    private set
  private var stamp: ByteArray = ByteArray(0)
  private var currentStamp: Byte = 1

  // Coarse 2D aerodynamic / blast velocity field
  private var fieldW: Int = 0
  private var fieldH: Int = 0
  private var vxField: FloatArray = FloatArray(0)
  private var vyField: FloatArray = FloatArray(0)

  // Live active cell counter & Void Sweep black-hole state
  var nonEmptyCount: Int = 0
    private set
  var voidSweepActive: Boolean = false
    private set
  var voidSweepProgress: Float = 0f
    private set
  var voidCenterXNorm: Float = 0.5f
    private set
  var voidCenterYNorm: Float = 0.5f
    private set
  private var voidSweepElapsed: Float = 0f

  val telemetry = AlchemyReactionTelemetry()

  private var stepTick: Int = 0
  private var rngState: Int = (System.nanoTime() xor 0x5DEECE66DL).toInt().let { if (it == 0) 1337 else it }
  private val rng = Random(System.nanoTime())
  private val exhaustProjector = Aircraft3DProjector()

  // Per-aircraft random emergent payload tracking (keyed by voiceId % 32)
  private val craftPayloadVoiceId = IntArray(32)
  private val craftPayloadMat = ByteArray(32)
  private val craftPayloadAcc = FloatArray(32)

  // Drag wand state: freely picks a fresh reactive element for each new drag stroke
  private var wandMaterial: Byte = MAT_SPARK
  private var wandStrokeCounter: Int = 0

  /** Fast xorshift32 PRNG for tight cellular automata inner loops (zero boxing/allocations). */
  private fun fastRand(): Int {
    var x = rngState
    x = x xor (x shl 13)
    x = x xor (x ushr 17)
    x = x xor (x shl 5)
    rngState = x
    return x and 0x7FFFFFFF
  }

  private fun fastChance(percent: Int): Boolean = (fastRand() % 100) < percent

  /** Ensures grid dimensions match the current viewport; remaps settled matter cleanly on rotation. */
  fun ensureGrid(widthPx: Float, heightPx: Float, density: Float) {
    if (widthPx < 16f || heightPx < 16f) return
    val baseCell = (CELL_DP * density.coerceAtLeast(1f)).coerceAtLeast(4f)
    var targetW = (widthPx / baseCell).roundToInt().coerceAtLeast(32)
    var targetH = (heightPx / baseCell).roundToInt().coerceAtLeast(32)

    // Keep total cell count bounded to <= MAX_CELLS for guaranteed locked 60fps simulation
    val total = targetW * targetH
    if (total > MAX_CELLS) {
      val scale = kotlin.math.sqrt(MAX_CELLS.toDouble() / total.toDouble()).toFloat()
      targetW = (targetW * scale).roundToInt().coerceAtLeast(32)
      targetH = (targetH * scale).roundToInt().coerceAtLeast(32)
    }

    if (targetW == gridW && targetH == gridH && material.size == targetW * targetH) {
      cellPx = widthPx / gridW.toFloat()
      return
    }

    val oldW = gridW
    val oldH = gridH
    val oldMat = material
    val oldLife = life
    val oldTint = tint

    gridW = targetW
    gridH = targetH
    cellPx = widthPx / gridW.toFloat()

    val size = gridW * gridH
    val newMat = ByteArray(size)
    val newLife = ByteArray(size)
    val newTint = ByteArray(size)
    stamp = ByteArray(size)
    currentStamp = 1

    // Remap existing settled pixels smoothly across portrait <-> landscape rotations
    var kept = 0
    if (oldW > 0 && oldH > 0 && oldMat.size == oldW * oldH && nonEmptyCount > 0) {
      for (ny in 0 until gridH) {
        val oy = ((ny.toFloat() / gridH) * oldH).toInt().coerceIn(0, oldH - 1)
        val newRow = ny * gridW
        val oldRow = oy * oldW
        for (nx in 0 until gridW) {
          val ox = ((nx.toFloat() / gridW) * oldW).toInt().coerceIn(0, oldW - 1)
          val m = oldMat[oldRow + ox]
          if (m != MAT_EMPTY) {
            newMat[newRow + nx] = m
            newLife[newRow + nx] = oldLife[oldRow + ox]
            newTint[newRow + nx] = oldTint[oldRow + ox]
            kept++
          }
        }
      }
    }

    material = newMat
    life = newLife
    tint = newTint
    nonEmptyCount = kept

    fieldW = (gridW + FIELD_DIV - 1) / FIELD_DIV
    fieldH = (gridH + FIELD_DIV - 1) / FIELD_DIV
    vxField = FloatArray(fieldW * fieldH)
    vyField = FloatArray(fieldW * fieldH)
  }

  /** Clears all cellular matter and hibernates cleanly when switching out of Alchemy mode. */
  fun clear() {
    if (material.isNotEmpty()) {
      material.fill(MAT_EMPTY)
      life.fill(0)
      tint.fill(0)
      stamp.fill(0)
    }
    if (vxField.isNotEmpty()) {
      vxField.fill(0f)
      vyField.fill(0f)
    }
    nonEmptyCount = 0
    voidSweepActive = false
    voidSweepProgress = 0f
    voidSweepElapsed = 0f
    telemetry.reset()
  }

  /** Triggers an optional Noita-style Void Sweep that pulls in and vaporizes all settled matter. */
  fun triggerVoidSweep(originXNorm: Float = 0.5f, originYNorm: Float = 0.5f) {
    voidSweepActive = true
    voidSweepElapsed = 0f
    voidSweepProgress = 0f
    voidCenterXNorm = originXNorm.coerceIn(0.15f, 0.85f)
    voidCenterYNorm = originYNorm.coerceIn(0.15f, 0.85f)
  }

  /** Picks a fresh unconstrained reactive element for a new drag wand stroke. */
  fun beginWandStroke() {
    wandStrokeCounter++
    wandMaterial = WAND_ELEMENTS[fastRand() % WAND_ELEMENTS.size]
  }

  /**
   * Unconstrained procedural alchemical firework injection.
   *
   * Zero fixed rarity buckets or canned tiers: independently randomizes how many reactive
   * elements ride along (0..3), which compatible materials are picked, continuous mass/density,
   * radial blast impulse, and dispersion pattern—guarded ONLY by pyrotechnic coherence so every
   * burst stays a luminous firework (never an inert mudball or pre-quenched dead clump).
   */
  fun injectFireworkBurst(
    screenX: Float,
    screenY: Float,
    canvasWidth: Float,
    canvasHeight: Float,
    breakEnergy: Float,
    isRapidBarrage: Boolean,
    isSalute: Boolean,
  ) {
    if (gridW <= 0 || gridH <= 0 || canvasWidth <= 1f || canvasHeight <= 1f) return
    val cx = ((screenX / canvasWidth) * gridW).toInt().coerceIn(1, gridW - 2)
    val cy = ((screenY / canvasHeight) * gridH).toInt().coerceIn(1, gridH - 2)

    val energy = breakEnergy.coerceIn(0.15f, 1.25f)
    val blastRadius =
      ((if (isSalute) 18f else 9f) + energy * (if (isRapidBarrage) 6f else 11f))
        .roundToInt()
        .coerceIn(6, 26)

    // 1. Always inject a real physical shockwave impulse (splashes pools, scatters smoke/powder, shatters crust)
    val shockStrength = (if (isSalute) 11.5f else 5.2f) + energy * 4.8f
    applyRadialBlast(cx, cy, blastRadius, shockStrength, carveCrust = isSalute || energy > 0.55f)

    // 2. Always guarantee a bright incandescent pyrotechnic spark/fire core so it's ALWAYS a real firework
    val coreRadius = (3 + (energy * 4.5f).toInt()).coerceIn(3, 8)
    val coreSparks = (if (isRapidBarrage) 10 else 18) + (energy * 16f).toInt()
    for (k in 0 until coreSparks) {
      val angle = rng.nextFloat() * TWO_PI
      val dist = rng.nextFloat() * coreRadius
      val gx = (cx + cos(angle) * dist).roundToInt()
      val gy = (cy + sin(angle) * dist).roundToInt()
      if (inBounds(gx, gy)) {
        val m = if (fastChance(62)) MAT_SPARK else MAT_FIRE
        placeCell(gx, gy, m, lifeVal = (24 + fastRand() % 38).toByte(), overwriteSolids = false)
      }
    }

    // 3. Truly unconstrained procedural roll of 0..3 riding alchemical materials
    val maxElements = if (isRapidBarrage) 2 else 3
    val elementCount = fastRand() % (maxElements + 1) // Uniform 0, 1, 2, or 3
    if (elementCount == 0) {
      // Pure crisp pyrotechnic burst leaving only light drifting smoke wisps
      val smokeCount = 6 + (fastRand() % 10)
      for (k in 0 until smokeCount) {
        val angle = rng.nextFloat() * TWO_PI
        val dist = 2f + rng.nextFloat() * (coreRadius + 3f)
        placeIfEmpty(
          (cx + cos(angle) * dist).roundToInt(),
          (cy + sin(angle) * dist).roundToInt(),
          MAT_SMOKE,
          (42 + fastRand() % 56).toByte(),
        )
      }
      return
    }

    // Assemble compatible elements with pyrotechnic coherence guardrails (no mudballs or self-quenching clumps)
    val chosen = ByteArray(elementCount)
    var chosenLen = 0
    var hasWater = false
    var hasLava = false
    var attempts = 0
    while (chosenLen < elementCount && attempts < 14) {
      attempts++
      val candidate = PAYLOAD_POOL[fastRand() % PAYLOAD_POOL.size]
      // Avoid duplicate material in the same shell
      var dup = false
      for (j in 0 until chosenLen) {
        if (chosen[j] == candidate) {
          dup = true
          break
        }
      }
      if (dup) continue
      // Pyrotechnic coherence: never pre-mix WATER + LAVA into a dead rock clump before launch
      if (candidate == MAT_WATER && hasLava) continue
      if (candidate == MAT_LAVA && hasWater) continue
      chosen[chosenLen++] = candidate
      if (candidate == MAT_WATER) hasWater = true
      if (candidate == MAT_LAVA) hasLava = true
    }

    // Continuous unconstrained payload density & random dispersion geometry
    val massFactor = 0.22f + rng.nextFloat() * 0.78f
    val pattern = fastRand() % 5 // 0=ring, 1=radial rays, 2=cloud scatter, 3=spiral arms, 4=split hemispheres
    val baseRadius = (blastRadius * (0.48f + rng.nextFloat() * 0.62f)).coerceIn(4f, 22f)
    val baseCellsPerMat =
      ((if (isRapidBarrage) 16 else 28) * massFactor * (0.70f + energy * 0.55f))
        .roundToInt()
        .coerceIn(8, 72)

    for (eIdx in 0 until chosenLen) {
      val mat = chosen[eIdx]
      // Cap acid & lava slightly less bulky than powders/gases so the sky reads clearly
      val count =
        when (mat) {
          MAT_LAVA, MAT_ACID -> (baseCellsPerMat * 0.68f).roundToInt().coerceAtLeast(6)
          MAT_FLAMMABLE_GAS, MAT_STEAM, MAT_SMOKE -> (baseCellsPerMat * 1.15f).roundToInt()
          else -> baseCellsPerMat
        }
      val ringScale = if (chosenLen > 1) (0.65f + eIdx * 0.28f) else 1.0f
      val armCount = 4 + (fastRand() % 6)
      val angleOffset = rng.nextFloat() * TWO_PI

      for (k in 0 until count) {
        val frac = k.toFloat() / count.coerceAtLeast(1).toFloat()
        val angle: Float
        val dist: Float
        when (pattern) {
          0 -> {
            // Crisp concentric shell ring
            angle = frac * TWO_PI + (rng.nextFloat() - 0.5f) * 0.25f
            dist = baseRadius * ringScale * (0.76f + rng.nextFloat() * 0.36f)
          }
          1 -> {
            // Radial star-ray streaks
            val arm = k % armCount
            angle = angleOffset + (arm.toFloat() / armCount) * TWO_PI + (rng.nextFloat() - 0.5f) * 0.14f
            dist = 2.5f + rng.nextFloat() * baseRadius * ringScale
          }
          2 -> {
            // Organic volumetric burst cloud
            angle = rng.nextFloat() * TWO_PI
            dist = kotlin.math.sqrt(rng.nextFloat()) * baseRadius * ringScale
          }
          3 -> {
            // Swirling Noita spiral arms
            val arm = k % 3
            val t = rng.nextFloat()
            angle = angleOffset + (arm * TWO_PI / 3f) + t * 2.4f
            dist = 2.5f + t * baseRadius * ringScale
          }
          else -> {
            // Bicolor hemisphere split
            val hemiBase = if (eIdx % 2 == 0) angleOffset else angleOffset + PI.toFloat()
            angle = hemiBase + (rng.nextFloat() - 0.5f) * PI.toFloat()
            dist = (0.35f + rng.nextFloat() * 0.72f) * baseRadius
          }
        }

        val gx = (cx + cos(angle) * dist).roundToInt()
        val gy = (cy + sin(angle) * dist).roundToInt()
        if (!inBounds(gx, gy)) continue

        // Keep water shells clean from immediately hitting their own inner core sparks
        val minDistFromCore = if (mat == MAT_WATER) coreRadius.toFloat() + 1.5f else 1.5f
        if (dist < minDistFromCore) continue

        val cellLife = defaultLifeFor(mat)
        placeCell(gx, gy, mat, cellLife, overwriteSolids = false)
      }
    }
  }

  /** Sub-shell / crossette / crackle micro-burst injection into the cellular world. */
  fun injectSubPop(
    screenX: Float,
    screenY: Float,
    canvasWidth: Float,
    canvasHeight: Float,
    intensity: Float,
  ) {
    if (gridW <= 0 || gridH <= 0 || canvasWidth <= 1f || canvasHeight <= 1f) return
    val cx = ((screenX / canvasWidth) * gridW).toInt().coerceIn(1, gridW - 2)
    val cy = ((screenY / canvasHeight) * gridH).toInt().coerceIn(1, gridH - 2)
    val rad = (4 + (intensity * 5f).toInt()).coerceIn(3, 9)
    applyRadialBlast(cx, cy, rad, 2.4f + intensity * 2.6f, carveCrust = false)

    val sparks = 5 + (fastRand() % 7)
    for (k in 0 until sparks) {
      val a = rng.nextFloat() * TWO_PI
      val d = rng.nextFloat() * rad * 0.75f
      val gx = (cx + cos(a) * d).roundToInt()
      val gy = (cy + sin(a) * d).roundToInt()
      if (inBounds(gx, gy)) {
        placeCell(gx, gy, if (fastChance(70)) MAT_SPARK else MAT_FIRE, (18 + fastRand() % 26).toByte(), false)
      }
    }
  }

  /** Wand-style continuous elemental trail painted while dragging a finger across the canvas. */
  fun injectWandStream(
    screenX: Float,
    screenY: Float,
    vxPx: Float,
    vyPx: Float,
    canvasWidth: Float,
    canvasHeight: Float,
  ) {
    if (gridW <= 0 || gridH <= 0 || canvasWidth <= 1f || canvasHeight <= 1f) return
    val gx = ((screenX / canvasWidth) * gridW).toInt().coerceIn(1, gridW - 2)
    val gy = ((screenY / canvasHeight) * gridH).toInt().coerceIn(1, gridH - 2)

    // Inject subtle velocity slipstream along finger stroke
    val speed = hypot(vxPx, vyPx).coerceAtLeast(1f)
    val dirX = (vxPx / speed).coerceIn(-1f, 1f)
    val dirY = (vyPx / speed).coerceIn(-1f, 1f)
    addVelocityImpulse(gx, gy, radius = 3, dvx = dirX * 2.2f, dvy = dirY * 2.2f)

    // Paint bright incandescent sparks + current stroke's reactive element
    for (k in 0 until 4) {
      val ox = gx + (fastRand() % 5) - 2
      val oy = gy + (fastRand() % 5) - 2
      if (!inBounds(ox, oy)) continue
      val mat =
        when {
          k == 0 -> MAT_SPARK
          k == 1 && fastChance(55) -> wandMaterial
          k == 2 && fastChance(40) -> MAT_SMOKE
          else -> wandMaterial
        }
      placeCell(ox, oy, mat, defaultLifeFor(mat), overwriteSolids = false)
    }
  }

  /** Injects live fire, sparks, smoke, and forward aerodynamic wake along active 360° flicked mortars. */
  fun injectMortarWake(
    mortars: Array<FireworksEngine.ActiveMortar>,
    canvasWidth: Float,
    canvasHeight: Float,
  ) {
    if (gridW <= 0 || gridH <= 0 || canvasWidth <= 1f || canvasHeight <= 1f) return
    for (i in mortars.indices) {
      val m = mortars[i]
      if (!m.active) continue
      val gx = ((m.x / canvasWidth) * gridW).toInt()
      val gy = ((m.y / canvasHeight) * gridH).toInt()
      if (!inBounds(gx, gy)) continue

      val spd = hypot(m.vx, m.vy).coerceAtLeast(1f)
      val dx = m.vx / spd
      val dy = m.vy / spd
      addVelocityImpulse(gx, gy, radius = 3, dvx = dx * 3.0f, dvy = dy * 3.0f)

      // Live fire & spark comet core
      placeCell(gx, gy, MAT_SPARK, (22 + fastRand() % 20).toByte(), overwriteSolids = false)
      val bx = (gx - dx * 1.6f).roundToInt()
      val by = (gy - dy * 1.6f).roundToInt()
      if (inBounds(bx, by)) {
        placeCell(bx, by, MAT_FIRE, (18 + fastRand() % 22).toByte(), overwriteSolids = false)
      }
      if (fastChance(60)) {
        val sx = (gx - dx * 2.8f + (fastRand() % 3 - 1)).roundToInt()
        val sy = (gy - dy * 2.8f + (fastRand() % 3 - 1)).roundToInt()
        if (inBounds(sx, sy)) {
          placeIfEmpty(sx, sy, MAT_SMOKE, (45 + fastRand() % 45).toByte())
        }
      }
    }
  }

  /**
   * Couples active American planes and helicopters physically to the cellular pixel grid:
   * - Helicopters generate live swirling rotor downwash that parts clouds, ripples liquid pools,
   *   kicks up ash/gunpowder, and fans embers.
   * - Jets inject live afterburner fire & sparks that ignite gas pockets and oil slicks below.
   * - Prop planes emit carbon smoke/embers + slipstream wash.
   * - Random emergent passes release small alchemical payloads (flares, oil, gunpowder, water, gas).
   * - Active flames/sparks colliding with a fuselage scatter crunchy metallic sparks off the craft.
   */
  fun applyAircraftInteraction(
    aircraftEngine: AircraftFlybyEngine,
    fireworksEngine: FireworksEngine,
    canvasWidth: Float,
    canvasHeight: Float,
    density: Float,
    dt: Float,
  ) {
    if (gridW <= 0 || gridH <= 0 || canvasWidth <= 1f || canvasHeight <= 1f) return
    val scaleX = gridW / canvasWidth
    val scaleY = gridH / canvasHeight
    val planes = aircraftEngine.planes

    for (i in planes.indices) {
      val plane = planes[i]
      if (!plane.active || !plane.visible) continue

      val gx = (plane.x * scaleX).roundToInt()
      val gy = (plane.y * scaleY).roundToInt()
      if (gx < -8 || gx >= gridW + 8 || gy < -8 || gy >= gridH + 8) continue

      val cosH = cos(plane.headingRad)
      val sinH = sin(plane.headingRad)
      val halfSpan = plane.wingspanPx * 0.5f

      // Assign each unique aircraft voice a randomized emergent payload identity once per spawn
      val slot = plane.voiceId and 31
      if (craftPayloadVoiceId[slot] != plane.voiceId) {
        craftPayloadVoiceId[slot] = plane.voiceId
        craftPayloadAcc[slot] = 0f
        craftPayloadMat[slot] =
          if (fastChance(42)) {
            val dropChoices = byteArrayOf(MAT_SPARK, MAT_GUNPOWDER, MAT_OIL, MAT_WATER, MAT_FLAMMABLE_GAS, MAT_ALCOHOL, MAT_ACID)
            dropChoices[fastRand() % dropChoices.size]
          } else {
            MAT_EMPTY
          }
      }

      // 1. Physical airframe wake, Alchemy hazard hull damage & damaged oil/fire leaks
      if (inBounds(gx, gy)) {
        val centerMat = material[gy * gridW + gx]
        if (
          centerMat == MAT_FIRE ||
            centerMat == MAT_BLUE_FIRE ||
            centerMat == MAT_LAVA ||
            centerMat == MAT_ACID
        ) {
          telemetry.airframeHitCount++
          telemetry.airframeHitXSum += gx.toFloat() / gridW.toFloat()
          for (s in 0 until 6) {
            val sx = gx + (fastRand() % 7) - 3
            val sy = gy + (fastRand() % 7) - 3
            if (inBounds(sx, sy)) {
              placeCell(sx, sy, MAT_SPARK, (26 + fastRand() % 30).toByte(), overwriteSolids = false)
            }
          }
          // Singe/corrode the 3D airframe when flying directly through Alchemy flames, lava, or acid
          val hazardDmg =
            when (centerMat) {
              MAT_LAVA -> 28f * dt * 6f
              MAT_ACID -> 24f * dt * 6f
              else -> 14f * dt * 6f
            }
          aircraftEngine.applyEnvironmentalDamage(
            plane = plane,
            damage = hazardDmg,
            knockVx = 0f,
            knockVy = -18f * density,
            width = canvasWidth,
            height = canvasHeight,
            density = density,
            fireworksEngine = fireworksEngine,
          )
          if (!plane.active) continue
        }

        // Damaged or spinning-out aircraft leak live burning oil, fire & smoke into the cellular world!
        if (plane.damageStage != AircraftDamageStage.HEALTHY) {
          val leakFireChance = if (plane.damageStage == AircraftDamageStage.SPINOUT) 85 else 35
          if (fastChance(leakFireChance)) {
            placeCell(gx, gy, MAT_FIRE, (22 + fastRand() % 26).toByte(), overwriteSolids = false)
          }
          if (fastChance(if (plane.damageStage == AircraftDamageStage.SPINOUT) 55 else 24)) {
            placeIfEmpty(gx, (gy + 1).coerceAtMost(gridH - 1), MAT_OIL, defaultLifeFor(MAT_OIL))
          }
          if (fastChance(72)) {
            placeIfEmpty(gx, (gy - 1).coerceAtLeast(0), MAT_SMOKE, (45 + fastRand() % 45).toByte())
          }
        }

        // Carve aerodynamic slipstream along flight direction
        addVelocityImpulse(gx, gy, radius = 4, dvx = cosH * 3.2f, dvy = sinH * 3.2f)
      }

      // 2. Era-authentic propulsion interaction with the cellular world (coupled to 3D roll/pitch tilt)
      when (plane.spec.era) {
        AircraftEra.HELICOPTER -> {
          val washRadius = ((plane.wingspanPx * scaleX) * 0.58f).roundToInt().coerceIn(5, 16)
          val swirlDir = if ((stepTick and 1) == 0) 1f else -1f
          val tiltPushX = sin(plane.rollRad) * 2.2f + cosH * sin(-plane.pitchRad) * 2.0f
          val downDepth = 26
          val startY = (gy + 1).coerceIn(0, gridH - 1)
          val endY = (gy + downDepth).coerceIn(0, gridH - 1)
          val stepY = 4
          var wy = startY
          while (wy <= endY) {
            val falloff = 1f - ((wy - startY).toFloat() / downDepth.toFloat()) * 0.65f
            addVelocityImpulse(
              gx = gx,
              gy = wy,
              radius = (washRadius * (1.0f + (1f - falloff) * 0.5f)).roundToInt().coerceIn(4, 14),
              dvx = (swirlDir * 1.6f + tiltPushX) * falloff,
              dvy = 5.4f * falloff,
            )
            // Fan settled dust/embers & ripple liquids at the bottom of the downwash cone
            if (wy >= endY - 4) {
              val sideOff = (fastRand() % (washRadius * 2 + 1)) - washRadius
              val rx = gx + sideOff
              if (inBounds(rx, wy)) {
                val cell = material[wy * gridW + rx]
                if (cell == MAT_ASH || cell == MAT_GUNPOWDER || isLiquid(cell)) {
                  // Kick settled matter upward/sideways into a mini rotor plume!
                  val dstX = (rx + if (sideOff >= 0) 2 else -2).coerceIn(0, gridW - 1)
                  val dstY = (wy - 2 - (fastRand() % 3)).coerceIn(0, gridH - 1)
                  if (material[dstY * gridW + dstX] == MAT_EMPTY) {
                    swapCells(wy * gridW + rx, dstY * gridW + dstX)
                  }
                }
              }
            }
            wy += stepY
          }
          // Subtle warm exhaust smoke from helicopter turboshaft
          if (fastChance(45) && inBounds(gx, gy)) {
            placeIfEmpty(gx, gy, MAT_SMOKE, (35 + fastRand() % 35).toByte())
          }
        }

        AircraftEra.COLD_WAR_JET,
        AircraftEra.MODERN_STEALTH -> {
          // Superheated jet afterburner exhaust projected from true 3D-rotated engine nozzles
          val mesh = Aircraft3DCatalog.meshFor(plane.spec.type)
          val scalePx = plane.wingspanPx * 0.55f * (1f + plane.z * 0.36f)
          exhaustProjector.setOrientation(plane.headingRad, plane.pitchRad, plane.rollRad)
          val backX = -exhaustProjector.m00
          val backY = -exhaustProjector.m10
          for (mount in mesh.engines) {
            var wx = plane.x
            var wy = plane.y
            exhaustProjector.projectPoint(mount.x, mount.y, mount.z, plane.x, plane.y, scalePx) { px, py, _ ->
              wx = px
              wy = py
            }
            val ex = (wx * scaleX).roundToInt()
            val ey = (wy * scaleY).roundToInt()
            if (!inBounds(ex, ey)) continue
            addVelocityImpulse(ex, ey, radius = 3, dvx = backX * 4.5f, dvy = backY * 4.5f)
            placeCell(ex, ey, if (fastChance(60)) MAT_FIRE else MAT_SPARK, (18 + fastRand() % 22).toByte(), false)
            if (fastChance(55)) {
              val sx = (ex + backX * 2f).roundToInt()
              val sy = (ey + backY * 2f).roundToInt()
              if (inBounds(sx, sy)) {
                placeIfEmpty(sx, sy, MAT_SMOKE, (44 + fastRand() % 44).toByte())
              }
            }
          }
        }

        AircraftEra.WWI_BIPLANE,
        AircraftEra.WWII_PISTON -> {
          // Rich piston/radial exhaust smoke + occasional hot carbon sparks & oil mist from 3D nozzles
          val mesh = Aircraft3DCatalog.meshFor(plane.spec.type)
          val scalePx = plane.wingspanPx * 0.55f * (1f + plane.z * 0.36f)
          exhaustProjector.setOrientation(plane.headingRad, plane.pitchRad, plane.rollRad)
          val backX = -exhaustProjector.m00
          val backY = -exhaustProjector.m10
          for (mount in mesh.engines) {
            var wx = plane.x
            var wy = plane.y
            exhaustProjector.projectPoint(mount.x, mount.y, mount.z, plane.x, plane.y, scalePx) { px, py, _ ->
              wx = px
              wy = py
            }
            val ex = (wx * scaleX).roundToInt()
            val ey = (wy * scaleY).roundToInt()
            if (!inBounds(ex, ey)) continue
            addVelocityImpulse(ex, ey, radius = 3, dvx = backX * 2.6f, dvy = backY * 2.6f)
            if (fastChance(65)) {
              placeIfEmpty(ex, ey, MAT_SMOKE, (48 + fastRand() % 48).toByte())
            }
            if (fastChance(22)) {
              placeCell(ex, ey, MAT_SPARK, (16 + fastRand() % 18).toByte(), false)
            } else if (fastChance(7)) {
              placeIfEmpty(ex, (ey + 1).coerceAtMost(gridH - 1), MAT_OIL, defaultLifeFor(MAT_OIL))
            }
          }
        }
      }

      // 3. Random emergent alchemical drop from eligible flybys
      val dropMat = craftPayloadMat[slot]
      if (dropMat != MAT_EMPTY && inBounds(gx, gy)) {
        craftPayloadAcc[slot] += dt
        if (craftPayloadAcc[slot] >= 0.048f) {
          craftPayloadAcc[slot] = 0f
          val dropCount = if (dropMat == MAT_SPARK) 3 else 2
          for (d in 0 until dropCount) {
            val dx = gx + (fastRand() % 5) - 2
            val dy = (gy + 1 + (fastRand() % 2)).coerceIn(0, gridH - 1)
            if (inBounds(dx, dy)) {
              placeIfEmpty(dx, dy, dropMat, defaultLifeFor(dropMat))
            }
          }
        }
      }
    }
  }

  /** Blasts organic burning fire, sparks, fuel oil, ash wreckage, and smoke when a 3D craft explodes. */
  fun injectAircraftDestructionBlast(
    screenX: Float,
    screenY: Float,
    canvasWidth: Float,
    canvasHeight: Float,
    wingspanPx: Float,
  ) {
    if (gridW <= 0 || gridH <= 0 || canvasWidth <= 1f || canvasHeight <= 1f) return
    val cx = ((screenX / canvasWidth) * gridW).toInt().coerceIn(1, gridW - 2)
    val cy = ((screenY / canvasHeight) * gridH).toInt().coerceIn(1, gridH - 2)
    val rad = ((wingspanPx / canvasWidth) * gridW * 0.85f).roundToInt().coerceIn(8, 22)

    applyRadialBlast(cx, cy, rad, strength = 9.0f, carveCrust = true)

    // Keep gunpowder out of the fireball so fire doesn't trigger overlapping circular cook-offs on frame 1
    for (k in 0 until 136) {
      val ang = rng.nextFloat() * TWO_PI
      val isCore = k < 68
      val lobe = 0.72f + 0.38f * sin(ang * 3f + cx * 0.17f) * 0.5f + rng.nextFloat() * 0.25f
      val dist = (if (isCore) rng.nextFloat() * rad * 0.62f else kotlin.math.sqrt(rng.nextFloat()) * rad) * lobe
      val gx = (cx + cos(ang) * dist).roundToInt()
      val gy = (cy + sin(ang) * dist).roundToInt()
      if (!inBounds(gx, gy)) continue
      val mat =
        when {
          k < 42 -> MAT_FIRE
          k < 68 -> MAT_SPARK
          k < 92 -> MAT_OIL
          k < 114 -> MAT_ASH
          else -> MAT_SMOKE
        }
      placeCell(gx, gy, mat, defaultLifeFor(mat), overwriteSolids = false)
    }
  }

  /** Steps the cellular automata physics, chemical reactions, velocity field, and Void Sweep. */
  fun update(dt: Float) {
    telemetry.reset()
    if (gridW <= 0 || gridH <= 0) return

    stepTick++
    currentStamp = if (currentStamp == 127.toByte()) 1 else (currentStamp + 1).toByte()
    if (currentStamp == 1.toByte()) {
      stamp.fill(0)
    }

    // 1. Handle active Void Sweep (Top-Left black-hole vaporizer)
    if (voidSweepActive) {
      voidSweepElapsed += dt
      voidSweepProgress = (voidSweepElapsed / VOID_SWEEP_DURATION_SEC).coerceIn(0f, 1f)
      stepVoidSweep()
      if (voidSweepElapsed >= VOID_SWEEP_DURATION_SEC) {
        clear()
        return
      }
    }

    // 2. Decay coarse velocity / pressure field smoothly
    for (i in vxField.indices) {
      vxField[i] *= 0.87f
      vyField[i] *= 0.87f
    }

    // 3. Alternating left-to-right / right-to-left scan prevents directional bias in liquids & powders
    val scanLeftToRight = (stepTick and 1) == 0
    val w = gridW
    val h = gridH
    val matArr = material
    val lifeArr = life
    val stampArr = stamp
    val curStamp = currentStamp

    var liveCells = 0
    var bottomBandSolidCount = 0
    val bottomBandStartY = (h * 0.78f).toInt().coerceIn(0, h - 1)

    // Bottom-to-top pass for falling powders, liquids, sparks, and reactions
    for (y in h - 1 downTo 0) {
      val rowOff = y * w
      val fy = (y / FIELD_DIV).coerceIn(0, fieldH - 1)
      val fRowOff = fy * fieldW

      for (stepX in 0 until w) {
        val x = if (scanLeftToRight) stepX else (w - 1 - stepX)
        val idx = rowOff + x
        val m = matArr[idx]
        if (m == MAT_EMPTY) continue
        if (stampArr[idx] == curStamp) {
          liveCells++
          if (y >= bottomBandStartY && !isGas(m)) bottomBandSolidCount++
          continue
        }

        // Sample coarse aerodynamic / shockwave field
        val fIdx = fRowOff + (x / FIELD_DIV).coerceIn(0, fieldW - 1)
        val fvx = vxField[fIdx]
        val fvy = vyField[fIdx]

        when (m) {
          MAT_FIRE, MAT_BLUE_FIRE -> stepFire(x, y, idx, m, fvx, fvy)
          MAT_SPARK -> stepSpark(x, y, idx, fvx, fvy)
          MAT_SMOKE, MAT_STEAM, MAT_FLAMMABLE_GAS -> stepGas(x, y, idx, m, fvx, fvy)
          MAT_WATER, MAT_OIL, MAT_ALCOHOL, MAT_ACID, MAT_LAVA -> stepLiquid(x, y, idx, m, fvx, fvy)
          MAT_GUNPOWDER, MAT_ASH -> stepPowder(x, y, idx, m, fvx, fvy)
          MAT_CRUST -> {
            // Volcanic basalt crust sits solid until dissolved by acid or blasted by explosions
            stampArr[idx] = curStamp
          }
        }

        if (matArr[idx] != MAT_EMPTY) {
          liveCells++
          if (y >= bottomBandStartY && !isGas(matArr[idx])) bottomBandSolidCount++
        }
      }
    }

    // 4. Gentle bottom seepage ONLY if settled piles exceed ~22% of the entire screen height
    val bottomBandCapacity = (h - bottomBandStartY) * w
    if (bottomBandCapacity > 0 && bottomBandSolidCount > (bottomBandCapacity * 0.72f).toInt()) {
      val bottomRow = (h - 1) * w
      val seepAttempts = 8
      for (k in 0 until seepAttempts) {
        val sx = fastRand() % w
        val bIdx = bottomRow + sx
        val bm = matArr[bIdx]
        if (bm == MAT_ASH || bm == MAT_WATER || bm == MAT_CRUST) {
          matArr[bIdx] = MAT_EMPTY
          lifeArr[bIdx] = 0
        }
      }
    }

    nonEmptyCount = liveCells
  }

  private fun stepFire(x: Int, y: Int, idx: Int, mat: Byte, fvx: Float, fvy: Float) {
    val curLife = life[idx].toInt()
    val decay = if (mat == MAT_BLUE_FIRE) (2 + (fastRand() % 3)) else (1 + (fastRand() % 3))
    val nextLife = curLife - decay
    if (nextLife <= 0) {
      // Dying fire turns into rising smoke wisps (blue alcohol fire burns cleaner)
      if (mat == MAT_FIRE && fastChance(36)) {
        material[idx] = MAT_SMOKE
        life[idx] = (34 + fastRand() % 36).toByte()
        stamp[idx] = currentStamp
      } else {
        material[idx] = MAT_EMPTY
        life[idx] = 0
      }
      return
    }
    life[idx] = nextLife.toByte()

    // Check 4 neighbors for chemical ignition or water quenching!
    var ignitedAnything = false
    for (dir in 0 until 4) {
      val nx = x + if (dir == 0) -1 else if (dir == 1) 1 else 0
      val ny = y + if (dir == 2) -1 else if (dir == 3) 1 else 0
      if (!inBounds(nx, ny)) continue
      val nIdx = ny * gridW + nx
      val nm = material[nIdx]
      when (nm) {
        MAT_WATER -> {
          // Water quenches fire into rising STEAM!
          material[idx] = MAT_STEAM
          life[idx] = (46 + fastRand() % 42).toByte()
          stamp[idx] = currentStamp
          if (fastChance(45)) {
            material[nIdx] = MAT_STEAM
            life[nIdx] = (40 + fastRand() % 35).toByte()
            stamp[nIdx] = currentStamp
          }
          telemetry.steamHissCount++
          telemetry.steamHissXSum += x.toFloat() / gridW.toFloat()
          return
        }
        MAT_GUNPOWDER -> {
          // Chain-reaction gunpowder cook-off!
          detonateGunpowderCell(nx, ny)
          ignitedAnything = true
        }
        MAT_FLAMMABLE_GAS -> {
          // Fast cascading gas flash ignition!
          material[nIdx] = MAT_FIRE
          life[nIdx] = (14 + fastRand() % 14).toByte()
          stamp[nIdx] = currentStamp
          addVelocityImpulse(nx, ny, radius = 3, dvx = (fastRand() % 5 - 2) * 1.4f, dvy = -2.2f)
          telemetry.chainPopCount++
          telemetry.chainPopXSum += nx.toFloat() / gridW.toFloat()
          ignitedAnything = true
        }
        MAT_OIL -> {
          if (fastChance(34)) {
            material[nIdx] = MAT_FIRE
            life[nIdx] = (28 + fastRand() % 34).toByte()
            stamp[nIdx] = currentStamp
            ignitedAnything = true
          }
        }
        MAT_ALCOHOL -> {
          if (fastChance(62)) {
            material[nIdx] = MAT_BLUE_FIRE
            life[nIdx] = (18 + fastRand() % 20).toByte()
            stamp[nIdx] = currentStamp
            ignitedAnything = true
          }
        }
      }
    }

    if (ignitedAnything || fastChance(4)) {
      telemetry.fireCrackleCount++
      telemetry.fireCrackleXSum += x.toFloat() / gridW.toFloat()
    }

    // Buoyant flickering flame drift pushed by local airflow
    val windDx = fvx.roundToInt().coerceIn(-2, 2)
    val windDy = fvy.roundToInt().coerceIn(-2, 1)
    val jitterX = (fastRand() % 3) - 1
    val tx = (x + jitterX + windDx).coerceIn(0, gridW - 1)
    val ty = y - 1 + windDy
    if (ty < 0) {
      material[idx] = MAT_EMPTY
      life[idx] = 0
      return
    }
    val clampedTy = ty.coerceIn(0, gridH - 1)
    val dstIdx = clampedTy * gridW + tx
    val dstMat = material[dstIdx]
    if (dstMat == MAT_EMPTY || dstMat == MAT_SMOKE) {
      swapCells(idx, dstIdx)
    } else {
      stamp[idx] = currentStamp
    }
  }

  private fun stepSpark(x: Int, y: Int, idx: Int, fvx: Float, fvy: Float) {
    val nextLife = life[idx].toInt() - (1 + (fastRand() % 2))
    if (nextLife <= 0) {
      // Burnt-out spark occasionally leaves a speck of ash or tiny smoke
      if (fastChance(14)) {
        material[idx] = MAT_ASH
        life[idx] = 100
        stamp[idx] = currentStamp
      } else if (fastChance(22)) {
        material[idx] = MAT_SMOKE
        life[idx] = (24 + fastRand() % 24).toByte()
        stamp[idx] = currentStamp
      } else {
        material[idx] = MAT_EMPTY
        life[idx] = 0
      }
      return
    }
    life[idx] = nextLife.toByte()

    // Check immediate contact ignition with flammable matter or water
    val belowY = y + 1
    if (belowY < gridH) {
      val bIdx = belowY * gridW + x
      when (material[bIdx]) {
        MAT_GUNPOWDER -> {
          detonateGunpowderCell(x, belowY)
          material[idx] = MAT_EMPTY
          life[idx] = 0
          return
        }
        MAT_OIL -> {
          material[bIdx] = MAT_FIRE
          life[bIdx] = (32 + fastRand() % 30).toByte()
          stamp[bIdx] = currentStamp
          telemetry.fireCrackleCount++
          telemetry.fireCrackleXSum += x.toFloat() / gridW.toFloat()
        }
        MAT_ALCOHOL -> {
          material[bIdx] = MAT_BLUE_FIRE
          life[bIdx] = (20 + fastRand() % 18).toByte()
          stamp[bIdx] = currentStamp
          telemetry.fireCrackleCount++
          telemetry.fireCrackleXSum += x.toFloat() / gridW.toFloat()
        }
        MAT_FLAMMABLE_GAS -> {
          material[bIdx] = MAT_FIRE
          life[bIdx] = (14 + fastRand() % 12).toByte()
          stamp[bIdx] = currentStamp
          telemetry.chainPopCount++
          telemetry.chainPopXSum += x.toFloat() / gridW.toFloat()
        }
        MAT_WATER -> {
          material[idx] = MAT_STEAM
          life[idx] = (28 + fastRand() % 22).toByte()
          stamp[idx] = currentStamp
          telemetry.steamHissCount++
          telemetry.steamHissXSum += x.toFloat() / gridW.toFloat()
          return
        }
      }
    }

    // Sparks drift downward with gentle aerodynamic advection
    val dx = ((fastRand() % 3) - 1) + fvx.roundToInt().coerceIn(-2, 2)
    val dy = (if (fastChance(72)) 1 else 0) + fvy.roundToInt().coerceIn(-2, 2)
    val nx = (x + dx).coerceIn(0, gridW - 1)
    val ny = (y + dy).coerceIn(0, gridH - 1)
    val dstIdx = ny * gridW + nx
    val dstMat = material[dstIdx]
    if (dstMat == MAT_EMPTY || isGas(dstMat)) {
      swapCells(idx, dstIdx)
    } else {
      stamp[idx] = currentStamp
    }
  }

  private fun stepGas(x: Int, y: Int, idx: Int, mat: Byte, fvx: Float, fvy: Float) {
    val decayChance =
      when (mat) {
        MAT_SMOKE -> 42
        MAT_STEAM -> 34
        else -> 18 // Flammable gas lingers longer waiting for a stray spark!
      }
    var curLife = life[idx].toInt()
    if (fastChance(decayChance)) {
      curLife--
      if (curLife <= 0) {
        // Steam occasionally condenses back into a tiny falling water droplet!
        if (mat == MAT_STEAM && y < gridH / 2 && fastChance(16)) {
          material[idx] = MAT_WATER
          life[idx] = 100
          stamp[idx] = currentStamp
        } else {
          material[idx] = MAT_EMPTY
          life[idx] = 0
        }
        return
      }
      life[idx] = curLife.toByte()
    }

    // Gases vent cleanly out the open night sky at the top edge
    if (y == 0) {
      if (fastChance(45)) {
        material[idx] = MAT_EMPTY
        life[idx] = 0
      } else {
        stamp[idx] = currentStamp
      }
      return
    }

    // Buoyant rise + billowing horizontal dispersion + strong response to aircraft wake/rotor wash
    val windDx = (fvx * 0.95f).roundToInt().coerceIn(-3, 3)
    val windDy = (fvy * 0.85f).roundToInt().coerceIn(-2, 3)
    val riseDy = if (mat == MAT_FLAMMABLE_GAS) (if (fastChance(52)) -1 else 0) else -1
    val driftX = (fastRand() % 3) - 1
    val tx = (x + driftX + windDx).coerceIn(0, gridW - 1)
    val ty = (y + riseDy + windDy).coerceIn(0, gridH - 1)
    val dstIdx = ty * gridW + tx

    if (material[dstIdx] == MAT_EMPTY) {
      swapCells(idx, dstIdx)
    } else {
      // Billow sideways if blocked overhead
      val sideX = (x + if (fastChance(50)) 1 else -1).coerceIn(0, gridW - 1)
      val sideIdx = y * gridW + sideX
      if (material[sideIdx] == MAT_EMPTY) {
        swapCells(idx, sideIdx)
      } else {
        stamp[idx] = currentStamp
      }
    }
  }

  private fun stepPowder(x: Int, y: Int, idx: Int, mat: Byte, fvx: Float, fvy: Float) {
    // Strong shockwave or rotor wash kicks settled powder airborne!
    if (abs(fvx) > 1.8f || fvy < -1.8f) {
      val kx = (x + fvx.roundToInt().coerceIn(-3, 3)).coerceIn(0, gridW - 1)
      val ky = (y + fvy.roundToInt().coerceIn(-3, 2)).coerceIn(0, gridH - 1)
      val kIdx = ky * gridW + kx
      if (material[kIdx] == MAT_EMPTY || isGas(material[kIdx])) {
        swapCells(idx, kIdx)
        return
      }
    }

    if (y >= gridH - 1) {
      stamp[idx] = currentStamp
      return
    }

    // 1. Fall straight down (or sink slowly through liquids & gases!)
    val belowIdx = (y + 1) * gridW + x
    val belowMat = material[belowIdx]
    if (belowMat == MAT_EMPTY || isGas(belowMat)) {
      swapCells(idx, belowIdx)
      return
    }
    if (isLiquid(belowMat) && fastChance(62)) {
      if (belowMat == MAT_LAVA && mat == MAT_GUNPOWDER) {
        detonateGunpowderCell(x, y)
        return
      }
      swapCells(idx, belowIdx)
      return
    }

    // 2. Natural 45-degree granular slope slide
    val dirFirst = if (fastChance(50)) -1 else 1
    for (attempt in 0..1) {
      val dx = if (attempt == 0) dirFirst else -dirFirst
      val nx = x + dx
      if (nx < 0 || nx >= gridW) continue
      val diagIdx = (y + 1) * gridW + nx
      val dm = material[diagIdx]
      if (dm == MAT_EMPTY || isGas(dm) || (isLiquid(dm) && fastChance(45))) {
        swapCells(idx, diagIdx)
        return
      }
    }

    stamp[idx] = currentStamp
  }

  private fun stepLiquid(x: Int, y: Int, idx: Int, mat: Byte, fvx: Float, fvy: Float) {
    // 1. Chemical reactions with adjacent cells (Lava+Water->Crust+Steam, Acid dissolves solids, etc.)
    if (mat == MAT_LAVA || mat == MAT_ACID || mat == MAT_WATER) {
      if (runLiquidChemistry(x, y, idx, mat)) return
    }

    // 2. Strong shockwave or helicopter downwash splashes liquids into airborne spray!
    if (abs(fvx) > 2.2f || fvy < -2.1f) {
      val sx = (x + fvx.roundToInt().coerceIn(-3, 3)).coerceIn(0, gridW - 1)
      val sy = (y + fvy.roundToInt().coerceIn(-3, 1)).coerceIn(0, gridH - 1)
      val sIdx = sy * gridW + sx
      if (material[sIdx] == MAT_EMPTY || isGas(material[sIdx])) {
        swapCells(idx, sIdx)
        if (fastChance(14)) {
          telemetry.splashCount++
          telemetry.splashXSum += x.toFloat() / gridW.toFloat()
        }
        return
      }
    }

    val myDensity = liquidDensity(mat)

    // 3. Fall straight down or sink beneath lighter liquids (density stratification!)
    if (y < gridH - 1) {
      val belowIdx = (y + 1) * gridW + x
      val bm = material[belowIdx]
      if (bm == MAT_EMPTY || isGas(bm) || (isLiquid(bm) && liquidDensity(bm) < myDensity && fastChance(70))) {
        swapCells(idx, belowIdx)
        return
      }

      // 4. Diagonal flow down
      val dirFirst = if (fastChance(50)) -1 else 1
      for (attempt in 0..1) {
        val dx = if (attempt == 0) dirFirst else -dirFirst
        val nx = x + dx
        if (nx < 0 || nx >= gridW) continue
        val dIdx = (y + 1) * gridW + nx
        val dm = material[dIdx]
        if (dm == MAT_EMPTY || isGas(dm) || (isLiquid(dm) && liquidDensity(dm) < myDensity && fastChance(55))) {
          swapCells(idx, dIdx)
          return
        }
      }
    }

    // 5. Horizontal pool dispersion (viscosity tuned per fluid: alcohol/water run fast, lava oozes slowly)
    val dispersion =
      when (mat) {
        MAT_LAVA -> 1
        MAT_OIL -> 2
        MAT_ACID -> 3
        MAT_WATER -> 4
        MAT_ALCOHOL -> 5
        else -> 2
      }
    val dir = if (fvx > 0.6f) 1 else if (fvx < -0.6f) -1 else if (fastChance(50)) 1 else -1
    var bestX = x
    for (step in 1..dispersion) {
      val nx = x + dir * step
      if (nx < 0 || nx >= gridW) break
      val nIdx = y * gridW + nx
      val nm = material[nIdx]
      if (nm == MAT_EMPTY || isGas(nm) || (isLiquid(nm) && liquidDensity(nm) < myDensity && fastChance(38))) {
        bestX = nx
      } else {
        break
      }
    }
    if (bestX != x) {
      swapCells(idx, y * gridW + bestX)
    } else {
      stamp[idx] = currentStamp
    }
  }

  /** Executes fluid-specific Noita chemistry; returns true if the source cell was consumed/transformed. */
  private fun runLiquidChemistry(x: Int, y: Int, idx: Int, mat: Byte): Boolean {
    // Check 4 cardinal neighbors in randomized start order
    val startDir = fastRand() and 3
    for (k in 0 until 4) {
      val dir = (startDir + k) and 3
      val nx = x + if (dir == 0) -1 else if (dir == 1) 1 else 0
      val ny = y + if (dir == 2) -1 else if (dir == 3) 1 else 0
      if (!inBounds(nx, ny)) continue
      val nIdx = ny * gridW + nx
      val nm = material[nIdx]
      if (nm == MAT_EMPTY) continue

      when (mat) {
        MAT_LAVA -> {
          when (nm) {
            MAT_WATER -> {
              // Lava + Water -> Solid Volcanic Basalt Crust + billowing Steam!
              material[idx] = MAT_CRUST
              life[idx] = 120
              stamp[idx] = currentStamp
              material[nIdx] = MAT_STEAM
              life[nIdx] = (54 + fastRand() % 46).toByte()
              stamp[nIdx] = currentStamp
              telemetry.steamHissCount += 2
              telemetry.steamHissXSum += (x.toFloat() / gridW.toFloat()) * 2f
              return true
            }
            MAT_GUNPOWDER -> {
              detonateGunpowderCell(nx, ny)
              return false
            }
            MAT_OIL -> {
              if (fastChance(45)) {
                material[nIdx] = MAT_FIRE
                life[nIdx] = (34 + fastRand() % 30).toByte()
                stamp[nIdx] = currentStamp
                telemetry.fireCrackleCount++
                telemetry.fireCrackleXSum += nx.toFloat() / gridW.toFloat()
              }
            }
            MAT_ALCOHOL -> {
              material[nIdx] = MAT_BLUE_FIRE
              life[nIdx] = (20 + fastRand() % 18).toByte()
              stamp[nIdx] = currentStamp
              telemetry.fireCrackleCount++
              telemetry.fireCrackleXSum += nx.toFloat() / gridW.toFloat()
            }
            MAT_FLAMMABLE_GAS -> {
              material[nIdx] = MAT_FIRE
              life[nIdx] = (14 + fastRand() % 14).toByte()
              stamp[nIdx] = currentStamp
              telemetry.chainPopCount++
              telemetry.chainPopXSum += nx.toFloat() / gridW.toFloat()
            }
          }
          // Lava slowly radiates heat and spawns tiny surface flames above it
          if (y > 0 && material[(y - 1) * gridW + x] == MAT_EMPTY && fastChance(2)) {
            placeCell(x, y - 1, MAT_FIRE, (10 + fastRand() % 14).toByte(), false)
          }
        }

        MAT_ACID -> {
          if (nm == MAT_CRUST || nm == MAT_ASH || nm == MAT_GUNPOWDER) {
            if (fastChance(28)) {
              // Acid eats solid matter into rising flammable gas bubbles!
              material[nIdx] = MAT_FLAMMABLE_GAS
              life[nIdx] = (65 + fastRand() % 45).toByte()
              stamp[nIdx] = currentStamp
              telemetry.acidFizzCount++
              telemetry.acidFizzXSum += x.toFloat() / gridW.toFloat()
              // Acid slowly expends itself as it dissolves matter
              val nextL = life[idx].toInt() - (16 + fastRand() % 20)
              if (nextL <= 0) {
                material[idx] = MAT_FLAMMABLE_GAS
                life[idx] = (50 + fastRand() % 40).toByte()
                stamp[idx] = currentStamp
                return true
              }
              life[idx] = nextL.toByte()
            }
          } else if (nm == MAT_WATER && fastChance(4)) {
            // Acid dilutes gently in water with faint vapor
            val nextL = life[idx].toInt() - 12
            if (nextL <= 0) {
              material[idx] = MAT_WATER
              life[idx] = 100
              stamp[idx] = currentStamp
              return true
            }
            life[idx] = nextL.toByte()
          }
        }

        MAT_WATER -> {
          if (nm == MAT_FIRE || nm == MAT_BLUE_FIRE) {
            material[nIdx] = MAT_STEAM
            life[nIdx] = (46 + fastRand() % 38).toByte()
            stamp[nIdx] = currentStamp
            telemetry.steamHissCount++
            telemetry.steamHissXSum += x.toFloat() / gridW.toFloat()
          }
        }
      }
    }
    return false
  }

  /** Triggers a localized crunchy chain-reaction cook-off when fire/spark/lava hits gunpowder. */
  private fun detonateGunpowderCell(cx: Int, cy: Int) {
    val rad = 3 + (fastRand() % 3)
    val radSq = rad * rad
    for (dy in -rad..rad) {
      val ny = cy + dy
      if (ny < 0 || ny >= gridH) continue
      val row = ny * gridW
      for (dx in -rad..rad) {
        val nx = cx + dx
        if (nx < 0 || nx >= gridW) continue
        if (dx * dx + dy * dy > radSq - (fastRand() % 4)) continue
        val nIdx = row + nx
        val nm = material[nIdx]
        if (nm == MAT_GUNPOWDER || nm == MAT_EMPTY || nm == MAT_ASH || nm == MAT_SMOKE || (nm == MAT_CRUST && fastChance(35))) {
          val outMat =
            when {
              fastChance(42) -> MAT_FIRE
              fastChance(68) -> MAT_SPARK
              else -> MAT_SMOKE
            }
          material[nIdx] = outMat
          life[nIdx] = (14 + fastRand() % 22).toByte()
          tint[nIdx] = (fastRand() and 0x7F).toByte()
          stamp[nIdx] = currentStamp
        }
      }
    }
    applyRadialBlast(cx, cy, radius = rad + 3, strength = 4.6f, carveCrust = false)
    telemetry.chainPopCount++
    telemetry.chainPopXSum += cx.toFloat() / gridW.toFloat()
  }

  /** Injects a physical outward radial pressure impulse into the velocity field and shatters nearby crust. */
  private fun applyRadialBlast(
    cx: Int,
    cy: Int,
    radius: Int,
    strength: Float,
    carveCrust: Boolean,
  ) {
    val fCx = cx / FIELD_DIV
    val fCy = cy / FIELD_DIV
    val fRad = (radius / FIELD_DIV).coerceAtLeast(1) + 1
    val invDiv = 1f / FIELD_DIV
    for (fy in (fCy - fRad).coerceAtLeast(0)..(fCy + fRad).coerceAtMost(fieldH - 1)) {
      val dy = (fy * FIELD_DIV + FIELD_DIV * 0.5f - cy) * invDiv
      val row = fy * fieldW
      for (fx in (fCx - fRad).coerceAtLeast(0)..(fCx + fRad).coerceAtMost(fieldW - 1)) {
        val dx = (fx * FIELD_DIV + FIELD_DIV * 0.5f - cx) * invDiv
        val dist = hypot(dx, dy).coerceAtLeast(0.5f)
        if (dist > fRad + 0.5f) continue
        val falloff = (1f - dist / (fRad + 0.6f)).coerceIn(0f, 1f)
        val idx = row + fx
        vxField[idx] = (vxField[idx] + (dx / dist) * strength * falloff).coerceIn(-12f, 12f)
        vyField[idx] = (vyField[idx] + (dy / dist) * strength * falloff).coerceIn(-12f, 12f)
      }
    }

    if (carveCrust) {
      val carveR = (radius * 0.45f).roundToInt().coerceIn(2, 8)
      val rSq = carveR * carveR
      for (dy in -carveR..carveR) {
        val ny = cy + dy
        if (ny < 0 || ny >= gridH) continue
        val row = ny * gridW
        for (dx in -carveR..carveR) {
          val nx = cx + dx
          if (nx < 0 || nx >= gridW) continue
          if (dx * dx + dy * dy > rSq) continue
          val nIdx = row + nx
          if (material[nIdx] == MAT_CRUST || material[nIdx] == MAT_ASH) {
            material[nIdx] = if (fastChance(45)) MAT_SPARK else MAT_SMOKE
            life[nIdx] = (20 + fastRand() % 24).toByte()
            stamp[nIdx] = currentStamp
          }
        }
      }
    }
  }

  private fun addVelocityImpulse(gx: Int, gy: Int, radius: Int, dvx: Float, dvy: Float) {
    val fCx = (gx / FIELD_DIV).coerceIn(0, fieldW - 1)
    val fCy = (gy / FIELD_DIV).coerceIn(0, fieldH - 1)
    val fRad = (radius / FIELD_DIV).coerceAtLeast(1)
    for (fy in (fCy - fRad).coerceAtLeast(0)..(fCy + fRad).coerceAtMost(fieldH - 1)) {
      val row = fy * fieldW
      for (fx in (fCx - fRad).coerceAtLeast(0)..(fCx + fRad).coerceAtMost(fieldW - 1)) {
        val idx = row + fx
        vxField[idx] = (vxField[idx] + dvx).coerceIn(-12f, 12f)
        vyField[idx] = (vyField[idx] + dvy).coerceIn(-12f, 12f)
      }
    }
  }

  /** Pulls all settled pixels inward and vaporizes them inside the expanding Void Sweep horizon. */
  private fun stepVoidSweep() {
    val cx = (voidCenterXNorm * gridW).toInt()
    val cy = (voidCenterYNorm * gridH).toInt()
    val maxDist = hypot(gridW.toFloat(), gridH.toFloat())
    val eraseRadius = maxDist * (voidSweepProgress * 1.15f)
    val eraseRadiusSq = eraseRadius * eraseRadius

    for (y in 0 until gridH) {
      val dy = (y - cy).toFloat()
      val row = y * gridW
      for (x in 0 until gridW) {
        val idx = row + x
        val m = material[idx]
        if (m == MAT_EMPTY) continue
        val dx = (x - cx).toFloat()
        val distSq = dx * dx + dy * dy
        if (distSq <= eraseRadiusSq) {
          material[idx] = MAT_EMPTY
          life[idx] = 0
        } else if (fastChance(55)) {
          // Pull outer matter inward toward the void center
          val stepX = if (dx > 0f) -1 else if (dx < 0f) 1 else 0
          val stepY = if (dy > 0f) -1 else if (dy < 0f) 1 else 0
          val tx = (x + stepX).coerceIn(0, gridW - 1)
          val ty = (y + stepY).coerceIn(0, gridH - 1)
          val dstIdx = ty * gridW + tx
          if (material[dstIdx] == MAT_EMPTY) {
            swapCells(idx, dstIdx)
          }
        }
      }
    }
  }

  private fun defaultLifeFor(mat: Byte): Byte =
    when (mat) {
      MAT_FIRE -> (22 + fastRand() % 28).toByte()
      MAT_BLUE_FIRE -> (16 + fastRand() % 18).toByte()
      MAT_SPARK -> (28 + fastRand() % 42).toByte()
      MAT_SMOKE -> (48 + fastRand() % 56).toByte()
      MAT_STEAM -> (52 + fastRand() % 52).toByte()
      MAT_FLAMMABLE_GAS -> (80 + fastRand() % 45).toByte()
      MAT_ACID -> (90 + fastRand() % 35).toByte()
      else -> 110
    }

  private fun inBounds(x: Int, y: Int): Boolean = x in 0 until gridW && y in 0 until gridH

  private fun placeIfEmpty(x: Int, y: Int, mat: Byte, lifeVal: Byte) {
    if (!inBounds(x, y)) return
    val idx = y * gridW + x
    if (material[idx] == MAT_EMPTY) {
      material[idx] = mat
      life[idx] = lifeVal
      tint[idx] = (fastRand() and 0x7F).toByte()
    }
  }

  private fun placeCell(x: Int, y: Int, mat: Byte, lifeVal: Byte, overwriteSolids: Boolean) {
    if (!inBounds(x, y)) return
    val idx = y * gridW + x
    val existing = material[idx]
    if (!overwriteSolids && (existing == MAT_CRUST || (existing != MAT_EMPTY && !isGas(existing) && !isFireLike(existing) && isGas(mat)))) {
      return
    }
    material[idx] = mat
    life[idx] = lifeVal
    tint[idx] = (fastRand() and 0x7F).toByte()
  }

  private fun swapCells(a: Int, b: Int) {
    val tm = material[a]
    val tl = life[a]
    val tt = tint[a]
    material[a] = material[b]
    life[a] = life[b]
    tint[a] = tint[b]
    material[b] = tm
    life[b] = tl
    tint[b] = tt
    stamp[a] = currentStamp
    stamp[b] = currentStamp
  }
}
