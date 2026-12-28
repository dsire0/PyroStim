package com.example.pyro

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Brand-new dedicated 16-bit SNES / Sega Genesis hi-bit arcade pixel-art renderer for
 * [PresentationMode.RETRO_16BIT].
 *
 * Distinct from both 8-Bit Retro and Luminous OLED:
 * - Finer hi-bit pixel grid (2x resolution of 8-bit) with pure #000000 OLED sky preserved
 * - RGB555 15-bit color quantization with rich 3-tone shading (highlight -> midtone -> deep shade)
 * - Ordered checkerboard / Bayer dithered explosion glows & concentric 16-bit blast rings
 * - Multi-tone shaded 16-bit aircraft & helicopter sprites with glass canopies & spinning rotor discs
 */
object Retro16BitRenderer {
  private val aircraft3D = Aircraft3DRenderer()
  private val COLOR_HIGHLIGHT = Color(0xFFFFFDF5)
  private val COLOR_WARM_GOLD = Color(0xFFFFE066)
  private val COLOR_ORANGE_GLOW = Color(0xFFFF8826)
  private val COLOR_EMBER_SHADE = Color(0xFFB83214)
  private val COLOR_HULL_DARK = Color(0xFF54627A)
  private val COLOR_BADGE_CYAN = Color(0xFF3EF2FF)
  private val COLOR_BADGE_MAGENTA = Color(0xFFFF5AD8)

  // Shaded crisp 16-bit pixel bitmap glyph for transient "16-BIT" top-right confirmation
  private val PIXEL_TEXT_16BIT =
    arrayOf(
      ".#..###.....###..###.###",
      "##..#.......#.#...#...#.",
      ".#..###.###.###...#...#.",
      ".#..#.#.....#.#...#...#.",
      "###.###.....###..###..#.",
    )

  /** Renders the sky simulation in lush 16-bit SNES/Genesis multi-shaded pixel art. */
  fun drawScene(
    scope: DrawScope,
    engine: FireworksEngine,
    aircraftEngine: AircraftFlybyEngine,
    density: Float,
    frameCounter: Long,
  ) {
    val px = (2.2f * density).coerceAtLeast(2.5f)
    val cell1 = Size(px, px)
    val cell2 = Size(px * 2f, px * 2f)

    // 1. Layered 16-bit arcade explosion blasts with ordered Bayer checkerboard dither halos
    val flashes = engine.flashes
    for (i in flashes.indices) {
      val f = flashes[i]
      if (!f.active) continue
      val t = (f.age / f.lifetime).coerceIn(0f, 1f)
      val cx = snap(f.x, px)
      val cy = snap(f.y, px)
      val midColor = quantize15Bit(f.colorArgb)
      val shadeColor = shade15Bit(f.colorArgb, 0.56f)

      // Concentric multi-tone arcade flash core + checkerboard dither glow
      if (t < 0.72f) {
        val coreSteps = ((1f - t * 0.7f) * (if (f.isShockwaveRing) 6f else 4f)).toInt().coerceAtLeast(1)
        for (dy in -coreSteps..coreSteps) {
          for (dx in -coreSteps..coreSteps) {
            val manhattan = kotlin.math.abs(dx) + kotlin.math.abs(dy)
            if (manhattan > coreSteps + 1) continue
            // Ordered 2x2 Bayer checkerboard dither on outer halo ring
            if (manhattan >= coreSteps && ((dx + dy + frameCounter.toInt()) and 1) != 0) continue
            val c =
              when {
                manhattan <= 1 && t < 0.45f -> COLOR_HIGHLIGHT
                manhattan <= coreSteps - 1 -> midColor
                else -> shadeColor
              }
            scope.drawRect(
              color = c,
              topLeft = Offset(cx + dx * px, cy + dy * px),
              size = cell1,
            )
          }
        }
      }

      // Smooth stepped 16-bit double-tone expanding shockwave ring
      val ringR = f.maxRadius * (0.26f + 0.74f * t)
      val segs = if (f.isShockwaveRing) 32 else 20
      val ringAlpha = ((1f - t) * 0.92f).coerceIn(0f, 1f)
      if (ringAlpha > 0.10f) {
        val ringColor = (if (f.isShockwaveRing && t < 0.40f) COLOR_HIGHLIGHT else midColor).copy(alpha = ringAlpha)
        val innerColor = shadeColor.copy(alpha = ringAlpha * 0.65f)
        for (s in 0 until segs) {
          val ang = (s.toFloat() / segs.toFloat()) * (2.0 * PI)
          val rx = snap(f.x + (cos(ang) * ringR).toFloat(), px)
          val ry = snap(f.y + (sin(ang) * ringR).toFloat(), px)
          scope.drawRect(color = ringColor, topLeft = Offset(rx, ry), size = cell1)
          if (f.isShockwaveRing && (s and 1) == 0) {
            val irx = snap(f.x + (cos(ang) * ringR * 0.86f).toFloat(), px)
            val iry = snap(f.y + (sin(ang) * ringR * 0.86f).toFloat(), px)
            scope.drawRect(color = innerColor, topLeft = Offset(irx, iry), size = cell1)
          }
        }
      }
    }

    // 2. Sub-shell inserts as crisp 2-tone glowing amber embers
    val inserts = engine.inserts
    for (i in inserts.indices) {
      val ins = inserts[i]
      if (!ins.active) continue
      val ix = snap(ins.x, px)
      val iy = snap(ins.y, px)
      scope.drawRect(color = COLOR_EMBER_SHADE, topLeft = Offset(ix - px, iy), size = cell1)
      scope.drawRect(color = COLOR_WARM_GOLD, topLeft = Offset(ix, iy), size = cell1)
    }

    // 3. Ascending / omnidirectional 16-bit shaded mortar rockets & multi-tone exhaust plumes
    val mortars = engine.mortars
    for (i in mortars.indices) {
      val m = mortars[i]
      if (!m.active) continue
      val tailMid = quantize15Bit(m.tailColor)
      val tailDark = shade15Bit(m.tailColor, 0.55f)
      val count = m.trailCount
      if (count >= 2) {
        val oldestIdx =
          (m.trailHead - (count - 1) + FireworksEngine.MAX_MORTAR_TRAIL) %
            FireworksEngine.MAX_MORTAR_TRAIL
        for (step in 0 until count) {
          val idx = (oldestIdx + step) % FireworksEngine.MAX_MORTAR_TRAIL
          val tx = snap(m.trailX[idx], px)
          val ty = snap(m.trailY[idx], px)
          val frac = step.toFloat() / count.toFloat()
          val c =
            when {
              frac > 0.72f -> COLOR_WARM_GOLD
              frac > 0.36f -> tailMid
              else -> tailDark
            }
          scope.drawRect(
            color = c,
            topLeft = Offset(tx, ty),
            size = if (frac > 0.55f) cell2 else cell1,
          )
        }
      }
      val mx = snap(m.x, px)
      val my = snap(m.y, px)
      // 16-bit shaded diamond rocket core (highlight + gold rim + orange trail spark)
      scope.drawRect(color = COLOR_ORANGE_GLOW, topLeft = Offset(mx - px, my), size = cell1)
      scope.drawRect(color = COLOR_ORANGE_GLOW, topLeft = Offset(mx + px, my), size = cell1)
      scope.drawRect(color = COLOR_WARM_GOLD, topLeft = Offset(mx, my - px), size = cell1)
      scope.drawRect(color = COLOR_WARM_GOLD, topLeft = Offset(mx, my + px), size = cell1)
      scope.drawRect(color = COLOR_HIGHLIGHT, topLeft = Offset(mx, my), size = cell1)
    }

    // 4. Hi-bit 16-bit shaded firework stars & smooth stepped 3-tone pixel ribbons
    val particles = engine.particles
    for (i in particles.indices) {
      val p = particles[i]
      if (!p.active) continue
      val burnAge = p.age - p.igniteDelaySec
      if (burnAge < 0f) continue

      val progress = (burnAge / p.lifetime).coerceIn(0f, 1f)
      if (progress >= 0.98f) continue

      // Gentle 16-bit translucent fade + crisp ordered dither near extinction
      if (progress > 0.84f && ((frameCounter + i) and 1L) == 0L) continue

      var strobeAlpha = 1f
      if (p.strobeFreq > 0f && progress > 0.14f) {
        val wave = sin(burnAge * p.strobeFreq + p.strobePhase)
        strobeAlpha = if (wave > 0f) 1f else 0.22f
      }

      val fadeAlpha = ((1f - progress * 0.85f) * strobeAlpha).coerceIn(0.12f, 1f)
      val activeArgb =
        when {
          progress < p.coreHeatFraction -> p.startColor
          progress < 0.72f -> p.startColor
          else -> p.endColor
        }
      val midColor = quantize15Bit(activeArgb).copy(alpha = fadeAlpha)
      val darkColor = shade15Bit(p.tailColor, 0.58f).copy(alpha = fadeAlpha * 0.85f)

      // Stepped multi-shade pixel trail
      val count = p.trailCount
      if (count >= 2 && progress < 0.88f) {
        val maxPts = p.trailMaxCount
        val oldestIdx = (p.trailHead - (count - 1) + maxPts) % maxPts
        for (step in 0 until count) {
          val idx = (oldestIdx + step) % maxPts
          val frac = step.toFloat() / count.toFloat()
          if (frac < 0.35f && ((step + i) and 1) == 0) continue
          val tx = snap(p.trailX[idx], px)
          val ty = snap(p.trailY[idx], px)
          val segColor = if (frac > 0.58f) midColor else darkColor
          scope.drawRect(color = segColor, topLeft = Offset(tx, ty), size = cell1)
        }
      }

      val sx = snap(p.x, px)
      val sy = snap(p.y, px)

      if (!p.isSubParticle && p.radius > 2.1f * density && progress < 0.52f) {
        // 16-bit 3-tone shaded arcade diamond star (white core + vivid cardinal rim + shaded outer tips)
        scope.drawRect(color = darkColor, topLeft = Offset(sx - px, sy - px), size = cell1)
        scope.drawRect(color = darkColor, topLeft = Offset(sx + px, sy - px), size = cell1)
        scope.drawRect(color = darkColor, topLeft = Offset(sx - px, sy + px), size = cell1)
        scope.drawRect(color = darkColor, topLeft = Offset(sx + px, sy + px), size = cell1)
        scope.drawRect(color = midColor, topLeft = Offset(sx + px, sy), size = cell1)
        scope.drawRect(color = midColor, topLeft = Offset(sx - px, sy), size = cell1)
        scope.drawRect(color = midColor, topLeft = Offset(sx, sy + px), size = cell1)
        scope.drawRect(color = midColor, topLeft = Offset(sx, sy - px), size = cell1)
        scope.drawRect(
          color = COLOR_HIGHLIGHT.copy(alpha = fadeAlpha),
          topLeft = Offset(sx, sy),
          size = cell1,
        )
      } else if (!p.isSubParticle && progress < 0.78f) {
        // 2-tone shaded 2x2 hi-bit pixel block with bright top-left specular pixel
        scope.drawRect(color = midColor, topLeft = Offset(sx, sy), size = cell2)
        if (progress < 0.48f) {
          scope.drawRect(
            color = COLOR_HIGHLIGHT.copy(alpha = fadeAlpha),
            topLeft = Offset(sx, sy),
            size = cell1,
          )
        }
      } else {
        scope.drawRect(color = midColor, topLeft = Offset(sx, sy), size = cell1)
      }
    }

    // 5. True rotating 3D 16-bit Bayer-shaded pixel aircraft & tumbling 3D pixel debris
    if (aircraftEngine.activePlaneCount > 0 || aircraftEngine.activeDebrisCount > 0) {
      scope.drawIntoCanvas { composeCanvas ->
        aircraft3D.drawPixel3D(
          nc = composeCanvas.nativeCanvas,
          aircraftEngine = aircraftEngine,
          pixelSize = (1.8f * density).coerceAtLeast(2.5f),
          style = Pixel3DStyle.RETRO_16BIT,
          frameSeed = frameCounter,
        )
      }
    }
  }

  /** Draws a crisp 16-bit layered corner transition pulse + shaded pixel "16-BIT" badge. */
  fun drawModeSwitchTransition(
    scope: DrawScope,
    elapsedSec: Float,
    density: Float,
    canvasWidth: Float,
  ) {
    if (elapsedSec < 0f || elapsedSec > 1.35f) return
    val px = (2.4f * density).coerceAtLeast(3f)
    val originX = canvasWidth - 34f * density
    val originY = 34f * density

    // Concentric dual-tone 16-bit expanding synthwave arcade ring
    if (elapsedSec < 0.48f) {
      val t = elapsedSec / 0.48f
      val outerR = (14f + 88f * t) * density
      val innerR = (8f + 62f * t) * density
      val alpha = (1f - t * 0.85f).coerceIn(0f, 1f)
      val cell = Size(px, px)
      for (s in 0 until 24) {
        val a = (s.toFloat() / 24f) * (2.0 * PI)
        val ox = snap(originX + (cos(a) * outerR).toFloat(), px)
        val oy = snap(originY + (sin(a) * outerR).toFloat(), px)
        scope.drawRect(
          color = (if (t < 0.25f) COLOR_HIGHLIGHT else COLOR_BADGE_CYAN).copy(alpha = alpha),
          topLeft = Offset(ox, oy),
          size = cell,
        )
        if ((s and 1) == 0) {
          val ix = snap(originX + (cos(a) * innerR).toFloat(), px)
          val iy = snap(originY + (sin(a) * innerR).toFloat(), px)
          scope.drawRect(
            color = COLOR_BADGE_MAGENTA.copy(alpha = alpha * 0.85f),
            topLeft = Offset(ix, iy),
            size = cell,
          )
        }
      }
    }

    // Two-tone shaded pixel-art "16-BIT" badge with drop shadow (vanishes cleanly by 1.35s)
    val badgePx = (2.4f * density).coerceAtLeast(2.8f)
    val fade =
      when {
        elapsedSec < 0.95f -> 1f
        else -> (1f - (elapsedSec - 0.95f) / 0.40f).coerceIn(0f, 1f)
      }
    if (fade > 0.05f) {
      val cols = PIXEL_TEXT_16BIT[0].length
      val startX = snap(canvasWidth - (cols * badgePx) - 18f * density, badgePx)
      val startY = snap(20f * density, badgePx)
      val bSize = Size(badgePx, badgePx)
      for (r in PIXEL_TEXT_16BIT.indices) {
        val row = PIXEL_TEXT_16BIT[r]
        val mainColor =
          when {
            elapsedSec < 0.14f -> COLOR_HIGHLIGHT
            r <= 1 -> COLOR_BADGE_CYAN
            r == 2 -> COLOR_HIGHLIGHT
            else -> COLOR_BADGE_MAGENTA
          }.copy(alpha = fade)
        val shadowColor = COLOR_HULL_DARK.copy(alpha = fade * 0.75f)
        for (col in row.indices) {
          if (row[col] == '#') {
            val gx = startX + col * badgePx
            val gy = startY + r * badgePx
            scope.drawRect(color = shadowColor, topLeft = Offset(gx + badgePx * 0.6f, gy + badgePx * 0.6f), size = bSize)
            scope.drawRect(color = mainColor, topLeft = Offset(gx, gy), size = bSize)
          }
        }
      }
    }
  }

  private fun snap(v: Float, step: Float): Float = floor(v / step) * step

  /** Authentic 16-bit console RGB555 (5 bits per channel = 32 steps) quantization. */
  private fun quantize15Bit(argb: Int): Color {
    val r = (((argb ushr 16) and 0xFF) and 0xF8).coerceAtMost(255)
    val g = (((argb ushr 8) and 0xFF) and 0xF8).coerceAtMost(255)
    val b = ((argb and 0xFF) and 0xF8).coerceAtMost(255)
    return Color((0xFF shl 24) or (r shl 16) or (g shl 8) or b)
  }

  private fun shade15Bit(argb: Int, factor: Float): Color {
    val r = ((((argb ushr 16) and 0xFF) * factor).toInt().coerceIn(0, 255) and 0xF8)
    val g = ((((argb ushr 8) and 0xFF) * factor).toInt().coerceIn(0, 255) and 0xF8)
    val b = (((argb and 0xFF) * factor).toInt().coerceIn(0, 255) and 0xF8)
    return Color((0xFF shl 24) or (r shl 16) or (g shl 8) or b)
  }
}
