package com.example.pyro

import android.graphics.Bitmap
import android.graphics.Canvas as NativeCanvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Single-bitmap 60fps renderer for Pyro's 4th mode ([PresentationMode.PIXEL_ALCHEMY]).
 *
 * Writes the entire cellular material grid, local flame/acid/lava illumination halos, firework
 * star pixels, and mortar streaks into a single pre-allocated [Bitmap.Config.ARGB_8888] buffer
 * and blits it onto the OLED canvas in ONE nearest-neighbor drawBitmap call, then stamps crisp
 * Noita-style pixel aircraft, spinning helicopter rotors, Void Sweep rings, and the fleeting
 * ALCHEMY mode badge.
 */
class PixelAlchemyRenderer {
  companion object {
    private const val BLACK = 0xFF000000.toInt()
    private const val TWO_PI = (PI * 2.0).toFloat()

    // Pixel bitmap font glyphs (3x5) for the fleeting "ALCHEMY" top-right badge
    private val GLYPH_A = intArrayOf(0b010, 0b101, 0b111, 0b101, 0b101)
    private val GLYPH_L = intArrayOf(0b100, 0b100, 0b100, 0b100, 0b111)
    private val GLYPH_C = intArrayOf(0b011, 0b100, 0b100, 0b100, 0b011)
    private val GLYPH_H = intArrayOf(0b101, 0b101, 0b111, 0b101, 0b101)
    private val GLYPH_E = intArrayOf(0b111, 0b100, 0b110, 0b100, 0b111)
    private val GLYPH_M = intArrayOf(0b101, 0b111, 0b111, 0b101, 0b101)
    private val GLYPH_Y = intArrayOf(0b101, 0b101, 0b010, 0b010, 0b010)
    private val BADGE_GLYPHS = arrayOf(GLYPH_A, GLYPH_L, GLYPH_C, GLYPH_H, GLYPH_E, GLYPH_M, GLYPH_Y)
  }

  private var bmpW: Int = 0
  private var bmpH: Int = 0
  private var bitmap: Bitmap? = null
  private var pixels: IntArray = IntArray(0)

  private val blitPaint =
    Paint().apply {
      isFilterBitmap = false
      isAntiAlias = false
      isDither = false
    }

  private val overlayPaint =
    Paint().apply {
      isAntiAlias = false
      style = Paint.Style.FILL
    }

  private val ringPaint =
    Paint().apply {
      isAntiAlias = false
      style = Paint.Style.STROKE
    }

  private val dstRect = RectF()
  private val aircraft3D = Aircraft3DRenderer()

  fun drawScene(
    scope: DrawScope,
    engine: FireworksEngine,
    aircraftEngine: AircraftFlybyEngine,
    alchemyEngine: PixelAlchemyEngine,
    density: Float,
    frameCounter: Long,
  ) {
    val gw = alchemyEngine.gridW
    val gh = alchemyEngine.gridH
    if (gw <= 0 || gh <= 0) return

    ensureBitmap(gw, gh)
    val bmp = bitmap ?: return
    val pix = pixels
    val total = gw * gh

    // 1. Clear pixel buffer to pure OLED #000000 black
    pix.fill(BLACK)

    // 2. Render cellular matter (powders, liquids, gases, fire, basalt crust)
    val matArr = alchemyEngine.material
    val lifeArr = alchemyEngine.life
    val tintArr = alchemyEngine.tint
    val shimmerTick = (frameCounter and 0xFF).toInt()

    for (idx in 0 until total) {
      val m = matArr[idx]
      if (m == PixelAlchemyEngine.MAT_EMPTY) continue
      val t = tintArr[idx].toInt() and 0x7F
      val l = lifeArr[idx].toInt() and 0x7F
      pix[idx] = shadeMaterial(m, l, t, idx, shimmerTick)
    }

    // 3. Fast local pixel glow pass around hot/reactive cells (Noita signature warm illumination!)
    for (y in 1 until gh - 1) {
      val row = y * gw
      for (x in 1 until gw - 1) {
        val idx = row + x
        val m = matArr[idx]
        if (m == PixelAlchemyEngine.MAT_EMPTY) continue
        when (m) {
          PixelAlchemyEngine.MAT_FIRE,
          PixelAlchemyEngine.MAT_LAVA -> {
            addGlow(pix, idx - 1, 44, 17, 3)
            addGlow(pix, idx + 1, 44, 17, 3)
            addGlow(pix, idx - gw, 50, 20, 4)
            addGlow(pix, idx + gw, 34, 13, 3)
            addGlow(pix, idx - gw - 1, 18, 7, 1)
            addGlow(pix, idx - gw + 1, 18, 7, 1)
            addGlow(pix, idx + gw - 1, 12, 5, 1)
            addGlow(pix, idx + gw + 1, 12, 5, 1)
          }
          PixelAlchemyEngine.MAT_BLUE_FIRE -> {
            addGlow(pix, idx - 1, 11, 34, 56)
            addGlow(pix, idx + 1, 11, 34, 56)
            addGlow(pix, idx - gw, 14, 42, 64)
            addGlow(pix, idx + gw, 9, 26, 46)
            addGlow(pix, idx - gw - 1, 5, 15, 24)
            addGlow(pix, idx - gw + 1, 5, 15, 24)
            addGlow(pix, idx + gw - 1, 4, 12, 20)
            addGlow(pix, idx + gw + 1, 4, 12, 20)
          }
          PixelAlchemyEngine.MAT_SPARK -> {
            addGlow(pix, idx - 1, 36, 28, 11)
            addGlow(pix, idx + 1, 36, 28, 11)
            addGlow(pix, idx - gw, 36, 28, 11)
            addGlow(pix, idx + gw, 36, 28, 11)
            addGlow(pix, idx - gw - 1, 14, 11, 4)
            addGlow(pix, idx - gw + 1, 14, 11, 4)
            addGlow(pix, idx + gw - 1, 14, 11, 4)
            addGlow(pix, idx + gw + 1, 14, 11, 4)
          }
          PixelAlchemyEngine.MAT_ACID -> {
            if ((cellNoise(idx, shimmerTick) and 3) == 0) {
              addGlow(pix, idx - gw, 12, 46, 10)
              addGlow(pix, idx - 1, 8, 34, 8)
              addGlow(pix, idx + 1, 8, 34, 8)
            }
          }
        }
      }
    }

    // 4. Stamp rising mortars and burning salt stars into the pixel grid (no non-cellular flash discs)
    val canvasW = scope.size.width.coerceAtLeast(1f)
    val canvasH = scope.size.height.coerceAtLeast(1f)
    val sx = gw / canvasW
    val sy = gh / canvasH

    stampMortarsIntoGrid(pix, gw, gh, sx, sy, engine)
    stampParticlesIntoGrid(pix, gw, gh, sx, sy, engine)

    // 5. Upload pixel buffer & blit to screen in ONE nearest-neighbor GPU draw call
    bmp.setPixels(pix, 0, gw, 0, 0, gw, gh)

    scope.drawIntoCanvas { composeCanvas ->
      val nc = composeCanvas.nativeCanvas
      dstRect.set(0f, 0f, canvasW, canvasH)
      nc.drawBitmap(bmp, null, dstRect, blitPaint)

      // 6. True rotating 3D Noita-style pixel aircraft & tumbling 3D shrapnel debris
      aircraft3D.drawPixel3D(
        nc = nc,
        aircraftEngine = aircraftEngine,
        pixelSize = (alchemyEngine.cellPx * 0.45f).coerceAtLeast(2.6f),
        style = Pixel3DStyle.ALCHEMY,
        frameSeed = frameCounter,
      )

      // 7. Void Sweep gravitational black-hole ring (Top-Left corner trigger in Alchemy mode)
      if (alchemyEngine.voidSweepActive) {
        drawVoidSweepRing(nc, alchemyEngine, canvasW, canvasH, density)
      }
    }
  }

  /** Draws the fleeting top-right "ALCHEMY" pixel badge & alchemical shimmer on entering mode. */
  fun drawModeSwitchTransition(
    scope: DrawScope,
    elapsedSec: Float,
    density: Float,
    canvasWidth: Float,
  ) {
    val duration = 1.35f
    if (elapsedSec < 0f || elapsedSec > duration) return
    val t = (elapsedSec / duration).coerceIn(0f, 1f)
    val alpha =
      when {
        t < 0.14f -> t / 0.14f
        t < 0.72f -> 1f
        else -> (1f - (t - 0.72f) / 0.28f).coerceIn(0f, 1f)
      }
    val alphaInt = (alpha * 245f).toInt().coerceIn(0, 255)
    if (alphaInt < 4) return

    scope.drawIntoCanvas { composeCanvas ->
      val nc = composeCanvas.nativeCanvas
      val px = (2.6f * density).coerceAtLeast(3f)
      val badgeW = BADGE_GLYPHS.size * 4 * px
      val startX = canvasWidth - 18f * density - badgeW
      val startY = 18f * density

      // Subtle alchemical emerald-gold sparkle sweep behind the badge during first 0.55s
      if (t < 0.55f) {
        val sweepAlpha = ((1f - t / 0.55f) * 140f).toInt().coerceIn(0, 255)
        overlayPaint.color = (sweepAlpha shl 24) or 0x4BFF6A
        val sparkY = startY + 6f * px
        val sweepX = startX + (t / 0.55f) * badgeW
        nc.drawRect(sweepX - px * 2f, sparkY, sweepX + px * 2f, sparkY + px, overlayPaint)
        overlayPaint.color = (sweepAlpha shl 24) or 0xFFD966
        nc.drawRect(sweepX - px, sparkY - px * 7f, sweepX + px, sparkY - px * 6f, overlayPaint)
      }

      // Draw each 3x5 glyph with dark drop-shadow + warm alchemical gold/emerald gradient
      for (gIdx in BADGE_GLYPHS.indices) {
        val glyph = BADGE_GLYPHS[gIdx]
        val gx0 = startX + gIdx * 4 * px
        for (row in 0 until 5) {
          val bits = glyph[row]
          val rowRgb =
            when (row) {
              0 -> 0xFFF3B0
              1 -> 0xFFD25A
              2 -> 0xF5A623
              3 -> 0x9AE86B
              else -> 0x5CE67A
            }
          for (col in 0 until 3) {
            if (((bits shr (2 - col)) and 1) == 1) {
              val rx = gx0 + col * px
              val ry = startY + row * px
              overlayPaint.color = ((alphaInt / 2) shl 24) or 0x1A1208
              nc.drawRect(rx + px * 0.45f, ry + px * 0.45f, rx + px * 1.45f, ry + px * 1.45f, overlayPaint)
              overlayPaint.color = (alphaInt shl 24) or rowRgb
              nc.drawRect(rx, ry, rx + px, ry + px, overlayPaint)
            }
          }
        }
      }
    }
  }

  private fun ensureBitmap(w: Int, h: Int) {
    if (bitmap != null && bmpW == w && bmpH == h && pixels.size == w * h) return
    bitmap?.recycle()
    bmpW = w
    bmpH = h
    pixels = IntArray(w * h)
    bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
  }

  private fun shadeMaterial(mat: Byte, life: Int, tint: Int, idx: Int, tick: Int): Int =
    when (mat) {
      PixelAlchemyEngine.MAT_FIRE -> {
        // Hot incandescent yellow-white core cooling to vibrant orange & deep ember red
        val flicker = (life + (cellNoise(idx, tick) and 15)).coerceIn(0, 60)
        when {
          flicker > 36 -> 0xFFFFF4B8.toInt()
          flicker > 24 -> 0xFFFFB830.toInt()
          flicker > 13 -> 0xFFFF6A18.toInt()
          else -> 0xFFC92C10.toInt()
        }
      }
      PixelAlchemyEngine.MAT_BLUE_FIRE -> {
        val flicker = (life + (cellNoise(idx, tick + 7) and 15)).coerceIn(0, 48)
        when {
          flicker > 24 -> 0xFFE6FAFF.toInt()
          flicker > 14 -> 0xFF56D4FF.toInt()
          else -> 0xFF1F6BFF.toInt()
        }
      }
      PixelAlchemyEngine.MAT_SPARK -> {
        when (tint and 3) {
          0 -> 0xFFFFFFFF.toInt()
          1 -> 0xFFFFEB8A.toInt()
          2 -> 0xFFFFB24A.toInt()
          else -> 0xFFFFD8A8.toInt()
        }
      }
      PixelAlchemyEngine.MAT_SMOKE -> {
        val v = (36 + (life / 3) + (tint and 15)).coerceIn(24, 92)
        (0xFF shl 24) or (v shl 16) or (v shl 8) or (v + 6).coerceAtMost(110)
      }
      PixelAlchemyEngine.MAT_STEAM -> {
        val v = (118 + (life / 2) + (tint and 15)).coerceIn(95, 200)
        val b = (v + 24).coerceAtMost(235)
        (0xFF shl 24) or (v shl 16) or ((v + 12).coerceAtMost(220) shl 8) or b
      }
      PixelAlchemyEngine.MAT_FLAMMABLE_GAS -> {
        // Eerie faint chartreuse-amber Noita vapor shimmer
        val shimmer = (cellNoise(idx, tick) and 7) * 3
        val r = (74 + (tint and 15) + shimmer).coerceIn(60, 128)
        val g = (94 + (tint and 15) + shimmer).coerceIn(78, 152)
        val b = (28 + (tint and 7)).coerceIn(22, 52)
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
      }
      PixelAlchemyEngine.MAT_WATER -> {
        // Luminous deep sapphire-teal with rippling specular pixel glint
        val glint = (cellNoise(idx, tick) and 31) == 0
        if (glint) {
          0xFF66D4FF.toInt()
        } else {
          val r = 24 + (tint and 15)
          val g = 104 + (tint and 31)
          val b = 198 + (tint and 31)
          (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
      }
      PixelAlchemyEngine.MAT_OIL -> {
        // Dark glossy iridescent indigo-brown sheen (clearly distinct on pure #000000 black!)
        val sheen = (cellNoise(idx, tick / 2) and 15) == 0
        if (sheen) {
          0xFF6B4C7A.toInt()
        } else {
          val r = 56 + (tint and 15)
          val g = 36 + (tint and 11)
          val b = 52 + (tint and 19)
          (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
      }
      PixelAlchemyEngine.MAT_ALCOHOL -> {
        val glint = (cellNoise(idx, tick) and 23) == 0
        if (glint) 0xFFDDF7FF.toInt() else {
          val r = 112 + (tint and 19)
          val g = 186 + (tint and 27)
          val b = 224 + (tint and 23)
          (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
      }
      PixelAlchemyEngine.MAT_ACID -> {
        // Vibrant radioactive Noita lime-emerald
        val pulse = cellNoise(idx, tick * 2) and 15
        val r = (78 + pulse * 4).coerceAtMost(165)
        val g = (218 + (tint and 31)).coerceAtMost(255)
        val b = (36 + (tint and 15))
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
      }
      PixelAlchemyEngine.MAT_LAVA -> {
        // Glowing molten orange-gold with bright magma veins
        val vein = cellNoise(idx, tick) and 15
        when {
          vein >= 13 -> 0xFFFFEE75.toInt()
          vein >= 7 -> 0xFFFF8818.toInt()
          else -> 0xFFE63E0C.toInt()
        }
      }
      PixelAlchemyEngine.MAT_GUNPOWDER -> {
        // Granular charcoal-slate powder with crisp metallic saltpetre flecks
        if ((tint and 15) == 0) {
          0xFF9EA6B2.toInt()
        } else {
          val v = 64 + (tint and 27)
          (0xFF shl 24) or (v shl 16) or ((v + 2) shl 8) or (v + 8)
        }
      }
      PixelAlchemyEngine.MAT_ASH -> {
        val v = 86 + (tint and 31)
        (0xFF shl 24) or (v shl 16) or (v shl 8) or (v - 4).coerceAtLeast(60)
      }
      PixelAlchemyEngine.MAT_CRUST -> {
        // Dark striated volcanic basalt rock
        val stripe = if ((tint and 7) == 0) 24 else 0
        val r = 68 + (tint and 19) + stripe
        val g = 60 + (tint and 15) + stripe
        val b = 64 + (tint and 15) + stripe
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
      }
      else -> BLACK
    }

  private fun cellNoise(idx: Int, tick: Int): Int {
    val h = (idx * 374761393) + (tick * 668265263)
    return (h xor (h ushr 13)) ushr 4
  }

  private fun addGlow(pix: IntArray, idx: Int, dr: Int, dg: Int, db: Int) {
    val c = pix[idx]
    val r = (((c ushr 16) and 0xFF) + dr).coerceAtMost(255)
    val g = (((c ushr 8) and 0xFF) + dg).coerceAtMost(255)
    val b = ((c and 0xFF) + db).coerceAtMost(255)
    pix[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
  }

  private fun blendPixel(pix: IntArray, idx: Int, rgb: Int, alpha: Float) {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0.02f) return
    val dst = pix[idx]
    val dr = (dst ushr 16) and 0xFF
    val dg = (dst ushr 8) and 0xFF
    val db = dst and 0xFF
    val sr = (rgb ushr 16) and 0xFF
    val sg = (rgb ushr 8) and 0xFF
    val sb = rgb and 0xFF
    val r = (dr + (sr * a).toInt()).coerceAtMost(255)
    val g = (dg + (sg * a).toInt()).coerceAtMost(255)
    val b = (db + (sb * a).toInt()).coerceAtMost(255)
    pix[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
  }

  private fun stampMortarsIntoGrid(
    pix: IntArray,
    gw: Int,
    gh: Int,
    sx: Float,
    sy: Float,
    engine: FireworksEngine,
  ) {
    if (engine.activeMortarCount == 0) return
    val mortars = engine.mortars
    for (i in mortars.indices) {
      val m = mortars[i]
      if (!m.active) continue
      val gx = (m.x * sx).roundToInt()
      val gy = (m.y * sy).roundToInt()
      if (gx in 1 until gw - 1 && gy in 1 until gh - 1) {
        val idx = gy * gw + gx
        pix[idx] = 0xFFFFFFFF.toInt()
        addGlow(pix, idx - 1, 140, 95, 32)
        addGlow(pix, idx + 1, 140, 95, 32)
        addGlow(pix, idx - gw, 140, 95, 32)
        addGlow(pix, idx + gw, 140, 95, 32)
      }
    }
  }

  private fun stampParticlesIntoGrid(
    pix: IntArray,
    gw: Int,
    gh: Int,
    sx: Float,
    sy: Float,
    engine: FireworksEngine,
  ) {
    val maxIdx = engine.highestActiveParticleIdx
    if (maxIdx < 0 || engine.activeParticleCount == 0) return

    val particles = engine.particles
    for (i in 0..maxIdx) {
      val p = particles[i]
      if (!p.active) continue
      val burnAge = p.age - p.igniteDelaySec
      if (burnAge < 0f) continue

      val progress = (burnAge / p.lifetime).coerceIn(0f, 1f)
      val oneMinus = 1f - progress
      var alpha = oneMinus * (0.45f + 0.55f * oneMinus)
      if (p.strobeFreq > 0f && progress > 0.14f) {
        val wave = sin(burnAge * p.strobeFreq + p.strobePhase)
        alpha *= (0.30f + 0.70f * (wave * 0.5f + 0.5f))
      }
      if (alpha <= 0.06f) continue

      val rgb =
        when {
          progress < p.coreHeatFraction -> 0xFFFFFF
          progress < 0.78f -> p.startColor and 0x00FFFFFF
          else -> p.endColor and 0x00FFFFFF
        }

      // Stamp 2 crisp pixel trail dots behind the burning star
      val count = p.trailCount
      if (count >= 2) {
        val maxPts = p.trailMaxCount
        val oldestIdx = (p.trailHead - (count - 1) + maxPts) % maxPts
        val midIdx = (oldestIdx + (count / 2)) % maxPts
        val tailRgb = p.tailColor and 0x00FFFFFF

        val tx1 = (p.trailX[oldestIdx] * sx).roundToInt()
        val ty1 = (p.trailY[oldestIdx] * sy).roundToInt()
        if (tx1 in 0 until gw && ty1 in 0 until gh) {
          blendPixel(pix, ty1 * gw + tx1, tailRgb, alpha * 0.42f)
        }
        val tx2 = (p.trailX[midIdx] * sx).roundToInt()
        val ty2 = (p.trailY[midIdx] * sy).roundToInt()
        if (tx2 in 0 until gw && ty2 in 0 until gh) {
          blendPixel(pix, ty2 * gw + tx2, rgb, alpha * 0.72f)
        }
      }

      // Crisp luminous star head pixel + subtle "+" halo on primary burning stars
      val gx = (p.x * sx).roundToInt()
      val gy = (p.y * sy).roundToInt()
      if (gx !in 0 until gw || gy !in 0 until gh) continue
      val idx = gy * gw + gx
      blendPixel(pix, idx, if (progress < 0.25f) 0xFFFFFF else rgb, alpha.coerceAtMost(1f))

      if (!p.isSubParticle && alpha > 0.35f && gx in 1 until gw - 1 && gy in 1 until gh - 1) {
        val haloA = alpha * 0.36f
        blendPixel(pix, idx - 1, rgb, haloA)
        blendPixel(pix, idx + 1, rgb, haloA)
        blendPixel(pix, idx - gw, rgb, haloA)
        blendPixel(pix, idx + gw, rgb, haloA)
      }
    }
  }

  private fun drawVoidSweepRing(
    nc: NativeCanvas,
    alchemyEngine: PixelAlchemyEngine,
    canvasW: Float,
    canvasH: Float,
    density: Float,
  ) {
    val p = alchemyEngine.voidSweepProgress
    val fade = (1f - p * 0.85f).coerceIn(0f, 1f)
    val cx = alchemyEngine.voidCenterXNorm * canvasW
    val cy = alchemyEngine.voidCenterYNorm * canvasH
    val maxR = kotlin.math.hypot(canvasW, canvasH)
    val radius = (maxR * p * 1.15f).coerceAtLeast(4f * density)

    // Outer dark-violet gravitational halo
    ringPaint.color = ((fade * 175f).toInt().coerceIn(0, 255) shl 24) or 0x7E3FF2
    ringPaint.strokeWidth = (10f * density * (1f - p * 0.5f)).coerceAtLeast(2f)
    nc.drawCircle(cx, cy, radius, ringPaint)

    // Crisp bright amethyst/white event horizon edge
    ringPaint.color = ((fade * 240f).toInt().coerceIn(0, 255) shl 24) or 0xE6CCFF
    ringPaint.strokeWidth = (3f * density).coerceAtLeast(1.5f)
    nc.drawCircle(cx, cy, radius, ringPaint)
  }

  fun release() {
    bitmap?.recycle()
    bitmap = null
    bmpW = 0
    bmpH = 0
  }
}
