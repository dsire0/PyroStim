package com.example.pyro

import android.graphics.Canvas as NativeCanvas
import android.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.example.ui.theme.IncandescentWhite
import kotlin.math.sin

/**
 * High-performance native Skia renderer for Pyro's Luminous OLED presentation mode.
 *
 * Eliminates Compose Canvas per-primitive overhead, per-frame RadialGradient allocations, and
 * heavy BlendMode.Plus framebuffer readbacks by rendering in clean back-to-front painter's order
 * on pure #000000 OLED black using pre-allocated native [Paint] and [NativePath] objects,
 * compressed tapered trails, and dynamic particle LOD.
 */
class LuminousOledRenderer {
  private val whiteCoreRgb = IncandescentWhite.toArgb() and 0x00FFFFFF

  private val fillPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }

  private val fastDotPaint =
    Paint().apply {
      isAntiAlias = false
      style = Paint.Style.FILL
    }

  private val trailButtPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.BUTT
    }

  private val trailRoundPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
    }

  private val ringPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
    }

  private val aircraft3D = Aircraft3DRenderer()

  fun drawScene(
    scope: DrawScope,
    engine: FireworksEngine,
    aircraftEngine: AircraftFlybyEngine,
    density: Float,
  ) {
    scope.drawIntoCanvas { composeCanvas ->
      val nc = composeCanvas.nativeCanvas
      drawFlashes(nc, engine, density)
      drawInserts(nc, engine, density)
      drawMortars(nc, engine, density)
      drawParticles(nc, engine)
      aircraft3D.drawOled3D(nc, aircraftEngine, density)
    }
  }

  private fun drawFlashes(nc: NativeCanvas, engine: FireworksEngine, density: Float) {
    val flashes = engine.flashes
    for (i in flashes.indices) {
      val f = flashes[i]
      if (!f.active) continue
      val t = (f.age / f.lifetime).coerceIn(0f, 1f)
      val fade = (1f - t) * (1f - t)
      val radius = (f.maxRadius * (0.42f + 0.58f * t)).coerceAtLeast(1f)
      val tintRgb = f.colorArgb and 0x00FFFFFF

      val coreBoost = if (f.isShockwaveRing) 0.72f else 0.34f
      val haloBoost = if (f.isShockwaveRing) 0.38f else 0.22f

      // 3-tier soft concentric atmospheric bloom (zero RadialGradient shader allocations)
      val outerAlpha = (haloBoost * 0.45f * fade * 255f).toInt().coerceIn(0, 255)
      if (outerAlpha > 2) {
        fillPaint.color = (outerAlpha shl 24) or tintRgb
        nc.drawCircle(f.x, f.y, radius, fillPaint)
      }

      val midAlpha = (haloBoost * 0.85f * fade * 255f).toInt().coerceIn(0, 255)
      if (midAlpha > 2) {
        fillPaint.color = (midAlpha shl 24) or tintRgb
        nc.drawCircle(f.x, f.y, radius * 0.56f, fillPaint)
      }

      val coreAlpha = (coreBoost * fade * 255f).toInt().coerceIn(0, 255)
      if (coreAlpha > 2) {
        fillPaint.color = (coreAlpha shl 24) or whiteCoreRgb
        nc.drawCircle(f.x, f.y, radius * 0.24f, fillPaint)
      }

      if (f.isShockwaveRing) {
        val ringAlpha = (0.50f * fade * 255f).toInt().coerceIn(0, 255)
        if (ringAlpha > 2) {
          val ringRadius = (f.maxRadius * (0.25f + 0.95f * t)).coerceAtLeast(1f)
          ringPaint.color = (ringAlpha shl 24) or whiteCoreRgb
          ringPaint.strokeWidth = (3.4f * density * (1f - t * 0.6f)).coerceAtLeast(1f)
          nc.drawCircle(f.x, f.y, ringRadius, ringPaint)
        }
      }
    }
  }

  private fun drawInserts(nc: NativeCanvas, engine: FireworksEngine, density: Float) {
    if (engine.activeInsertCount == 0) return
    val inserts = engine.inserts
    val r = 1.6f * density
    for (i in inserts.indices) {
      val ins = inserts[i]
      if (!ins.active) continue
      val rgb = ins.primaryMaterial.tailArgb and 0x00FFFFFF
      fillPaint.color = (115 shl 24) or rgb
      nc.drawCircle(ins.x, ins.y, r, fillPaint)
    }
  }

  private fun drawMortars(nc: NativeCanvas, engine: FireworksEngine, density: Float) {
    if (engine.activeMortarCount == 0) return
    val mortars = engine.mortars
    for (i in mortars.indices) {
      val m = mortars[i]
      if (!m.active) continue
      val tailRgb = m.tailColor and 0x00FFFFFF
      val count = m.trailCount
      if (count >= 2) {
        val oldestIdx =
          (m.trailHead - (count - 1) + FireworksEngine.MAX_MORTAR_TRAIL) %
            FireworksEngine.MAX_MORTAR_TRAIL
        val midIdx = (oldestIdx + (count / 2)) % FireworksEngine.MAX_MORTAR_TRAIL
        val newestIdx = m.trailHead

        // Tail segment
        trailButtPaint.color = (110 shl 24) or tailRgb
        trailButtPaint.strokeWidth = 2.0f * density
        nc.drawLine(
          m.trailX[oldestIdx],
          m.trailY[oldestIdx],
          m.trailX[midIdx],
          m.trailY[midIdx],
          trailButtPaint,
        )

        // Bright mid-to-head comet streak
        trailRoundPaint.color = (210 shl 24) or tailRgb
        trailRoundPaint.strokeWidth = 3.2f * density
        nc.drawLine(
          m.trailX[midIdx],
          m.trailY[midIdx],
          m.trailX[newestIdx],
          m.trailY[newestIdx],
          trailRoundPaint,
        )

        // Hot white core right behind mortar head
        trailRoundPaint.color = (230 shl 24) or whiteCoreRgb
        trailRoundPaint.strokeWidth = 2.8f * density
        nc.drawLine(m.trailX[newestIdx], m.trailY[newestIdx], m.x, m.y, trailRoundPaint)
      }

      // Luminous mortar comet head
      fillPaint.color = (96 shl 24) or tailRgb
      nc.drawCircle(m.x, m.y, 7.2f * density, fillPaint)
      fillPaint.color = (250 shl 24) or whiteCoreRgb
      nc.drawCircle(m.x, m.y, 2.6f * density, fillPaint)
    }
  }

  private fun drawParticles(nc: NativeCanvas, engine: FireworksEngine) {
    val activeCount = engine.activeParticleCount
    if (activeCount == 0) return

    val maxIdx = engine.highestActiveParticleIdx
    if (maxIdx < 0) return

    // Dynamic LOD keeps frame times ultra-flat from 1 firework up to massive 2-finger finales
    val drawOuterHalos = activeCount <= 600
    val allowThreeSegTrails = activeCount <= 650
    val allowTwoSegTrails = activeCount <= 1350

    val particles = engine.particles
    for (i in 0..maxIdx) {
      val p = particles[i]
      if (!p.active) continue

      val burnAge = p.age - p.igniteDelaySec
      if (burnAge < 0f) continue

      val progress = (burnAge / p.lifetime).coerceIn(0f, 1f)
      val oneMinusP = 1f - progress
      // Fast algebraic approximation of (1 - progress)^1.42 (avoids costly Math.pow per particle)
      var alpha = oneMinusP * (0.42f + 0.58f * oneMinusP)

      val depthLum = (0.84f + p.z * 0.00055f).coerceIn(0.55f, 1.15f)
      alpha *= depthLum

      if (p.strobeFreq > 0f && progress > 0.14f) {
        val wave = sin(burnAge * p.strobeFreq + p.strobePhase)
        alpha *= (0.30f + 0.70f * (wave * 0.5f + 0.5f))
      }

      val clampedAlpha = alpha.coerceIn(0f, 1f)
      if (clampedAlpha <= 0.02f) continue

      val argb =
        when {
          progress < p.coreHeatFraction -> {
            val k = progress / p.coreHeatFraction.coerceAtLeast(0.01f)
            lerpRgb(whiteCoreRgb, p.startColor, k)
          }
          progress < 0.80f -> {
            val k = (progress - p.coreHeatFraction) / (0.80f - p.coreHeatFraction)
            lerpRgb(p.startColor, p.endColor, k)
          }
          else -> {
            val k = (progress - 0.80f) / 0.20f
            lerpRgb(p.endColor, p.tailColor, k * 0.65f)
          }
        }
      val starRgb = argb and 0x00FFFFFF

      // 1. Compressed tapered luminous trail (1 to 3 draw calls instead of 10+)
      val count = p.trailCount
      if (count >= 2) {
        val maxPts = p.trailMaxCount
        val oldestIdx = (p.trailHead - (count - 1) + maxPts) % maxPts
        val tailRgb = lerpRgb(starRgb, p.tailColor, 0.35f) and 0x00FFFFFF

        if (p.isSubParticle || count <= 3 || !allowTwoSegTrails) {
          // Single fast streak from oldest trail point to live particle head
          val a = (clampedAlpha * 0.62f * 255f).toInt().coerceIn(0, 255)
          if (a > 4) {
            trailButtPaint.color = (a shl 24) or tailRgb
            trailButtPaint.strokeWidth = (p.radius * 1.05f).coerceAtLeast(1f)
            nc.drawLine(p.trailX[oldestIdx], p.trailY[oldestIdx], p.x, p.y, trailButtPaint)
          }
        } else if (count >= 7 && allowThreeSegTrails) {
          // 3-segment smooth tapered arc for long willow/brocade/chrysanthemum tails
          val idx1 = (oldestIdx + (count / 3)) % maxPts
          val idx2 = (oldestIdx + ((count * 2) / 3)) % maxPts
          val x0 = p.trailX[oldestIdx]
          val y0 = p.trailY[oldestIdx]
          val x1 = p.trailX[idx1]
          val y1 = p.trailY[idx1]
          val x2 = p.trailX[idx2]
          val y2 = p.trailY[idx2]

          val a1 = (clampedAlpha * 0.24f * 255f).toInt().coerceIn(0, 255)
          if (a1 > 4) {
            trailButtPaint.color = (a1 shl 24) or tailRgb
            trailButtPaint.strokeWidth = (p.radius * 0.68f).coerceAtLeast(1f)
            nc.drawLine(x0, y0, x1, y1, trailButtPaint)
          }

          val a2 = (clampedAlpha * 0.54f * 255f).toInt().coerceIn(0, 255)
          if (a2 > 4) {
            trailButtPaint.color = (a2 shl 24) or tailRgb
            trailButtPaint.strokeWidth = (p.radius * 1.08f).coerceAtLeast(1.1f)
            nc.drawLine(x1, y1, x2, y2, trailButtPaint)
          }

          val a3 = (clampedAlpha * 0.84f * 255f).toInt().coerceIn(0, 255)
          if (a3 > 4) {
            trailRoundPaint.color = (a3 shl 24) or starRgb
            trailRoundPaint.strokeWidth = (p.radius * 1.42f).coerceAtLeast(1.2f)
            nc.drawLine(x2, y2, p.x, p.y, trailRoundPaint)
          }
        } else {
          // 2-segment tapered luminous comet tail
          val midIdx = (oldestIdx + (count / 2)) % maxPts
          val mx = p.trailX[midIdx]
          val my = p.trailY[midIdx]

          val a1 = (clampedAlpha * 0.34f * 255f).toInt().coerceIn(0, 255)
          if (a1 > 4) {
            trailButtPaint.color = (a1 shl 24) or tailRgb
            trailButtPaint.strokeWidth = (p.radius * 0.84f).coerceAtLeast(1f)
            nc.drawLine(p.trailX[oldestIdx], p.trailY[oldestIdx], mx, my, trailButtPaint)
          }

          val a2 = (clampedAlpha * 0.80f * 255f).toInt().coerceIn(0, 255)
          if (a2 > 4) {
            trailRoundPaint.color = (a2 shl 24) or starRgb
            trailRoundPaint.strokeWidth = (p.radius * 1.38f).coerceAtLeast(1.2f)
            nc.drawLine(mx, my, p.x, p.y, trailRoundPaint)
          }
        }
      }

      // 2. Luminous star head (outer glow halo -> bright body -> incandescent core)
      val liveRadius = (p.radius * (1.05f - 0.35f * progress)).coerceAtLeast(0.8f)

      if (drawOuterHalos && !p.isSubParticle && clampedAlpha > 0.22f && liveRadius > 1.5f) {
        val haloAlpha = (clampedAlpha * 0.22f * 255f).toInt().coerceIn(0, 255)
        if (haloAlpha > 4) {
          fillPaint.color = (haloAlpha shl 24) or starRgb
          nc.drawCircle(p.x, p.y, liveRadius * 2.25f, fillPaint)
        }
      }

      val bodyAlpha = (clampedAlpha * 0.96f * 255f).toInt().coerceIn(0, 255)
      val headPaint = if (liveRadius < 1.55f) fastDotPaint else fillPaint
      headPaint.color = (bodyAlpha shl 24) or starRgb
      nc.drawCircle(p.x, p.y, liveRadius * 1.12f, headPaint)

      if (progress < 0.68f && (!p.isSubParticle || liveRadius > 1.7f)) {
        val coreAlpha = (clampedAlpha * (1f - progress * 0.8f) * 0.92f * 255f).toInt().coerceIn(0, 255)
        if (coreAlpha > 8) {
          fillPaint.color = (coreAlpha shl 24) or whiteCoreRgb
          nc.drawCircle(p.x, p.y, liveRadius * 0.50f, fillPaint)
        }
      }
    }
  }

  // 3D aircraft & 3D debris rendering delegated to shared Aircraft3DRenderer.drawOled3D.

  private fun lerpRgb(start: Int, end: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    val sr = (start ushr 16) and 0xFF
    val sg = (start ushr 8) and 0xFF
    val sb = start and 0xFF
    val er = (end ushr 16) and 0xFF
    val eg = (end ushr 8) and 0xFF
    val eb = end and 0xFF

    val r = (sr + ((er - sr) * k).toInt()).coerceIn(0, 255)
    val g = (sg + ((eg - sg) * k).toInt()).coerceIn(0, 255)
    val b = (sb + ((eb - sb) * k).toInt()).coerceIn(0, 255)
    return (r shl 16) or (g shl 8) or b
  }
}
