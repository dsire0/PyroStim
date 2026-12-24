package com.example.pyro

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.ui.theme.AntimonyGlitter
import com.example.ui.theme.BariumEmerald
import com.example.ui.theme.BismuthCrackle
import com.example.ui.theme.CalciumOrange
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CharcoalEmber
import com.example.ui.theme.CopperElectricBlue
import com.example.ui.theme.CopperSapphire
import com.example.ui.theme.IncandescentWhite
import com.example.ui.theme.IronAmber
import com.example.ui.theme.MagnesiumSilver
import com.example.ui.theme.MintSpark
import com.example.ui.theme.OrchidMagenta
import com.example.ui.theme.RubyScarlet
import com.example.ui.theme.SodiumGold
import com.example.ui.theme.StrontiumCopperViolet
import com.example.ui.theme.StrontiumCrimson
import com.example.ui.theme.TitaniumCyan
import com.example.ui.theme.TitaniumFlitter
import kotlin.random.Random

/** Complete 26-structure real-world pyrotechnic shell taxonomy. */
enum class ShellMorphology {
  // Spherical & Radial
  PEONY,
  CHRYSANTHEMUM,
  DAHLIA,
  SPIDER,
  HALF_AND_HALF_BICOLOR,
  DOUBLE_CHRYSANTHEMUM,

  // Trailing, Weeping & Metallic Curtains
  WILLOW,
  BROCADE_CROWN,
  KAMURO,
  HORSETAIL,
  PALM,

  // Kinetic, Erratic & Floating
  FISH_SWIMMERS,
  BEES_TOURBILLIONS,
  FALLING_LEAVES,
  SPINNER_PINWHEEL,

  // Geometric & Figure Shells (3D-tilted)
  SATURN_RING,
  DOUBLE_RING_ATOMIC,
  HEART_PATTERN,
  STAR_PATTERN,
  BOWTIE_FARFALLE,
  BUTTERFLY_PATTERN,
  SMILEY_PATTERN,
  CLOVER_PATTERN,

  // Multi-Stage, Delayed & Cluster
  CROSSETTE,
  STUTATA_MULTI_BREAK,
  THOUSAND_CHRYSANTHEMUMS,
  TIME_RAIN,
  GHOST_SHELL,
  CRACKLE_CLOUD,
  SALUTE_REPORT,
}

/**
 * Decoupled pyrotechnic elements, metal salts, and metallic spark materials. Any structure can
 * independently burn any of these materials for its primary, secondary, pistil, or tertiary stage.
 */
enum class BurnableMaterial(
  val primaryColor: Color,
  val secondaryTint: Color,
  val emberTailColor: Color,
  val shedEmberChance: Float,
  val intrinsicStrobeHz: Float,
  val dragBias: Float,
  val lifeBias: Float,
  val trailBoost: Int,
  val triggersCrackle: Boolean = false,
) {
  STRONTIUM_RED(StrontiumCrimson, RubyScarlet, CharcoalEmber, 0.08f, 0f, 1.0f, 1.0f, 0),
  CALCIUM_ORANGE(CalciumOrange, IronAmber, CharcoalEmber, 0.14f, 0f, 1.0f, 1.04f, 1),
  SODIUM_GOLD(SodiumGold, ChampagneGold, CharcoalEmber, 0.12f, 0f, 0.98f, 1.05f, 1),
  BARIUM_GREEN(BariumEmerald, MintSpark, SodiumGold, 0.06f, 0f, 1.02f, 0.98f, 0),
  COPPER_BLUE(CopperElectricBlue, CopperSapphire, TitaniumCyan, 0.05f, 0f, 1.04f, 0.94f, 0),
  STRONTIUM_COPPER_VIOLET(
    StrontiumCopperViolet,
    OrchidMagenta,
    StrontiumCrimson,
    0.07f,
    0f,
    1.02f,
    0.97f,
    0,
  ),
  MAGNESIUM_WHITE(IncandescentWhite, MagnesiumSilver, TitaniumFlitter, 0.10f, 0f, 1.0f, 0.92f, 1),
  TITANIUM_FLITTER(TitaniumFlitter, MagnesiumSilver, TitaniumCyan, 0.34f, 12f, 0.95f, 1.08f, 2),
  CHARCOAL_IRON(IronAmber, ChampagneGold, CharcoalEmber, 0.56f, 0f, 0.90f, 1.28f, 3),
  ANTIMONY_GLITTER(AntimonyGlitter, SodiumGold, IronAmber, 0.18f, 24f, 1.0f, 1.08f, 1),
  BISMUTH_CRACKLE(
    BismuthCrackle,
    IncandescentWhite,
    IronAmber,
    0.16f,
    28f,
    1.06f,
    0.90f,
    0,
    triggersCrackle = true,
  );

  val primaryArgb: Int
    get() = primaryColor.toArgb()

  val secondaryArgb: Int
    get() = secondaryTint.toArgb()

  val tailArgb: Int
    get() = emberTailColor.toArgb()
}

/** Acoustic and haptic break dynamics profile. */
enum class BreakProfile {
  SOFT_BREAK,
  MEDIUM_BREAK,
  HARD_BREAK,
  SALUTE_REPORT,
  WHISTLE_SCREAMER,
  HUMMER_BUZZ,
  MULTI_BREAK_DISPERSAL,
}

/** Secondary effect layer composed onto the primary shell. */
enum class SecondaryEffect {
  NONE,
  COLOR_TIP_SHIFT,
  GLITTER_STROBE,
  CROSSETTE_SPLIT,
  GHOST_WAVE_DELAY,
  BICOLOR_HEMISPHERE,
}

/** Tertiary finale layer triggered late in the stars' lifecycle. */
enum class TertiaryEffect {
  NONE,
  DRAGON_EGG_CRACKLE,
  TIME_RAIN_DROPS,
  EMBER_SHEDDING,
  MICRO_POP_FINALE,
}

/**
 * Multi-tier procedural shell recipe with randomized Primary, Secondary, and Tertiary knobs plus
 * decoupled BurnableMaterials for every layer.
 */
data class ShellBlueprint(
  // Primary knobs
  val morphology: ShellMorphology,
  val primaryMaterial: BurnableMaterial,
  val scale: Float,
  val starCount: Int,
  val baseSpeedDp: Float,
  val drag: Float,
  val gravityDp: Float,
  val minLifeSec: Float,
  val maxLifeSec: Float,
  val trailSteps: Int,
  val starRadiusDp: Float,
  val tiltXRad: Float,
  val tiltYRad: Float,
  val tiltZRad: Float,
  val ringCount: Int,
  val insertCount: Int,
  val kineticStrength: Float,
  val isMultiSalt: Boolean,

  // Secondary knobs
  val secondaryEffect: SecondaryEffect,
  val secondaryMaterial: BurnableMaterial,
  val pistilLayers: Int, // 0, 1, or 2 concentric inner pistils
  val pistilMaterial: BurnableMaterial,
  val innerPistilMaterial2: BurnableMaterial,
  val strobeFreqHz: Float,
  val ghostSweepSec: Float,

  // Tertiary knobs
  val tertiaryEffect: TertiaryEffect,
  val tertiaryMaterial: BurnableMaterial,
  val tertiaryTriggerRatio: Float,

  // Acoustic & Haptic break profile
  val breakProfile: BreakProfile,
  val hasShimmerWash: Boolean,
)

/**
 * Modular shell generator that randomizes Primary, Secondary, and Tertiary knobs across all 26
 * firework structures and 11 decoupled burnable materials.
 */
object ShellForge {
  private val allMorphologies = ShellMorphology.entries
  private val allMaterials = BurnableMaterial.entries

  private var lastMorphology: ShellMorphology? = null
  private var lastMaterial: BurnableMaterial? = null

  fun randomMaterial(rng: Random, exclude: BurnableMaterial? = null): BurnableMaterial {
    var pick = allMaterials[rng.nextInt(allMaterials.size)]
    if (pick == exclude) {
      pick = allMaterials[(pick.ordinal + 1 + rng.nextInt(allMaterials.size - 1)) % allMaterials.size]
    }
    return pick
  }

  fun generate(
    rng: Random,
    intensityMultiplier: Float = 1f,
    isRapidBarrage: Boolean = false,
    poolLoadRatio: Float = 0f,
  ): ShellBlueprint {
    val morphology = pickMorphology(rng)
    val primaryMat = pickPrimaryMaterial(rng)
    val secondaryMat = randomMaterial(rng, exclude = primaryMat)
    val pistilMat = randomMaterial(rng, exclude = primaryMat)
    val innerPistilMat2 = randomMaterial(rng, exclude = pistilMat)
    val tertiaryMat = randomMaterial(rng, exclude = primaryMat)

    // Dynamically taper density only if rapid-firing or near particle pool cap
    val barrageScale = if (isRapidBarrage) 0.66f else 1.0f
    val loadScale =
      when {
        poolLoadRatio > 0.80f -> 0.45f
        poolLoadRatio > 0.62f -> 0.70f
        else -> 1.0f
      }
    val densityFactor = (barrageScale * loadScale).coerceIn(0.32f, 1.0f)

    val scale =
      (if (isRapidBarrage) rng.nextFloat() * 0.40f + 0.62f else rng.nextFloat() * 0.52f + 0.78f) *
        intensityMultiplier

    // Random 3D Euler orientation knobs for rings and geometric figures
    val tiltX = rng.nextFloat() * 1.30f - 0.65f
    val tiltY = rng.nextFloat() * 1.30f - 0.65f
    val tiltZ = rng.nextFloat() * 6.283185f

    // Material physics modulation so switching burnable material changes real spark behavior
    val matDrag = primaryMat.dragBias
    val matLife = primaryMat.lifeBias
    val matTrailBoost = primaryMat.trailBoost

    val isMultiSalt =
      (morphology == ShellMorphology.PEONY ||
        morphology == ShellMorphology.CHRYSANTHEMUM ||
        morphology == ShellMorphology.DAHLIA ||
        morphology == ShellMorphology.THOUSAND_CHRYSANTHEMUMS ||
        morphology == ShellMorphology.FALLING_LEAVES) && rng.nextFloat() < 0.24f

    // Roll modular Secondary & Tertiary effects independently
    val secondaryEffect = rollSecondaryEffect(rng, morphology)
    val tertiaryEffect = rollTertiaryEffect(rng, morphology, primaryMat, isRapidBarrage)
    val pistilLayers = rollPistilLayers(rng, morphology, isRapidBarrage)

    val baseStrobe =
      when {
        secondaryEffect == SecondaryEffect.GLITTER_STROBE -> rng.nextFloat() * 14f + 14f
        primaryMat.intrinsicStrobeHz > 0f -> primaryMat.intrinsicStrobeHz * (0.85f + rng.nextFloat() * 0.35f)
        else -> 0f
      }

    val ghostSweepSec =
      if (morphology == ShellMorphology.GHOST_SHELL || secondaryEffect == SecondaryEffect.GHOST_WAVE_DELAY) {
        rng.nextFloat() * 0.45f + 0.35f
      } else {
        0f
      }

    val tertiaryTriggerRatio = rng.nextFloat() * 0.16f + 0.68f

    return when (morphology) {
      ShellMorphology.PEONY ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(65, 130), densityFactor, 32),
          baseSpeedDp = rng.nextFloat() * 95f + 220f,
          drag = (rng.nextFloat() * 0.55f + 1.65f) * matDrag,
          gravityDp = rng.nextFloat() * 35f + 95f,
          minLifeSec = 1.00f * matLife,
          maxLifeSec = 1.80f * matLife,
          trailSteps = (3 + matTrailBoost).coerceAtMost(9),
          starRadiusDp = rng.nextFloat() * 1.1f + 2.2f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = isMultiSalt,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = pistilLayers,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = ghostSweepSec,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = if (scale > 1.0f) BreakProfile.HARD_BREAK else BreakProfile.MEDIUM_BREAK,
          hasShimmerWash = primaryMat == BurnableMaterial.CHARCOAL_IRON || primaryMat == BurnableMaterial.TITANIUM_FLITTER,
        )

      ShellMorphology.CHRYSANTHEMUM ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(70, 140), densityFactor, 36),
          baseSpeedDp = rng.nextFloat() * 100f + 245f,
          drag = (rng.nextFloat() * 0.50f + 1.38f) * matDrag,
          gravityDp = rng.nextFloat() * 35f + 115f,
          minLifeSec = 1.30f * matLife,
          maxLifeSec = 2.15f * matLife,
          trailSteps = (7 + matTrailBoost).coerceAtMost(10),
          starRadiusDp = rng.nextFloat() * 0.9f + 2.1f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = isMultiSalt,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = pistilLayers,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = ghostSweepSec,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.HARD_BREAK,
          hasShimmerWash = true,
        )

      ShellMorphology.DAHLIA ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale * 1.12f,
          starCount = scaledCount(rng.nextInt(24, 52), densityFactor, 16),
          baseSpeedDp = rng.nextFloat() * 90f + 265f,
          drag = (rng.nextFloat() * 0.35f + 1.15f) * matDrag,
          gravityDp = rng.nextFloat() * 30f + 100f,
          minLifeSec = 1.45f * matLife,
          maxLifeSec = 2.25f * matLife,
          trailSteps = (4 + matTrailBoost).coerceAtMost(8),
          starRadiusDp = rng.nextFloat() * 1.5f + 3.6f, // Oversized intensely bright stars
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = isMultiSalt,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = pistilLayers,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = ghostSweepSec,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.HARD_BREAK,
          hasShimmerWash = false,
        )

      ShellMorphology.SPIDER ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale * 1.08f,
          starCount = scaledCount(rng.nextInt(32, 76), densityFactor, 20),
          baseSpeedDp = rng.nextFloat() * 115f + 320f, // High-velocity straight legs
          drag = (rng.nextFloat() * 0.28f + 0.68f) * matDrag,
          gravityDp = rng.nextFloat() * 20f + 42f, // Almost zero droop
          minLifeSec = 0.85f * matLife,
          maxLifeSec = 1.45f * matLife,
          trailSteps = 10,
          starRadiusDp = rng.nextFloat() * 0.9f + 2.2f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = pistilLayers.coerceAtMost(1),
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = ghostSweepSec,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.HARD_BREAK,
          hasShimmerWash = true,
        )

      ShellMorphology.HALF_AND_HALF_BICOLOR ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(74, 130), densityFactor, 38),
          baseSpeedDp = rng.nextFloat() * 90f + 235f,
          drag = (rng.nextFloat() * 0.45f + 1.50f) * matDrag,
          gravityDp = rng.nextFloat() * 30f + 108f,
          minLifeSec = 1.15f * matLife,
          maxLifeSec = 1.90f * matLife,
          trailSteps = (5 + matTrailBoost).coerceAtMost(9),
          starRadiusDp = rng.nextFloat() * 0.9f + 2.4f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = SecondaryEffect.BICOLOR_HEMISPHERE,
          secondaryMaterial = secondaryMat,
          pistilLayers = pistilLayers,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = ghostSweepSec,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.MEDIUM_BREAK,
          hasShimmerWash = false,
        )

      ShellMorphology.DOUBLE_CHRYSANTHEMUM ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale * 1.06f,
          starCount = scaledCount(rng.nextInt(76, 132), densityFactor, 40),
          baseSpeedDp = rng.nextFloat() * 90f + 255f,
          drag = (rng.nextFloat() * 0.40f + 1.42f) * matDrag,
          gravityDp = rng.nextFloat() * 30f + 115f,
          minLifeSec = 1.35f * matLife,
          maxLifeSec = 2.25f * matLife,
          trailSteps = (8 + matTrailBoost).coerceAtMost(10),
          starRadiusDp = rng.nextFloat() * 0.8f + 2.2f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = SecondaryEffect.COLOR_TIP_SHIFT,
          secondaryMaterial = secondaryMat,
          pistilLayers = if (rng.nextFloat() < 0.45f) 2 else 1, // Double or Triple Warimono!
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = ghostSweepSec,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.HARD_BREAK,
          hasShimmerWash = true,
        )

      ShellMorphology.WILLOW ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(58, 118), densityFactor, 32),
          baseSpeedDp = rng.nextFloat() * 75f + 185f,
          drag = (rng.nextFloat() * 0.40f + 1.08f) * matDrag,
          gravityDp = rng.nextFloat() * 45f + 185f,
          minLifeSec = 2.10f * matLife,
          maxLifeSec = 3.25f * matLife,
          trailSteps = 10,
          starRadiusDp = rng.nextFloat() * 0.8f + 1.9f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = pistilLayers.coerceAtMost(1),
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = ghostSweepSec,
          tertiaryEffect =
            if (tertiaryEffect == TertiaryEffect.NONE) TertiaryEffect.EMBER_SHEDDING
            else tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.SOFT_BREAK,
          hasShimmerWash = true,
        )

      ShellMorphology.BROCADE_CROWN ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale * 1.06f,
          starCount = scaledCount(rng.nextInt(64, 128), densityFactor, 34),
          baseSpeedDp = rng.nextFloat() * 90f + 235f,
          drag = (rng.nextFloat() * 0.35f + 1.15f) * matDrag,
          gravityDp = rng.nextFloat() * 40f + 150f,
          minLifeSec = 1.90f * matLife,
          maxLifeSec = 2.85f * matLife,
          trailSteps = 10,
          starRadiusDp = rng.nextFloat() * 0.9f + 2.4f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = SecondaryEffect.GLITTER_STROBE,
          secondaryMaterial = secondaryMat,
          pistilLayers = pistilLayers.coerceAtMost(1),
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = rng.nextFloat() * 10f + 14f,
          ghostSweepSec = 0f,
          tertiaryEffect = TertiaryEffect.EMBER_SHEDDING,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.HARD_BREAK,
          hasShimmerWash = true,
        )

      ShellMorphology.KAMURO ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale * 1.08f,
          starCount = scaledCount(rng.nextInt(88, 156), densityFactor, 44), // Ultra-dense curtain
          baseSpeedDp = rng.nextFloat() * 75f + 205f,
          drag = (rng.nextFloat() * 0.35f + 0.95f) * matDrag,
          gravityDp = rng.nextFloat() * 45f + 215f, // Deep weeping curtain fall
          minLifeSec = 2.45f * matLife,
          maxLifeSec = 3.55f * matLife,
          trailSteps = 10,
          starRadiusDp = rng.nextFloat() * 0.7f + 1.85f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = 0,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = if (baseStrobe > 0f) baseStrobe else 10f,
          ghostSweepSec = 0f,
          tertiaryEffect = TertiaryEffect.EMBER_SHEDDING,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.HARD_BREAK,
          hasShimmerWash = true,
        )

      ShellMorphology.HORSETAIL ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(46, 110), densityFactor, 26),
          baseSpeedDp = rng.nextFloat() * 45f + 52f, // Weak outward burst -> tight plunging waterfall
          drag = (rng.nextFloat() * 0.35f + 0.85f) * matDrag,
          gravityDp = rng.nextFloat() * 55f + 245f,
          minLifeSec = 2.00f * matLife,
          maxLifeSec = 3.15f * matLife,
          trailSteps = 10,
          starRadiusDp = rng.nextFloat() * 0.8f + 2.0f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = 0,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = 0f,
          tertiaryEffect = TertiaryEffect.EMBER_SHEDDING,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.SOFT_BREAK,
          hasShimmerWash = true,
        )

      // Palm: wide randomized knob from 6 up to 64 arching comets (4x expanded cap) with any element!
      ShellMorphology.PALM ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(6, 65), densityFactor, 6),
          baseSpeedDp = rng.nextFloat() * 95f + 235f,
          drag = (rng.nextFloat() * 0.35f + 0.88f) * matDrag,
          gravityDp = rng.nextFloat() * 50f + 165f,
          minLifeSec = 1.35f * matLife,
          maxLifeSec = 2.25f * matLife,
          trailSteps = 10,
          starRadiusDp = rng.nextFloat() * 1.1f + 3.0f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = rng.nextFloat() * 0.25f + 0.12f, // Upward frond lift knob
          isMultiSalt = rng.nextFloat() < 0.15f,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = pistilLayers.coerceAtMost(1),
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = 0f,
          tertiaryEffect =
            if (tertiaryEffect == TertiaryEffect.NONE) TertiaryEffect.EMBER_SHEDDING
            else tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.MEDIUM_BREAK,
          hasShimmerWash = true,
        )

      ShellMorphology.FISH_SWIMMERS ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(28, 72), densityFactor, 18),
          baseSpeedDp = rng.nextFloat() * 70f + 145f,
          drag = (rng.nextFloat() * 0.30f + 0.90f) * matDrag,
          gravityDp = rng.nextFloat() * 25f + 45f,
          minLifeSec = 1.20f * matLife,
          maxLifeSec = 2.05f * matLife,
          trailSteps = 8,
          starRadiusDp = rng.nextFloat() * 0.8f + 2.0f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = rng.nextFloat() * 240f + 260f, // Erratic swimming curl acceleration
          isMultiSalt = rng.nextFloat() < 0.25f,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = 0,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = 0f,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.WHISTLE_SCREAMER,
          hasShimmerWash = false,
        )

      ShellMorphology.BEES_TOURBILLIONS ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(24, 60), densityFactor, 16),
          baseSpeedDp = rng.nextFloat() * 75f + 160f,
          drag = (rng.nextFloat() * 0.30f + 0.95f) * matDrag,
          gravityDp = rng.nextFloat() * 25f + 55f,
          minLifeSec = 1.25f * matLife,
          maxLifeSec = 2.15f * matLife,
          trailSteps = 9,
          starRadiusDp = rng.nextFloat() * 0.8f + 2.1f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = rng.nextFloat() * 260f + 320f, // Helical buzzing spiral acceleration
          isMultiSalt = rng.nextFloat() < 0.20f,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = 0,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = 0f,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.HUMMER_BUZZ,
          hasShimmerWash = false,
        )

      ShellMorphology.FALLING_LEAVES ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(40, 96), densityFactor, 24),
          baseSpeedDp = rng.nextFloat() * 65f + 125f,
          drag = (rng.nextFloat() * 0.80f + 2.60f) * matDrag, // Very high drag -> airy float
          gravityDp = rng.nextFloat() * 30f + 78f,
          minLifeSec = 2.10f * matLife,
          maxLifeSec = 3.40f * matLife,
          trailSteps = 3,
          starRadiusDp = rng.nextFloat() * 0.9f + 2.5f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = rng.nextFloat() * 65f + 75f, // Gentle side-to-side leaf flutter
          isMultiSalt = isMultiSalt || rng.nextFloat() < 0.40f,
          secondaryEffect = SecondaryEffect.GLITTER_STROBE,
          secondaryMaterial = secondaryMat,
          pistilLayers = 0,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = rng.nextFloat() * 8f + 6f,
          ghostSweepSec = 0f,
          tertiaryEffect = TertiaryEffect.NONE,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.SOFT_BREAK,
          hasShimmerWash = false,
        )

      ShellMorphology.SPINNER_PINWHEEL ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(44, 108), densityFactor, 26),
          baseSpeedDp = rng.nextFloat() * 85f + 195f,
          drag = (rng.nextFloat() * 0.35f + 1.15f) * matDrag,
          gravityDp = rng.nextFloat() * 25f + 68f,
          minLifeSec = 1.25f * matLife,
          maxLifeSec = 2.00f * matLife,
          trailSteps = 9,
          starRadiusDp = rng.nextFloat() * 0.8f + 2.2f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = rng.nextInt(3, 8), // 3–7 spiral pinwheel arms
          insertCount = 0,
          kineticStrength = (if (rng.nextBoolean()) 1f else -1f) * (rng.nextFloat() * 2.4f + 2.2f),
          isMultiSalt = false,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = pistilLayers.coerceAtMost(1),
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = 0f,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.HUMMER_BUZZ,
          hasShimmerWash = false,
        )

      ShellMorphology.SATURN_RING ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(48, 96), densityFactor, 28),
          baseSpeedDp = rng.nextFloat() * 80f + 240f,
          drag = (rng.nextFloat() * 0.40f + 1.48f) * matDrag,
          gravityDp = rng.nextFloat() * 25f + 102f,
          minLifeSec = 1.25f * matLife,
          maxLifeSec = 2.00f * matLife,
          trailSteps = (6 + matTrailBoost).coerceAtMost(9),
          starRadiusDp = rng.nextFloat() * 0.8f + 2.3f,
          tiltXRad = rng.nextFloat() * 1.10f + 0.32f,
          tiltYRad = rng.nextFloat() * 1.60f - 0.80f,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = 1,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = ghostSweepSec,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.MEDIUM_BREAK,
          hasShimmerWash = false,
        )

      ShellMorphology.DOUBLE_RING_ATOMIC ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(42, 76), densityFactor, 24), // Per ring
          baseSpeedDp = rng.nextFloat() * 75f + 240f,
          drag = (rng.nextFloat() * 0.35f + 1.45f) * matDrag,
          gravityDp = rng.nextFloat() * 25f + 98f,
          minLifeSec = 1.25f * matLife,
          maxLifeSec = 2.00f * matLife,
          trailSteps = (5 + matTrailBoost).coerceAtMost(8),
          starRadiusDp = rng.nextFloat() * 0.8f + 2.2f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = if (rng.nextFloat() < 0.45f) 3 else 2, // 2 or 3 intersecting atomic rings
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = 1,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = 0f,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.MEDIUM_BREAK,
          hasShimmerWash = false,
        )

      ShellMorphology.HEART_PATTERN,
      ShellMorphology.STAR_PATTERN,
      ShellMorphology.BOWTIE_FARFALLE,
      ShellMorphology.BUTTERFLY_PATTERN,
      ShellMorphology.SMILEY_PATTERN,
      ShellMorphology.CLOVER_PATTERN ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(48, 96), densityFactor, 32),
          baseSpeedDp = rng.nextFloat() * 70f + 215f,
          drag = (rng.nextFloat() * 0.30f + 1.55f) * matDrag,
          gravityDp = rng.nextFloat() * 22f + 76f, // Gentle gravity keeps figure crisp
          minLifeSec = 1.25f * matLife,
          maxLifeSec = 1.95f * matLife,
          trailSteps = (4 + matTrailBoost).coerceAtMost(7),
          starRadiusDp = rng.nextFloat() * 0.8f + 2.4f,
          tiltXRad = rng.nextFloat() * 0.72f - 0.36f, // Readable 3D tilt
          tiltYRad = rng.nextFloat() * 0.72f - 0.36f,
          tiltZRad = rng.nextFloat() * 0.65f - 0.325f,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = if (morphology == ShellMorphology.SMILEY_PATTERN) 0 else pistilLayers.coerceAtMost(1),
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = ghostSweepSec,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.MEDIUM_BREAK,
          hasShimmerWash = false,
        )

      ShellMorphology.CROSSETTE ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(14, 34), densityFactor, 10),
          baseSpeedDp = rng.nextFloat() * 80f + 235f,
          drag = 1.05f * matDrag,
          gravityDp = 122f,
          minLifeSec = 0.62f * matLife,
          maxLifeSec = 0.92f * matLife,
          trailSteps = 8,
          starRadiusDp = 3.1f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = SecondaryEffect.CROSSETTE_SPLIT,
          secondaryMaterial = secondaryMat,
          pistilLayers = 0,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = 0f,
          ghostSweepSec = 0f,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = 0.78f,
          breakProfile = BreakProfile.MEDIUM_BREAK,
          hasShimmerWash = false,
        )

      ShellMorphology.STUTATA_MULTI_BREAK ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(26, 48), densityFactor, 16), // Dispersal ring + inserts
          baseSpeedDp = rng.nextFloat() * 70f + 190f,
          drag = 1.40f,
          gravityDp = 115f,
          minLifeSec = 0.75f,
          maxLifeSec = 1.25f,
          trailSteps = 5,
          starRadiusDp = 2.2f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = if (isRapidBarrage) rng.nextInt(3, 5) else rng.nextInt(4, 8),
          kineticStrength = 0f,
          isMultiSalt = rng.nextFloat() < 0.55f,
          secondaryEffect = secondaryEffect,
          secondaryMaterial = secondaryMat,
          pistilLayers = 0,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = 0f,
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.MULTI_BREAK_DISPERSAL,
          hasShimmerWash = false,
        )

      ShellMorphology.THOUSAND_CHRYSANTHEMUMS ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(16, 26), densityFactor, 10), // Stars per micro-bloom
          baseSpeedDp = rng.nextFloat() * 85f + 225f,
          drag = 1.55f,
          gravityDp = 110f,
          minLifeSec = 0.80f,
          maxLifeSec = 1.35f,
          trailSteps = 5,
          starRadiusDp = 1.9f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = if (isRapidBarrage) rng.nextInt(7, 11) else rng.nextInt(11, 20),
          kineticStrength = 0f,
          isMultiSalt = isMultiSalt || rng.nextFloat() < 0.60f,
          secondaryEffect = SecondaryEffect.NONE,
          secondaryMaterial = secondaryMat,
          pistilLayers = 0,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = 0f,
          tertiaryEffect = TertiaryEffect.NONE,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.MULTI_BREAK_DISPERSAL,
          hasShimmerWash = false,
        )

      ShellMorphology.TIME_RAIN ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(54, 112), densityFactor, 30),
          baseSpeedDp = rng.nextFloat() * 80f + 205f,
          drag = 1.30f * matDrag,
          gravityDp = rng.nextFloat() * 40f + 165f,
          minLifeSec = 1.40f * matLife,
          maxLifeSec = 2.40f * matLife,
          trailSteps = 7,
          starRadiusDp = 2.1f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = SecondaryEffect.GHOST_WAVE_DELAY,
          secondaryMaterial = secondaryMat,
          pistilLayers = 0,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = 20f,
          ghostSweepSec = 0.55f,
          tertiaryEffect = TertiaryEffect.TIME_RAIN_DROPS,
          tertiaryMaterial = BurnableMaterial.BISMUTH_CRACKLE,
          tertiaryTriggerRatio = 0.65f,
          breakProfile = BreakProfile.SOFT_BREAK,
          hasShimmerWash = true,
        )

      ShellMorphology.GHOST_SHELL ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial = primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(76, 136), densityFactor, 40),
          baseSpeedDp = rng.nextFloat() * 85f + 235f,
          drag = 1.48f * matDrag,
          gravityDp = 104f,
          minLifeSec = 1.25f * matLife,
          maxLifeSec = 1.85f * matLife,
          trailSteps = 5,
          starRadiusDp = 2.6f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = SecondaryEffect.GHOST_WAVE_DELAY,
          secondaryMaterial = secondaryMat,
          pistilLayers = 0,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = baseStrobe,
          ghostSweepSec = rng.nextFloat() * 0.35f + 0.42f, // Sweeping wave duration across sphere
          tertiaryEffect = tertiaryEffect,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = tertiaryTriggerRatio,
          breakProfile = BreakProfile.SOFT_BREAK,
          hasShimmerWash = false,
        )

      ShellMorphology.CRACKLE_CLOUD ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial =
            if (rng.nextFloat() < 0.45f) BurnableMaterial.BISMUTH_CRACKLE else primaryMat,
          scale = scale,
          starCount = scaledCount(rng.nextInt(52, 100), densityFactor, 28),
          baseSpeedDp = rng.nextFloat() * 90f + 225f,
          drag = 1.60f * matDrag,
          gravityDp = 120f,
          minLifeSec = 0.85f * matLife,
          maxLifeSec = 1.45f * matLife,
          trailSteps = 5,
          starRadiusDp = 2.3f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = SecondaryEffect.GLITTER_STROBE,
          secondaryMaterial = secondaryMat,
          pistilLayers = 0,
          pistilMaterial = pistilMat,
          innerPistilMaterial2 = innerPistilMat2,
          strobeFreqHz = 26f,
          ghostSweepSec = 0f,
          tertiaryEffect = TertiaryEffect.DRAGON_EGG_CRACKLE,
          tertiaryMaterial = tertiaryMat,
          tertiaryTriggerRatio = 0.72f,
          breakProfile = BreakProfile.MEDIUM_BREAK,
          hasShimmerWash = false,
        )

      ShellMorphology.SALUTE_REPORT ->
        ShellBlueprint(
          morphology = morphology,
          primaryMaterial =
            if (rng.nextFloat() < 0.72f) BurnableMaterial.MAGNESIUM_WHITE else primaryMat,
          scale = scale * 1.15f,
          starCount = scaledCount(rng.nextInt(32, 64), densityFactor, 18),
          baseSpeedDp = rng.nextFloat() * 110f + 275f,
          drag = 2.65f,
          gravityDp = 95f,
          minLifeSec = 0.28f,
          maxLifeSec = 0.62f,
          trailSteps = 4,
          starRadiusDp = 2.8f,
          tiltXRad = tiltX,
          tiltYRad = tiltY,
          tiltZRad = tiltZ,
          ringCount = 1,
          insertCount = 0,
          kineticStrength = 0f,
          isMultiSalt = false,
          secondaryEffect = SecondaryEffect.NONE,
          secondaryMaterial = BurnableMaterial.TITANIUM_FLITTER,
          pistilLayers = 0,
          pistilMaterial = BurnableMaterial.MAGNESIUM_WHITE,
          innerPistilMaterial2 = BurnableMaterial.TITANIUM_FLITTER,
          strobeFreqHz = 32f,
          ghostSweepSec = 0f,
          tertiaryEffect = TertiaryEffect.DRAGON_EGG_CRACKLE,
          tertiaryMaterial = BurnableMaterial.TITANIUM_FLITTER,
          tertiaryTriggerRatio = 0.55f,
          breakProfile = BreakProfile.SALUTE_REPORT,
          hasShimmerWash = false,
        )
    }
  }

  private fun pickMorphology(rng: Random): ShellMorphology {
    var pick = allMorphologies[rng.nextInt(allMorphologies.size)]
    if (pick == lastMorphology) {
      pick = allMorphologies[(pick.ordinal + 1 + rng.nextInt(allMorphologies.size - 1)) % allMorphologies.size]
    }
    lastMorphology = pick
    return pick
  }

  private fun pickPrimaryMaterial(rng: Random): BurnableMaterial {
    var pick = allMaterials[rng.nextInt(allMaterials.size)]
    if (pick == lastMaterial) {
      pick = allMaterials[(pick.ordinal + 1 + rng.nextInt(allMaterials.size - 1)) % allMaterials.size]
    }
    lastMaterial = pick
    return pick
  }

  private fun rollSecondaryEffect(rng: Random, morphology: ShellMorphology): SecondaryEffect {
    val roll = rng.nextFloat()
    return when {
      roll < 0.30f -> SecondaryEffect.COLOR_TIP_SHIFT
      roll < 0.58f -> SecondaryEffect.GLITTER_STROBE
      roll < 0.70f &&
        (morphology == ShellMorphology.PEONY ||
          morphology == ShellMorphology.CHRYSANTHEMUM ||
          morphology == ShellMorphology.DAHLIA) -> SecondaryEffect.BICOLOR_HEMISPHERE
      roll < 0.78f &&
        (morphology == ShellMorphology.PEONY || morphology == ShellMorphology.CHRYSANTHEMUM) ->
        SecondaryEffect.GHOST_WAVE_DELAY
      else -> SecondaryEffect.NONE
    }
  }

  private fun rollTertiaryEffect(
    rng: Random,
    morphology: ShellMorphology,
    material: BurnableMaterial,
    isRapidBarrage: Boolean,
  ): TertiaryEffect {
    if (material.triggersCrackle) return TertiaryEffect.DRAGON_EGG_CRACKLE
    if (material.shedEmberChance >= 0.34f && rng.nextFloat() < 0.55f) {
      return TertiaryEffect.EMBER_SHEDDING
    }
    val roll = rng.nextFloat()
    return when {
      roll < 0.24f && !isRapidBarrage -> TertiaryEffect.DRAGON_EGG_CRACKLE
      roll < 0.42f -> TertiaryEffect.EMBER_SHEDDING
      roll < 0.54f && !isRapidBarrage -> TertiaryEffect.TIME_RAIN_DROPS
      roll < 0.64f && !isRapidBarrage && morphology != ShellMorphology.HORSETAIL ->
        TertiaryEffect.MICRO_POP_FINALE
      else -> TertiaryEffect.NONE
    }
  }

  private fun rollPistilLayers(
    rng: Random,
    morphology: ShellMorphology,
    isRapidBarrage: Boolean,
  ): Int {
    if (isRapidBarrage) return 0
    return when (morphology) {
      ShellMorphology.PEONY,
      ShellMorphology.CHRYSANTHEMUM,
      ShellMorphology.DAHLIA,
      ShellMorphology.HALF_AND_HALF_BICOLOR -> {
        val r = rng.nextFloat()
        when {
          r < 0.14f -> 2 // Triple-layer Warimono core!
          r < 0.52f -> 1
          else -> 0
        }
      }
      ShellMorphology.PALM,
      ShellMorphology.SPIDER,
      ShellMorphology.WILLOW,
      ShellMorphology.BROCADE_CROWN,
      ShellMorphology.SPINNER_PINWHEEL -> if (rng.nextFloat() < 0.32f) 1 else 0
      else -> 0
    }
  }

  private fun scaledCount(raw: Int, factor: Float, minVal: Int): Int =
    (raw * factor).toInt().coerceAtLeast(minVal)
}
