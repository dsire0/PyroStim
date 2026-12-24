package com.example.pyro

/** Acoustic sparkle texture derived from a shell's burnable material and morphology. */
enum class MaterialAcousticTexture {
  CLEAN_SALT,
  METALLIC_FLITTER,
  CHARCOAL_CURTAIN,
  STROBE_SHIMMER,
  CRACKLE_PRIMED,
}

/** Optional kinetic acoustic layer layered onto the primary shell break. */
enum class KineticAcousticLayer {
  NONE,
  WHISTLE_SWARM,
  HUMMER_SPIN,
  LEAF_FLUTTER,
  GHOST_WHOOSH,
}

/**
 * Continuous physical acoustic and haptic signature computed directly from a ShellBlueprint's
 * randomized modular knobs. Rebalanced so tiny shells sound crisp and distant over the lake,
 * typical medium shells sound full and weighty, and giant high-energy shells thunder deeply.
 */
data class AcousticSignature(
  val shellMass: Float, // 0..1 normalized physical mass (drives inverse pitch & bass weight)
  val burstVelocity: Float, // 0..1 normalized outward break speed
  val breakEnergy: Float, // 0..1 overall explosive energy (Small Aerial -> Medium Boom -> Heavy Boom)
  val trailDensity: Float, // 0..1 intensity of metallic flitter / charcoal rain wash
  val materialTexture: MaterialAcousticTexture,
  val kineticLayer: KineticAcousticLayer,
  val isSalute: Boolean,
  val isSoftBreak: Boolean,
  val subShellCount: Int,
) {
  companion object {
    fun fromBlueprint(bp: ShellBlueprint): AcousticSignature {
      val isSalute = bp.morphology == ShellMorphology.SALUTE_REPORT

      val ringMult = if (bp.morphology == ShellMorphology.DOUBLE_RING_ATOMIC) bp.ringCount else 1
      val pistilBonus = bp.pistilLayers * 30
      val insertBonus =
        when (bp.morphology) {
          ShellMorphology.STUTATA_MULTI_BREAK -> bp.insertCount * 12
          ShellMorphology.THOUSAND_CHRYSANTHEMUMS -> bp.insertCount * 5
          else -> 0
        }
      val effectiveStars = (bp.starCount * ringMult + pistilBonus + insertBonus).toFloat()

      // Physical shell mass: 6-comet Palm (~0.15) -> typical Peony (~0.56) -> 64-Palm/Kamuro (~0.96)
      val starNorm = (effectiveStars / 110f).coerceIn(0.05f, 1.15f)
      val sizeNorm = (bp.scale * bp.scale * (bp.starRadiusDp / 2.3f)).coerceIn(0.35f, 1.45f)
      val shellMass =
        if (isSalute) {
          (0.90f + bp.scale * 0.08f).coerceIn(0.88f, 1.0f)
        } else {
          (starNorm * 0.58f + (sizeNorm - 0.25f) * 0.42f).coerceIn(0.08f, 1.0f)
        }

      // Outward break velocity: Horsetail/Falling Leaves (~0.15) -> Peony (~0.62) -> Spider/Salute (~0.95)
      val effectiveSpeed = bp.baseSpeedDp * bp.scale
      val burstVelocity = ((effectiveSpeed - 48f) / 310f).coerceIn(0.06f, 1.0f)

      // Reserve soft sky puffs strictly for genuinely low-velocity soft openings
      val isSoftBreak =
        bp.morphology == ShellMorphology.HORSETAIL ||
          bp.morphology == ShellMorphology.FALLING_LEAVES ||
          bp.morphology == ShellMorphology.GHOST_SHELL ||
          bp.morphology == ShellMorphology.TIME_RAIN ||
          bp.morphology == ShellMorphology.STUTATA_MULTI_BREAK ||
          bp.morphology == ShellMorphology.THOUSAND_CHRYSANTHEMUMS

      // Rebalanced energy curve so medium shells sit squarely in full aerial boom range (0.45..0.75)
      val rawEnergy =
        burstVelocity * 0.50f + shellMass * 0.48f + (bp.pistilLayers * 0.09f)
      val breakEnergy =
        when {
          isSalute -> 1.0f
          bp.morphology == ShellMorphology.FALLING_LEAVES -> (rawEnergy * 0.36f).coerceIn(0.08f, 0.26f)
          bp.morphology == ShellMorphology.HORSETAIL -> (rawEnergy * 0.46f).coerceIn(0.14f, 0.38f)
          bp.morphology == ShellMorphology.GHOST_SHELL -> (rawEnergy * 0.50f).coerceIn(0.16f, 0.42f)
          bp.morphology == ShellMorphology.STUTATA_MULTI_BREAK ||
            bp.morphology == ShellMorphology.THOUSAND_CHRYSANTHEMUMS ->
            (rawEnergy * 0.56f).coerceIn(0.20f, 0.48f)
          bp.morphology == ShellMorphology.WILLOW -> (rawEnergy * 0.80f).coerceIn(0.28f, 0.78f)
          else -> rawEnergy.coerceIn(0.12f, 1.0f)
        }

      val materialTexture =
        when {
          bp.primaryMaterial == BurnableMaterial.TITANIUM_FLITTER ||
            bp.primaryMaterial == BurnableMaterial.MAGNESIUM_WHITE ->
            MaterialAcousticTexture.METALLIC_FLITTER
          bp.primaryMaterial == BurnableMaterial.CHARCOAL_IRON ->
            MaterialAcousticTexture.CHARCOAL_CURTAIN
          bp.primaryMaterial == BurnableMaterial.BISMUTH_CRACKLE ->
            MaterialAcousticTexture.CRACKLE_PRIMED
          bp.primaryMaterial == BurnableMaterial.ANTIMONY_GLITTER || bp.strobeFreqHz >= 18f ->
            MaterialAcousticTexture.STROBE_SHIMMER
          bp.morphology == ShellMorphology.WILLOW ||
            bp.morphology == ShellMorphology.KAMURO ||
            bp.morphology == ShellMorphology.BROCADE_CROWN ||
            bp.morphology == ShellMorphology.HORSETAIL ->
            MaterialAcousticTexture.CHARCOAL_CURTAIN
          else -> MaterialAcousticTexture.CLEAN_SALT
        }

      val trailDensity =
        ((bp.trailSteps / 10f) * 0.42f + shellMass * 0.58f).coerceIn(0.10f, 1.0f)

      val kineticLayer =
        when (bp.morphology) {
          ShellMorphology.FISH_SWIMMERS -> KineticAcousticLayer.WHISTLE_SWARM
          ShellMorphology.BEES_TOURBILLIONS,
          ShellMorphology.SPINNER_PINWHEEL -> KineticAcousticLayer.HUMMER_SPIN
          ShellMorphology.FALLING_LEAVES -> KineticAcousticLayer.LEAF_FLUTTER
          ShellMorphology.GHOST_SHELL -> KineticAcousticLayer.GHOST_WHOOSH
          else -> KineticAcousticLayer.NONE
        }

      return AcousticSignature(
        shellMass = shellMass,
        burstVelocity = burstVelocity,
        breakEnergy = breakEnergy,
        trailDensity = trailDensity,
        materialTexture = materialTexture,
        kineticLayer = kineticLayer,
        isSalute = isSalute,
        isSoftBreak = isSoftBreak,
        subShellCount = bp.insertCount,
      )
    }
  }
}
