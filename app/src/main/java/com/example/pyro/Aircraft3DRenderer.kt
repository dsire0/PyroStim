package com.example.pyro

import android.graphics.Canvas as NativeCanvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** Pixel-art quantization & shading profile for 3D pixel aircraft across non-OLED modes. */
enum class Pixel3DStyle {
  RETRO_8BIT,
  RETRO_16BIT,
  ALCHEMY,
}

/**
 * Shared zero-allocation 3D aircraft and 3D debris renderer powering all four Pyro modes:
 * - OLED Mode: luminous faceted 3D polygons with glowing edges & 3D perspective rotor rings.
 * - 8-Bit / 16-Bit / Alchemy Modes: true 3D scanline-rasterized pixel objects with mode-authentic
 *   quantized shading, Bayer dithering, glowing pixel thrusters, and tumbling 3D pixel debris.
 */
class Aircraft3DRenderer {
  companion object {
    private const val TWO_PI = (PI * 2.0).toFloat()
  }

  private val projector = Aircraft3DProjector()
  private val triPath = Path()

  private val facetPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }
  private val edgeGlowPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }
  private val edgeCorePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }
  private val pixelPaint =
    Paint().apply {
      isAntiAlias = false
      style = Paint.Style.FILL
    }

  /** Draws all active 3D aircraft and 3D tumbling debris in OLED luminous faceted polygon style. */
  fun drawOled3D(
    nc: NativeCanvas,
    aircraftEngine: AircraftFlybyEngine,
    density: Float,
  ) {
    if (aircraftEngine.activePlaneCount == 0 && aircraftEngine.activeDebrisCount == 0) return

    // 1. Tumbling 3D faceted debris shards (drawn underneath live craft)
    if (aircraftEngine.activeDebrisCount > 0) {
      drawOledDebris(nc, aircraftEngine.debris, density)
    }

    // 2. Active rotating 3D aircraft
    if (aircraftEngine.activePlaneCount == 0) return
    val planes = aircraftEngine.planes
    edgeGlowPaint.strokeWidth = 3.8f * density
    edgeCorePaint.strokeWidth = 1.35f * density

    for (i in planes.indices) {
      val plane = planes[i]
      if (!plane.active || !plane.visible) continue

      val mesh = Aircraft3DCatalog.meshFor(plane.spec.type)
      val scalePx = plane.wingspanPx * 0.54f * (1f + plane.z * 0.38f)
      val accentArgb = plane.streamer.primaryMaterial.primaryArgb
      val accentRgb = accentArgb and 0x00FFFFFF
      val flash = (plane.hitFlashSec / 0.11f).coerceIn(0f, 1f)
      val spinAlert = if (plane.damageStage == AircraftDamageStage.SPINOUT) 0.55f else 0f
      val hotBoost = max(flash, spinAlert * (0.5f + 0.5f * sin(plane.ageSec * 28f)))

      projector.projectMesh(
        mesh = mesh,
        centerX = plane.x,
        centerY = plane.y,
        scalePx = scalePx,
        yawRad = plane.headingRad,
        pitchRad = plane.pitchRad,
        rollRad = plane.rollRad,
      )

      val sx = projector.sx
      val sy = projector.sy
      val ta = mesh.triA
      val tb = mesh.triB
      val tc = mesh.triC
      val roles = mesh.triRole
      val visCount = projector.visibleTriCount

      // Painter's-sorted faceted 3D polygons (deep luminous dark metallic tinted by accent)
      for (v in 0 until visCount) {
        val tIdx = projector.sortedTriIdx[v]
        val light = projector.triLight[v]
        val isUnder = projector.triUnderside[v]
        val a = ta[tIdx]
        val b = tb[tIdx]
        val c = tc[tIdx]

        facetPaint.color = shadeOledFacet(roles[tIdx], accentRgb, light, hotBoost, isUnder)
        triPath.rewind()
        triPath.moveTo(sx[a], sy[a])
        triPath.lineTo(sx[b], sy[b])
        triPath.lineTo(sx[c], sy[c])
        triPath.close()
        nc.drawPath(triPath, facetPaint)
      }

      // Luminous glowing edges along visible structural creases & silhouettes (no back-face X-ray bleed)
      val eA = mesh.edgeA
      val eB = mesh.edgeB
      val vVis = projector.vertVisible
      val vTri = projector.vertInTri
      val edgeGlowColor =
        if (hotBoost > 0.25f) {
          (165 shl 24) or 0xFF8833
        } else {
          (118 shl 24) or accentRgb
        }
      val edgeCoreColor =
        if (hotBoost > 0.45f) {
          0xFFFFFFFF.toInt()
        } else {
          lerpRgb(accentRgb, 0xFFFFFF, 0.72f) or (235 shl 24)
        }

      edgeGlowPaint.color = edgeGlowColor
      edgeCorePaint.color = edgeCoreColor
      for (e in 0 until mesh.edgeCount) {
        val a = eA[e]
        val b = eB[e]
        if ((vTri[a] && !vVis[a]) || (vTri[b] && !vVis[b])) continue
        val x0 = sx[a]; val y0 = sy[a]
        val x1 = sx[b]; val y1 = sy[b]
        nc.drawLine(x0, y0, x1, y1, edgeGlowPaint)
        nc.drawLine(x0, y0, x1, y1, edgeCorePaint)
      }

      // 3D-projected incandescent engine nozzles
      val outerR = 4.4f * density * (1f + plane.z * 0.25f)
      val innerR = 1.9f * density * (1f + plane.z * 0.25f)
      for (mount in mesh.engines) {
        projector.projectPoint(mount.x, mount.y, mount.z, plane.x, plane.y, scalePx) { ex, ey, _ ->
          facetPaint.color = (145 shl 24) or accentRgb
          nc.drawCircle(ex, ey, outerR, facetPaint)
          facetPaint.color = 0xFAFFFFFF.toInt()
          nc.drawCircle(ex, ey, innerR, facetPaint)
        }
      }

      // 3D perspective-tilted helicopter spinning rotor discs & blades
      if (mesh.rotors.isNotEmpty()) {
        drawOled3DRotors(nc, mesh, plane, scalePx, accentRgb, density)
      }
    }
  }

  private fun drawOled3DRotors(
    nc: NativeCanvas,
    mesh: Aircraft3DMesh,
    plane: AircraftFlybyEngine.ActiveAircraft,
    scalePx: Float,
    accentRgb: Int,
    density: Float,
  ) {
    val ringSegments = 18
    for (rotor in mesh.rotors) {
      val rLocal = rotor.radiusFrac

      // Projected tilted 3D rotor disc perimeter ellipse
      triPath.rewind()
      for (s in 0..ringSegments) {
        val ang = (s.toFloat() / ringSegments) * TWO_PI
        val lx = rotor.x + cos(ang) * rLocal
        val ly = rotor.y + sin(ang) * rLocal
        projector.projectPoint(lx, ly, rotor.z, plane.x, plane.y, scalePx) { px, py, _ ->
          if (s == 0) triPath.moveTo(px, py) else triPath.lineTo(px, py)
        }
      }
      edgeGlowPaint.strokeWidth = 2.4f * density
      edgeGlowPaint.color = (62 shl 24) or accentRgb
      nc.drawPath(triPath, edgeGlowPaint)
      edgeCorePaint.strokeWidth = 0.9f * density
      edgeCorePaint.color = (44 shl 24) or 0xFFFFFF
      nc.drawPath(triPath, edgeCorePaint)

      // 3D spinning rotor blades
      var hubX = plane.x
      var hubY = plane.y
      projector.projectPoint(rotor.x, rotor.y, rotor.z, plane.x, plane.y, scalePx) { hx, hy, _ ->
        hubX = hx
        hubY = hy
      }
      val baseAngle = plane.rotorPhaseRad * rotor.spinDirection
      val step = TWO_PI / rotor.bladeCount
      edgeGlowPaint.strokeWidth = 3.2f * density
      edgeGlowPaint.color = (115 shl 24) or accentRgb
      edgeCorePaint.strokeWidth = 1.35f * density
      edgeCorePaint.color = (232 shl 24) or 0xFFFFFF

      for (b in 0 until rotor.bladeCount) {
        val ang = baseAngle + b * step
        val lx = rotor.x + cos(ang) * rLocal
        val ly = rotor.y + sin(ang) * rLocal
        projector.projectPoint(lx, ly, rotor.z, plane.x, plane.y, scalePx) { bx, by, _ ->
          nc.drawLine(hubX, hubY, bx, by, edgeGlowPaint)
          nc.drawLine(hubX, hubY, bx, by, edgeCorePaint)
        }
      }

      facetPaint.color = 0xFAFFFFFF.toInt()
      nc.drawCircle(hubX, hubY, 2.2f * density, facetPaint)
    }
  }

  private fun drawOledDebris(
    nc: NativeCanvas,
    debris: Array<AircraftFlybyEngine.ActiveDebris>,
    density: Float,
  ) {
    edgeCorePaint.strokeWidth = 1.25f * density
    for (i in debris.indices) {
      val d = debris[i]
      if (!d.active) continue
      val alpha = (d.emberHeat * 255f).toInt().coerceIn(0, 255)
      if (alpha < 12) continue

      projector.setOrientation(d.rz, d.ry, d.rx)
      val s = d.sizePx * (0.72f + d.emberHeat * 0.35f)
      var x0 = 0f; var y0 = 0f
      var x1 = 0f; var y1 = 0f
      var x2 = 0f; var y2 = 0f
      projector.projectPoint(1.0f, 0.0f, 0.1f, d.x, d.y, s) { px, py, _ -> x0 = px; y0 = py }
      projector.projectPoint(-0.7f, 0.85f, -0.15f, d.x, d.y, s) { px, py, _ -> x1 = px; y1 = py }
      projector.projectPoint(-0.6f, -0.75f, 0.25f, d.x, d.y, s) { px, py, _ -> x2 = px; y2 = py }

      val rgb = lerpRgb(d.accentArgb and 0x00FFFFFF, 0xFFDD88, d.emberHeat * 0.65f)
      facetPaint.color = ((alpha * 0.65f).toInt() shl 24) or lerpRgb(0x181C28, rgb, d.emberHeat * 0.7f)
      triPath.rewind()
      triPath.moveTo(x0, y0)
      triPath.lineTo(x1, y1)
      triPath.lineTo(x2, y2)
      triPath.close()
      nc.drawPath(triPath, facetPaint)

      edgeCorePaint.color = (alpha shl 24) or lerpRgb(rgb, 0xFFFFFF, d.emberHeat * 0.55f)
      nc.drawPath(triPath, edgeCorePaint)
    }
  }

  /**
   * Draws all active 3D aircraft and 3D tumbling debris as true 3D pixel-rasterized objects
   * for 8-Bit, 16-Bit, and Pixel Alchemy modes.
   */
  fun drawPixel3D(
    nc: NativeCanvas,
    aircraftEngine: AircraftFlybyEngine,
    pixelSize: Float,
    style: Pixel3DStyle,
    frameSeed: Long,
  ) {
    if (aircraftEngine.activePlaneCount == 0 && aircraftEngine.activeDebrisCount == 0) return
    val px = pixelSize.coerceAtLeast(2.4f)

    // 1. Tumbling 3D pixel debris chunks
    if (aircraftEngine.activeDebrisCount > 0) {
      drawPixelDebris(nc, aircraftEngine.debris, px, style)
    }

    // 2. Rotating 3D pixel aircraft
    if (aircraftEngine.activePlaneCount == 0) return
    val planes = aircraftEngine.planes

    for (i in planes.indices) {
      val plane = planes[i]
      if (!plane.active || !plane.visible) continue

      val mesh = Aircraft3DCatalog.meshFor(plane.spec.type)
      val scalePx = plane.wingspanPx * 0.55f * (1f + plane.z * 0.36f)
      val accentRgb = plane.streamer.primaryMaterial.primaryArgb and 0x00FFFFFF
      val flash = (plane.hitFlashSec / 0.11f).coerceIn(0f, 1f)
      val spinPulse =
        if (plane.damageStage == AircraftDamageStage.SPINOUT && ((frameSeed shr 1) and 1L) == 0L) 0.55f
        else 0f
      val hotBoost = max(flash, spinPulse)

      // Subtle retro angle quantization in 8-Bit mode for crisp arcade Super-FX 3D step feel
      val yaw: Float
      val pitch: Float
      val roll: Float
      if (style == Pixel3DStyle.RETRO_8BIT) {
        val step = (PI / 24.0).toFloat()
        yaw = (plane.headingRad / step).roundToInt() * step
        pitch = (plane.pitchRad / step).roundToInt() * step
        roll = (plane.rollRad / step).roundToInt() * step
      } else {
        yaw = plane.headingRad
        pitch = plane.pitchRad
        roll = plane.rollRad
      }

      projector.projectMesh(
        mesh = mesh,
        centerX = plane.x,
        centerY = plane.y,
        scalePx = scalePx,
        yawRad = yaw,
        pitchRad = pitch,
        rollRad = roll,
      )

      val sx = projector.sx
      val sy = projector.sy
      val ta = mesh.triA
      val tb = mesh.triB
      val tc = mesh.triC
      val roles = mesh.triRole
      val visCount = projector.visibleTriCount

      // Scanline-fill every visible 3D triangle onto the quantized pixel grid
      for (v in 0 until visCount) {
        val tIdx = projector.sortedTriIdx[v]
        val light = projector.triLight[v]
        val a = ta[tIdx]
        val b = tb[tIdx]
        val c = tc[tIdx]

        val isUnder = projector.triUnderside[v]
        val primaryColor = shadePixelFacet(roles[tIdx], accentRgb, light, hotBoost, style, altDither = false, isUnderside = isUnder)
        val ditherColor =
          if (style == Pixel3DStyle.RETRO_16BIT) {
            shadePixelFacet(roles[tIdx], accentRgb, (light - 0.14f).coerceAtLeast(0.15f), hotBoost, style, altDither = true, isUnderside = isUnder)
          } else {
            primaryColor
          }
        val useDither = style == Pixel3DStyle.RETRO_16BIT && light in 0.30f..0.78f && primaryColor != ditherColor

        projector.rasterizeTriangleSpans(sx[a], sy[a], sx[b], sy[b], sx[c], sy[c], px) { gy, gxMin, gxMax ->
          val top = gy * px
          val bot = top + px + 0.45f
          if (!useDither) {
            pixelPaint.color = primaryColor
            nc.drawRect(gxMin * px, top, (gxMax + 1) * px + 0.45f, bot, pixelPaint)
          } else {
            // Subtle 2x2 checkerboard metallic shading on angled 16-bit facets
            pixelPaint.color = primaryColor
            nc.drawRect(gxMin * px, top, (gxMax + 1) * px + 0.45f, bot, pixelPaint)
            pixelPaint.color = ditherColor
            var gx = gxMin
            if (((gx + gy) and 1) != 0) gx++
            while (gx <= gxMax) {
              nc.drawRect(gx * px, top, (gx + 1) * px + 0.3f, bot, pixelPaint)
              gx += 2
            }
          }
        }
      }

      // Crisp 1-pixel rim edges on visible structural silhouette edges (no occluded back-face bleed)
      val rimColor =
        when {
          hotBoost > 0.4f -> 0xFFFFFFFF.toInt()
          style == Pixel3DStyle.RETRO_8BIT -> 0xFFFCFCFC.toInt()
          style == Pixel3DStyle.RETRO_16BIT -> (0xFF shl 24) or lerpRgb(accentRgb, 0xFFFFFF, 0.55f)
          else -> (0xEE shl 24) or lerpRgb(accentRgb, 0xDCE6F2, 0.65f)
        }
      val eA = mesh.edgeA
      val eB = mesh.edgeB
      val vVis = projector.vertVisible
      val vTri = projector.vertInTri
      for (e in 0 until mesh.edgeCount) {
        val a = eA[e]
        val b = eB[e]
        if ((vTri[a] && !vVis[a]) || (vTri[b] && !vVis[b])) continue
        plotPixelSegment(nc, sx[a], sy[a], sx[b], sy[b], px, rimColor, stepMul = 1.05f)
      }

      // Glowing 3D pixel engine nozzles
      for (mount in mesh.engines) {
        projector.projectPoint(mount.x, mount.y, mount.z, plane.x, plane.y, scalePx) { ex, ey, _ ->
          val gx = (ex / px).roundToInt() * px
          val gy = (ey / px).roundToInt() * px
          pixelPaint.color = (0xDD shl 24) or accentRgb
          nc.drawRect(gx - px * 0.5f, gy - px * 0.5f, gx + px * 1.5f, gy + px * 1.5f, pixelPaint)
          pixelPaint.color = 0xFFFFF8CC.toInt()
          nc.drawRect(gx, gy, gx + px, gy + px, pixelPaint)
        }
      }

      // 3D perspective-tilted spinning pixel helicopter rotors!
      if (mesh.rotors.isNotEmpty()) {
        drawPixel3DRotors(nc, mesh, plane, scalePx, px, accentRgb, style, frameSeed)
      }
    }
  }

  private fun drawPixel3DRotors(
    nc: NativeCanvas,
    mesh: Aircraft3DMesh,
    plane: AircraftFlybyEngine.ActiveAircraft,
    scalePx: Float,
    px: Float,
    accentRgb: Int,
    style: Pixel3DStyle,
    frameSeed: Long,
  ) {
    val bladeColor =
      when (style) {
        Pixel3DStyle.RETRO_8BIT -> if ((frameSeed and 1L) == 0L) 0xFFFCFCFC.toInt() else 0xFFA4B8D8.toInt()
        Pixel3DStyle.RETRO_16BIT -> 0xE6E8F0FF.toInt()
        Pixel3DStyle.ALCHEMY -> 0xD8E4EEF8.toInt()
      }
    val tipColor = (0xFF shl 24) or accentRgb

    for (rotor in mesh.rotors) {
      val rLocal = rotor.radiusFrac
      var hubX = plane.x
      var hubY = plane.y
      projector.projectPoint(rotor.x, rotor.y, rotor.z, plane.x, plane.y, scalePx) { hx, hy, _ ->
        hubX = hx
        hubY = hy
      }

      // Subtle dashed 3D perspective pixel rotor disc ring for 16-bit & Alchemy
      if (style != Pixel3DStyle.RETRO_8BIT) {
        val dots = 14
        pixelPaint.color = 0x669EB4CC
        for (d in 0 until dots) {
          if (((d + frameSeed.toInt()) and 1) != 0) continue
          val ang = (d.toFloat() / dots) * TWO_PI
          val lx = rotor.x + cos(ang) * rLocal
          val ly = rotor.y + sin(ang) * rLocal
          projector.projectPoint(lx, ly, rotor.z, plane.x, plane.y, scalePx) { rx, ry, _ ->
            val gx = (rx / px).roundToInt() * px
            val gy = (ry / px).roundToInt() * px
            nc.drawRect(gx, gy, gx + px, gy + px, pixelPaint)
          }
        }
      }

      val baseAngle = plane.rotorPhaseRad * rotor.spinDirection
      val step = TWO_PI / rotor.bladeCount
      for (b in 0 until rotor.bladeCount) {
        val ang = baseAngle + b * step
        val lx = rotor.x + cos(ang) * rLocal
        val ly = rotor.y + sin(ang) * rLocal
        projector.projectPoint(lx, ly, rotor.z, plane.x, plane.y, scalePx) { bx, by, _ ->
          plotPixelSegment(nc, hubX, hubY, bx, by, px, bladeColor, stepMul = 1.0f)
          val tx = (bx / px).roundToInt() * px
          val ty = (by / px).roundToInt() * px
          pixelPaint.color = tipColor
          nc.drawRect(tx, ty, tx + px, ty + px, pixelPaint)
        }
      }

      val hx = (hubX / px).roundToInt() * px
      val hy = (hubY / px).roundToInt() * px
      pixelPaint.color = 0xFFFFEE66.toInt()
      nc.drawRect(hx, hy, hx + px, hy + px, pixelPaint)
    }
  }

  private fun drawPixelDebris(
    nc: NativeCanvas,
    debris: Array<AircraftFlybyEngine.ActiveDebris>,
    px: Float,
    style: Pixel3DStyle,
  ) {
    for (i in debris.indices) {
      val d = debris[i]
      if (!d.active) continue
      val heat = d.emberHeat
      if (heat < 0.06f) continue

      projector.setOrientation(d.rz, d.ry, d.rx)
      val s = d.sizePx * (0.72f + heat * 0.35f)
      var x0 = 0f; var y0 = 0f
      var x1 = 0f; var y1 = 0f
      var x2 = 0f; var y2 = 0f
      projector.projectPoint(1.0f, 0.0f, 0.1f, d.x, d.y, s) { ax, ay, _ -> x0 = ax; y0 = ay }
      projector.projectPoint(-0.7f, 0.85f, -0.15f, d.x, d.y, s) { ax, ay, _ -> x1 = ax; y1 = ay }
      projector.projectPoint(-0.6f, -0.75f, 0.25f, d.x, d.y, s) { ax, ay, _ -> x2 = ax; y2 = ay }

      val alpha = (heat * 255f).toInt().coerceIn(28, 255)
      val baseRgb =
        when (style) {
          Pixel3DStyle.RETRO_8BIT -> if (heat > 0.55f) 0xFFAA22 else 0x8C96A8
          else -> lerpRgb(0x66707E, d.accentArgb and 0x00FFFFFF, heat * 0.85f)
        }
      pixelPaint.color = (alpha shl 24) or baseRgb
      projector.rasterizeTriangleSpans(x0, y0, x1, y1, x2, y2, px) { gy, gxMin, gxMax ->
        nc.drawRect(gxMin * px, gy * px, (gxMax + 1) * px + 0.4f, (gy + 1) * px + 0.4f, pixelPaint)
      }
    }
  }

  private fun plotPixelSegment(
    nc: NativeCanvas,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    px: Float,
    color: Int,
    stepMul: Float,
  ) {
    val dx = x1 - x0
    val dy = y1 - y0
    val dist = kotlin.math.hypot(dx, dy)
    val steps = (dist / (px * stepMul)).roundToInt().coerceIn(1, 36)
    pixelPaint.color = color
    for (s in 0..steps) {
      val t = s.toFloat() / steps.toFloat()
      val gx = ((x0 + dx * t) / px).roundToInt() * px
      val gy = ((y0 + dy * t) / px).roundToInt() * px
      nc.drawRect(gx, gy, gx + px + 0.35f, gy + px + 0.35f, pixelPaint)
    }
  }

  private fun shadeOledFacet(
    role: Byte,
    accentRgb: Int,
    light: Float,
    hotBoost: Float,
    isUnderside: Boolean,
  ): Int {
    // Rich dark luminous facets so every 3D plane pops sharply on pure #000000 while showcasing glowing edges
    val baseRgb =
      when (role) {
        MeshRole.CANOPY -> lerpRgb(0x164E70, 0x8CE8FF, light)
        MeshRole.TAIL_FIN,
        MeshRole.ACCENT -> lerpRgb(0x161B2A, accentRgb, 0.25f + light * 0.50f)
        MeshRole.WING -> lerpRgb(0x141926, lerpRgb(0x526480, accentRgb, 0.32f), light)
        else -> lerpRgb(0x1A2132, lerpRgb(0x7084A6, accentRgb, 0.26f), light)
      }
    val toned = if (isUnderside) lerpRgb(baseRgb, 0x0B1020, 0.34f) else baseRgb
    val finalRgb = if (hotBoost > 0.02f) lerpRgb(toned, 0xFFE8A8, hotBoost * 0.85f) else toned
    return (0xE8 shl 24) or finalRgb
  }

  private fun shadePixelFacet(
    role: Byte,
    accentRgb: Int,
    light: Float,
    hotBoost: Float,
    style: Pixel3DStyle,
    altDither: Boolean,
    isUnderside: Boolean,
  ): Int {
    val qLight =
      when (style) {
        Pixel3DStyle.RETRO_8BIT ->
          when {
            light > 0.72f -> 0.96f
            light > 0.44f -> 0.62f
            else -> 0.30f
          }
        Pixel3DStyle.RETRO_16BIT -> ((light * 5f).roundToInt() / 5f).coerceIn(0.20f, 1.0f)
        Pixel3DStyle.ALCHEMY -> ((light * 4f).roundToInt() / 4f).coerceIn(0.22f, 0.98f)
      }

    val rawRgb =
      when (role) {
        MeshRole.CANOPY ->
          if (style == Pixel3DStyle.RETRO_8BIT) 0x38D8FF else lerpRgb(0x1E6C8E, 0x9CF4FF, qLight)
        MeshRole.TAIL_FIN,
        MeshRole.ACCENT -> lerpRgb(0x2A3244, accentRgb, 0.38f + qLight * 0.60f)
        MeshRole.WING ->
          when (style) {
            Pixel3DStyle.ALCHEMY -> lerpRgb(0x3B4450, 0xB8C6D6, qLight)
            else -> lerpRgb(0x323E56, lerpRgb(0xAEBED8, accentRgb, 0.22f), qLight)
          }
        else ->
          when (style) {
            Pixel3DStyle.ALCHEMY -> lerpRgb(0x46505E, 0xD8E2EE, qLight)
            else -> lerpRgb(0x3E4B64, 0xE6EEFA, qLight)
          }
      }

    val toned = if (isUnderside) lerpRgb(rawRgb, 0x161E30, 0.36f) else rawRgb
    val rgb =
      if (hotBoost > 0.02f) {
        lerpRgb(toned, 0xFFFFCC, hotBoost * 0.85f)
      } else if (altDither) {
        lerpRgb(toned, 0x1A2230, 0.20f)
      } else {
        toned
      }
    return (0xFF shl 24) or rgb
  }

  private fun lerpRgb(a: Int, b: Int, t: Float): Int {
    val ct = t.coerceIn(0f, 1f)
    val ar = (a shr 16) and 0xFF
    val ag = (a shr 8) and 0xFF
    val ab = a and 0xFF
    val br = (b shr 16) and 0xFF
    val bg = (b shr 8) and 0xFF
    val bb = b and 0xFF
    val r = (ar + (br - ar) * ct).toInt().coerceIn(0, 255)
    val g = (ag + (bg - ag) * ct).toInt().coerceIn(0, 255)
    val bl = (ab + (bb - ab) * ct).toInt().coerceIn(0, 255)
    return (r shl 16) or (g shl 8) or bl
  }
}
