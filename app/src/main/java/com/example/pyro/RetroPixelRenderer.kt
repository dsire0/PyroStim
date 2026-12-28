package com.example.pyro

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.example.ui.theme.IncandescentWhite
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Brand-new dedicated 8-bit pixel-art arcade renderer for [PresentationMode.RETRO_8BIT].
 *
 * Keeps the background strictly pure #000000 OLED black while transforming every firework flash,
 * particle trail, mortar comet, and American aircraft formation into crisp grid-snapped pixel art
 * quantized to an authentic high-contrast 8-bit NES/PICO-8 color palette with zero allocations.
 */
object RetroPixelRenderer {
  private val aircraft3D = Aircraft3DRenderer()

  // High-contrast 14-color 8-bit arcade palette (opaque vibrant colors on #000000 black)
  private val RETRO_PALETTE_ARGB =
    intArrayOf(
      0xFFFFFDF5.toInt(), // 0: Crisp Arcade White
      0xFFFFE74C.toInt(), // 1: Bright Lemon Yellow
      0xFFFFB82E.toInt(), // 2: Arcade Gold
      0xFFFF7A1A.toInt(), // 3: Flame Orange
      0xFFC83C18.toInt(), // 4: Deep Ember Red-Orange
      0xFFFF2448.toInt(), // 5: NES Crimson Red
      0xFFFF55D6.toInt(), // 6: Arcade Magenta
      0xFFB45CFF.toInt(), // 7: Retro Violet
      0xFF3A7BFF.toInt(), // 8: NES Cobalt Blue
      0xFF2EE8FF.toInt(), // 9: Electric Cyan
      0xFF34F56A.toInt(), // 10: Arcade Emerald Green
      0xFF9EFFC3.toInt(), // 11: Mint Spark
      0xFFD8E6FF.toInt(), // 12: Cool Silver-White
      0xFF7A88A8.toInt(), // 13: Steel Grey (aircraft detail)
    )

  private val RETRO_PALETTE_COLORS = Array(RETRO_PALETTE_ARGB.size) { Color(RETRO_PALETTE_ARGB[it]) }
  private val COLOR_WHITE = RETRO_PALETTE_COLORS[0]
  private val COLOR_YELLOW = RETRO_PALETTE_COLORS[1]
  private val COLOR_ORANGE = RETRO_PALETTE_COLORS[3]
  private val COLOR_RED = RETRO_PALETTE_COLORS[5]
  private val COLOR_CYAN = RETRO_PALETTE_COLORS[9]

  // Tiny crisp 3x5 pixel bitmap glyphs for transient "8-BIT" top-right switch confirmation
  private val PIXEL_TEXT_8BIT =
    arrayOf(
      "###.....###..###.###",
      "#.#.....#.#...#...#.",
      "###.###.###...#...#.",
      "#.#.....#.#...#...#.",
      "###.....###..###..#.",
    )

  /** Renders the entire sky simulation in authentic crisp 8-bit pixel-art style. */
  fun drawScene(
    scope: DrawScope,
    engine: FireworksEngine,
    aircraftEngine: AircraftFlybyEngine,
    density: Float,
    frameCounter: Long,
  ) {
    val px = (3.8f * density).coerceAtLeast(4f)
    val cellSize = Size(px, px)
    val doubleCellSize = Size(px * 2f, px * 2f)

    // 1. Stepped 8-bit pixel explosion bursts & pixelated Salute octagon shockwaves
    val flashes = engine.flashes
    for (i in flashes.indices) {
      val f = flashes[i]
      if (!f.active) continue
      val t = (f.age / f.lifetime).coerceIn(0f, 1f)
      val cx = snap(f.x, px)
      val cy = snap(f.y, px)
      val retroColor = quantizeToRetroColor(f.colorArgb)
      val blinkWhite = ((frameCounter + i) and 1L) == 0L

      // Chunky arcade '+' / 'x' flash core during first half of flash
      if (t < 0.65f) {
        val armSteps = ((1f - t * 0.8f) * (if (f.isShockwaveRing) 5f else 3f)).toInt().coerceAtLeast(1)
        val coreColor = if (t < 0.25f || blinkWhite) COLOR_WHITE else retroColor
        scope.drawRect(color = coreColor, topLeft = Offset(cx, cy), size = cellSize)
        for (s in 1..armSteps) {
          val d = s * px
          val armColor = if (s == 1 && t < 0.35f) COLOR_WHITE else retroColor
          scope.drawRect(color = armColor, topLeft = Offset(cx + d, cy), size = cellSize)
          scope.drawRect(color = armColor, topLeft = Offset(cx - d, cy), size = cellSize)
          scope.drawRect(color = armColor, topLeft = Offset(cx, cy + d), size = cellSize)
          scope.drawRect(color = armColor, topLeft = Offset(cx, cy - d), size = cellSize)
          if (f.isShockwaveRing && s <= 3) {
            scope.drawRect(color = COLOR_YELLOW, topLeft = Offset(cx + d, cy + d), size = cellSize)
            scope.drawRect(color = COLOR_YELLOW, topLeft = Offset(cx - d, cy + d), size = cellSize)
            scope.drawRect(color = COLOR_YELLOW, topLeft = Offset(cx + d, cy - d), size = cellSize)
            scope.drawRect(color = COLOR_YELLOW, topLeft = Offset(cx - d, cy - d), size = cellSize)
          }
        }
      }

      // Pixelated expanding shockwave ring (16 stepped pixel blocks around perimeter)
      if (f.isShockwaveRing || t > 0.12f) {
        val ringR = f.maxRadius * (0.28f + 0.72f * t)
        val segments = if (f.isShockwaveRing) 20 else 12
        val ringColor = if (f.isShockwaveRing && t < 0.45f) COLOR_WHITE else retroColor
        val visibleMask = if (t > 0.65f) 2 else 1
        for (seg in 0 until segments) {
          if (visibleMask > 1 && ((seg + frameCounter.toInt()) and 1) == 0) continue
          val ang = (seg.toFloat() / segments.toFloat()) * (2.0 * PI)
          val rx = snap(f.x + (cos(ang) * ringR).toFloat(), px)
          val ry = snap(f.y + (sin(ang) * ringR).toFloat(), px)
          scope.drawRect(color = ringColor, topLeft = Offset(rx, ry), size = cellSize)
        }
      }
    }

    // 2. Traveling Stutata / Senrin sub-shell inserts as blinking 1-pixel amber embers
    val inserts = engine.inserts
    for (i in inserts.indices) {
      val ins = inserts[i]
      if (!ins.active) continue
      if (((frameCounter + i) and 1L) == 0L) {
        scope.drawRect(
          color = COLOR_ORANGE,
          topLeft = Offset(snap(ins.x, px), snap(ins.y, px)),
          size = cellSize,
        )
      }
    }

    // 3. Ascending 8-bit pixel mortar rockets & stepped pixel spark tails
    val mortars = engine.mortars
    for (i in mortars.indices) {
      val m = mortars[i]
      if (!m.active) continue
      val tailColor = quantizeToRetroColor(m.tailColor)
      val count = m.trailCount
      if (count >= 2) {
        val oldestIdx =
          (m.trailHead - (count - 1) + FireworksEngine.MAX_MORTAR_TRAIL) %
            FireworksEngine.MAX_MORTAR_TRAIL
        for (step in 0 until count) {
          val idx = (oldestIdx + step) % FireworksEngine.MAX_MORTAR_TRAIL
          val tx = snap(m.trailX[idx], px)
          val ty = snap(m.trailY[idx], px)
          val c =
            when {
              step >= count - 2 -> COLOR_YELLOW
              step % 2 == 0 -> tailColor
              else -> COLOR_ORANGE
            }
          scope.drawRect(color = c, topLeft = Offset(tx, ty), size = cellSize)
        }
      }
      val mx = snap(m.x, px)
      val my = snap(m.y, px)
      // Chunky 2x2 pixel rocket head with bright white tip
      scope.drawRect(color = COLOR_WHITE, topLeft = Offset(mx, my), size = cellSize)
      scope.drawRect(color = COLOR_YELLOW, topLeft = Offset(mx, my + px), size = cellSize)
      if (((frameCounter + i) and 1L) == 0L) {
        scope.drawRect(color = COLOR_ORANGE, topLeft = Offset(mx - px, my + px), size = cellSize)
        scope.drawRect(color = COLOR_ORANGE, topLeft = Offset(mx + px, my + px), size = cellSize)
      }
    }

    // 4. Stepped 8-bit pixel firework particles & discrete pixel trails
    val particles = engine.particles
    for (i in particles.indices) {
      val p = particles[i]
      if (!p.active) continue
      val burnAge = p.age - p.igniteDelaySec
      if (burnAge < 0f) continue

      val progress = (burnAge / p.lifetime).coerceIn(0f, 1f)
      if (progress >= 0.98f) continue

      // Authentic NES sprite flicker / dither fade-out near end of life instead of soft alpha
      if (progress > 0.72f) {
        val skipMod = if (progress > 0.88f) 4L else 2L
        if (((frameCounter + i) % skipMod) != 0L) continue
      }

      // Crisp retro strobe blink (hard ON/OFF)
      if (p.strobeFreq > 0f && progress > 0.14f) {
        if (sin(burnAge * p.strobeFreq + p.strobePhase) < 0f) continue
      }

      val starColor =
        when {
          progress < p.coreHeatFraction * 0.85f -> COLOR_WHITE
          progress < 0.62f -> quantizeToRetroColor(p.startColor)
          progress < 0.84f -> quantizeToRetroColor(p.endColor)
          else -> quantizeToRetroColor(p.tailColor)
        }
      val trailColor = quantizeToRetroColor(p.tailColor)

      // Discrete snapped trail pixels (every 2nd trail sample for crisp dotted retro look)
      val count = p.trailCount
      if (count >= 2 && progress < 0.85f) {
        val maxPts = p.trailMaxCount
        val oldestIdx = (p.trailHead - (count - 1) + maxPts) % maxPts
        var step = if (count > 4) 1 else 0
        while (step < count) {
          val idx = (oldestIdx + step) % maxPts
          val tx = snap(p.trailX[idx], px)
          val ty = snap(p.trailY[idx], px)
          val segColor = if (step >= count - 2) starColor else trailColor
          scope.drawRect(color = segColor, topLeft = Offset(tx, ty), size = cellSize)
          step += 2
        }
      }

      val sx = snap(p.x, px)
      val sy = snap(p.y, px)

      if (!p.isSubParticle && p.radius > 2.2f * density && progress < 0.34f) {
        // Classic 8-bit 5-pixel '+' arcade sparkle star!
        scope.drawRect(color = COLOR_WHITE, topLeft = Offset(sx, sy), size = cellSize)
        scope.drawRect(color = starColor, topLeft = Offset(sx + px, sy), size = cellSize)
        scope.drawRect(color = starColor, topLeft = Offset(sx - px, sy), size = cellSize)
        scope.drawRect(color = starColor, topLeft = Offset(sx, sy + px), size = cellSize)
        scope.drawRect(color = starColor, topLeft = Offset(sx, sy - px), size = cellSize)
      } else if (!p.isSubParticle && p.radius > 1.8f * density && progress < 0.66f) {
        // Chunky 2x2 arcade star block
        scope.drawRect(color = starColor, topLeft = Offset(sx, sy), size = doubleCellSize)
        if (progress < 0.40f) {
          scope.drawRect(color = COLOR_WHITE, topLeft = Offset(sx, sy), size = cellSize)
        }
      } else {
        // Razor-sharp 1x1 pixel spark
        scope.drawRect(color = starColor, topLeft = Offset(sx, sy), size = cellSize)
      }
    }

    // 5. True rotating 3D 8-bit pixel aircraft & tumbling 3D pixel debris
    if (aircraftEngine.activePlaneCount > 0 || aircraftEngine.activeDebrisCount > 0) {
      scope.drawIntoCanvas { composeCanvas ->
        aircraft3D.drawPixel3D(
          nc = composeCanvas.nativeCanvas,
          aircraftEngine = aircraftEngine,
          pixelSize = (2.5f * density).coerceAtLeast(3.5f),
          style = Pixel3DStyle.RETRO_8BIT,
          frameSeed = frameCounter,
        )
      }
    }
  }

  /** Draws a clean, zero-chrome transient mode-switch pulse & pixel badge in the top-right corner. */
  fun drawModeSwitchTransition(
    scope: DrawScope,
    mode: PresentationMode,
    elapsedSec: Float,
    density: Float,
    canvasWidth: Float,
  ) {
    if (elapsedSec < 0f || elapsedSec > 1.35f) return
    val px = (3.8f * density).coerceAtLeast(4f)
    val originX = canvasWidth - 34f * density
    val originY = 34f * density

    // Brief expanding corner ring (0.0 .. 0.45s)
    if (elapsedSec < 0.45f) {
      val t = elapsedSec / 0.45f
      val radius = (14f + 84f * t) * density
      if (mode == PresentationMode.RETRO_8BIT) {
        val segs = 16
        val color = if (t < 0.35f) COLOR_WHITE else COLOR_CYAN
        val cell = Size(px, px)
        for (s in 0 until segs) {
          val a = (s.toFloat() / segs) * (2.0 * PI)
          val rx = snap(originX + (cos(a) * radius).toFloat(), px)
          val ry = snap(originY + (sin(a) * radius).toFloat(), px)
          scope.drawRect(color = color, topLeft = Offset(rx, ry), size = cell)
        }
      } else {
        val alpha = ((1f - t) * (1f - t) * 0.72f).coerceIn(0f, 1f)
        scope.drawCircle(
          color = IncandescentWhite.copy(alpha = alpha),
          radius = radius,
          center = Offset(originX, originY),
          style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.2f * density),
        )
      }
    }

    // Tiny crisp pixel-art "8-BIT" bitmap confirmation right near top-right (vanishes cleanly by 1.35s)
    if (mode == PresentationMode.RETRO_8BIT) {
      val badgePx = (2.6f * density).coerceAtLeast(3f)
      val fadePhase =
        when {
          elapsedSec < 0.95f -> 1f
          else -> (1f - (elapsedSec - 0.95f) / 0.40f).coerceIn(0f, 1f)
        }
      if (fadePhase > 0.05f) {
        val cols = PIXEL_TEXT_8BIT[0].length
        val startX = snap(canvasWidth - (cols * badgePx) - 18f * density, badgePx)
        val startY = snap(20f * density, badgePx)
        val c = if (elapsedSec < 0.16f) COLOR_WHITE else COLOR_YELLOW.copy(alpha = fadePhase)
        val bSize = Size(badgePx, badgePx)
        for (r in PIXEL_TEXT_8BIT.indices) {
          val row = PIXEL_TEXT_8BIT[r]
          for (col in row.indices) {
            if (row[col] == '#') {
              scope.drawRect(
                color = c,
                topLeft = Offset(startX + col * badgePx, startY + r * badgePx),
                size = bSize,
              )
            }
          }
        }
      }
    }
  }

  private fun snap(v: Float, step: Float): Float = floor(v / step) * step

  /** Zero-allocation fast Euclidean RGB quantization into our vivid 14-color 8-bit palette. */
  private fun quantizeToRetroColor(argb: Int): Color {
    val r = (argb ushr 16) and 0xFF
    val g = (argb ushr 8) and 0xFF
    val b = argb and 0xFF
    var bestIdx = 0
    var bestDist = Int.MAX_VALUE
    for (i in 0 until 13) { // Exclude steel grey from firework star palette
      val p = RETRO_PALETTE_ARGB[i]
      val dr = r - ((p ushr 16) and 0xFF)
      val dg = g - ((p ushr 8) and 0xFF)
      val db = b - (p and 0xFF)
      val dist = dr * dr + dg * dg + db * db
      if (dist < bestDist) {
        bestDist = dist
        bestIdx = i
      }
    }
    return RETRO_PALETTE_COLORS[bestIdx]
  }
}
