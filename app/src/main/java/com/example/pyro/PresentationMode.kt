package com.example.pyro

/**
 * Unified audio + visual presentation style for Pyro.
 *
 * - [LUMINOUS_OLED]: Pyro's signature high-contrast additive luminous particles, smooth glowing
 *   vector aircraft silhouettes, and realistic 44.1 kHz 3D lakefront pyrotechnic acoustics.
 * - [RETRO_8BIT]: Crisp grid-snapped arcade explosions, blocky retro aircraft pixel sprites,
 *   NES/Game Boy palette quantization, and authentic 8-bit LFSR/pulse/triangle chiptune audio.
 * - [RETRO_16BIT]: Hi-bit SNES/Genesis multi-shaded pixel sprites, ordered Bayer dithered bursts,
 *   rich 32-color palette, and authentic YM2612 FM + SPC700 warm arcade sound synthesis.
 * - [PIXEL_ALCHEMY]: Noita-inspired "Falling Everything" cellular pixel simulation where powders,
 *   density-stratified liquids, gases, fire, chemical reactions, and aircraft wakes interact live.
 */
enum class PresentationMode {
  LUMINOUS_OLED,
  RETRO_8BIT,
  RETRO_16BIT,
  PIXEL_ALCHEMY;

  fun next(): PresentationMode =
    when (this) {
      LUMINOUS_OLED -> RETRO_8BIT
      RETRO_8BIT -> RETRO_16BIT
      RETRO_16BIT -> PIXEL_ALCHEMY
      PIXEL_ALCHEMY -> LUMINOUS_OLED
    }
}

/** Four screen corner touch points reserved for dedicated special events. */
enum class ScreenCorner {
  TOP_LEFT,
  TOP_RIGHT,
  BOTTOM_LEFT,
  BOTTOM_RIGHT,
}

/**
 * Hit-testing utility for Pyro's four corner event zones.
 * Uses generous corner target dimensions (>= 72 dp) that stay comfortable in portrait & landscape.
 */
object CornerTriggerDetector {
  const val CORNER_HIT_SIZE_DP = 76f

  /** Returns the [ScreenCorner] containing `(x, y)`, or `null` if inside the main sky field. */
  fun detectCorner(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    cornerSizePx: Float,
  ): ScreenCorner? {
    if (width <= 1f || height <= 1f) return null
    val effectiveSize = cornerSizePx.coerceAtMost(minOf(width, height) * 0.28f)
    val isLeft = x <= effectiveSize
    val isRight = x >= width - effectiveSize
    val isTop = y <= effectiveSize
    val isBottom = y >= height - effectiveSize

    return when {
      isTop && isLeft -> ScreenCorner.TOP_LEFT
      isTop && isRight -> ScreenCorner.TOP_RIGHT
      isBottom && isLeft -> ScreenCorner.BOTTOM_LEFT
      isBottom && isRight -> ScreenCorner.BOTTOM_RIGHT
      else -> null
    }
  }

  /**
   * Returns whether [corner] currently has a bound special event for [mode].
   * Unassigned corners pass touches straight through to the sky canvas so there are no dead zones.
   */
  fun isCornerAssigned(
    corner: ScreenCorner,
    mode: PresentationMode = PresentationMode.LUMINOUS_OLED,
  ): Boolean =
    when (corner) {
      ScreenCorner.TOP_RIGHT,
      ScreenCorner.BOTTOM_RIGHT -> true
      ScreenCorner.TOP_LEFT -> mode == PresentationMode.PIXEL_ALCHEMY
      ScreenCorner.BOTTOM_LEFT -> false
    }
}
