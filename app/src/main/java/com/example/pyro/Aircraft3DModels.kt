package com.example.pyro

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Surface material role for faceted shading across OLED and 3D pixel renderers. */
object MeshRole {
  const val FUSELAGE: Byte = 0
  const val WING: Byte = 1
  const val TAIL_FIN: Byte = 2
  const val CANOPY: Byte = 3
  const val ACCENT: Byte = 4
  const val STRUT: Byte = 5
}

/** 3D engine nozzle location in normalized local airframe space (+X nose, +Y right, +Z up). */
data class EngineMount3D(val x: Float, val y: Float, val z: Float)

/** 3D rotor hub location in normalized local airframe space. */
data class RotorMount3D(
  val x: Float,
  val y: Float,
  val z: Float,
  val radiusFrac: Float,
  val bladeCount: Int,
  val spinDirection: Float = 1f,
)

/** Immutable, compact low-poly 3D mesh built once per [AircraftType]. */
class Aircraft3DMesh(
  val vx: FloatArray,
  val vy: FloatArray,
  val vz: FloatArray,
  val triA: IntArray,
  val triB: IntArray,
  val triC: IntArray,
  val triRole: ByteArray,
  val triDoubleSided: BooleanArray,
  val edgeA: IntArray,
  val edgeB: IntArray,
  val engines: List<EngineMount3D>,
  val rotors: List<RotorMount3D>,
) {
  val vertexCount: Int = vx.size
  val triangleCount: Int = triA.size
  val edgeCount: Int = edgeA.size
}

/**
 * Lightweight 3D mesh builder + pre-built low-poly faceted catalog for all 18 American aircraft
 * and helicopters in Pyro. Local frame: +X nose/forward, +Y starboard/right, +Z dorsal/up.
 */
object Aircraft3DCatalog {
  private val cache = HashMap<AircraftType, Aircraft3DMesh>(24)

  fun meshFor(type: AircraftType): Aircraft3DMesh =
    cache.getOrPut(type) { buildMesh(type) }

  private class MeshBuilder {
    private val vx = ArrayList<Float>(96)
    private val vy = ArrayList<Float>(96)
    private val vz = ArrayList<Float>(96)
    private val triA = ArrayList<Int>(140)
    private val triB = ArrayList<Int>(140)
    private val triC = ArrayList<Int>(140)
    private val triRole = ArrayList<Byte>(140)
    private val triDouble = ArrayList<Boolean>(140)
    private val edgeA = ArrayList<Int>(160)
    private val edgeB = ArrayList<Int>(160)
    private val engines = ArrayList<EngineMount3D>(4)
    private val rotors = ArrayList<RotorMount3D>(2)

    fun v(x: Float, y: Float, z: Float): Int {
      val idx = vx.size
      vx.add(x)
      vy.add(y)
      vz.add(z)
      return idx
    }

    fun edge(a: Int, b: Int) {
      edgeA.add(a)
      edgeB.add(b)
    }

    fun tri(a: Int, b: Int, c: Int, role: Byte, doubleSided: Boolean = false) {
      triA.add(a)
      triB.add(b)
      triC.add(c)
      triRole.add(role)
      triDouble.add(doubleSided)
    }

    fun quad(a: Int, b: Int, c: Int, d: Int, role: Byte, doubleSided: Boolean = false) {
      tri(a, b, c, role, doubleSided)
      tri(a, c, d, role, doubleSided)
    }

    fun engine(x: Float, y: Float, z: Float) {
      engines.add(EngineMount3D(x, y, z))
    }

    fun rotor(x: Float, y: Float, z: Float, radiusFrac: Float, bladeCount: Int, spinDir: Float = 1f) {
      rotors.add(RotorMount3D(x, y, z, radiusFrac, bladeCount, spinDir))
    }

    /**
     * Adds a tapered diamond-octagonal 3D fuselage loft along X with nose tip and tail cap.
     * Sections are arrays of (x, halfWidthY, topZ, botZ).
     */
    fun addFuselage(
      sections: Array<FloatArray>,
      noseX: Float,
      noseZ: Float,
      tailX: Float,
      tailZ: Float,
      role: Byte = MeshRole.FUSELAGE,
      yOffset: Float = 0f,
    ) {
      val noseIdx = v(noseX, yOffset, noseZ)
      val rings = Array(sections.size) { i ->
        val s = sections[i]
        val x = s[0]
        val hw = s[1]
        val tz = s[2]
        val bz = s[3]
        val midZ = (tz + bz) * 0.5f
        // 4 vertices around cross-section: top(0), right(1), bottom(2), left(3)
        intArrayOf(
          v(x, yOffset, tz),
          v(x, yOffset + hw, midZ),
          v(x, yOffset, bz),
          v(x, yOffset - hw, midZ),
        )
      }
      val tailIdx = v(tailX, yOffset, tailZ)

      // Nose cone (outward winding viewed from +X)
      val r0 = rings[0]
      tri(noseIdx, r0[1], r0[0], role)
      tri(noseIdx, r0[2], r0[1], role)
      tri(noseIdx, r0[3], r0[2], role)
      tri(noseIdx, r0[0], r0[3], role)
      edge(noseIdx, r0[0])
      edge(noseIdx, r0[1])
      edge(noseIdx, r0[2])
      edge(noseIdx, r0[3])

      // Intermediate loft segments
      for (i in 0 until rings.size - 1) {
        val a = rings[i]
        val b = rings[i + 1]
        for (k in 0 until 4) {
          val kn = (k + 1) and 3
          quad(a[kn], b[kn], b[k], a[k], role)
          edge(a[k], b[k])
        }
        // Highlight dorsal/chine cross rib on major stations
        if (i == 0 || i == rings.size - 2) {
          edge(a[0], a[1])
          edge(a[0], a[3])
        }
      }

      // Tail cone
      val rl = rings.last()
      tri(tailIdx, rl[0], rl[1], role)
      tri(tailIdx, rl[1], rl[2], role)
      tri(tailIdx, rl[2], rl[3], role)
      tri(tailIdx, rl[3], rl[0], role)
      edge(rl[0], tailIdx)
      edge(rl[1], tailIdx)
      edge(rl[2], tailIdx)
      edge(rl[3], tailIdx)
    }

    /** Adds a sleek raised 3D faceted cockpit canopy ridge along the dorsal spine. */
    fun addCanopy(frontX: Float, midX: Float, rearX: Float, baseZ: Float, peakZ: Float, halfW: Float) {
      val f = v(frontX, 0f, baseZ)
      val r = v(rearX, 0f, baseZ)
      val peak = v(midX, 0f, peakZ)
      val right = v(midX, halfW, baseZ)
      val left = v(midX, -halfW, baseZ)
      tri(f, right, peak, MeshRole.CANOPY)
      tri(f, peak, left, MeshRole.CANOPY)
      tri(r, peak, right, MeshRole.CANOPY)
      tri(r, left, peak, MeshRole.CANOPY)
      edge(f, peak)
      edge(peak, r)
      edge(f, right)
      edge(f, left)
      edge(right, r)
      edge(left, r)
    }

    /** Adds a symmetric pair of thin 3D faceted wings (with slight airfoil thickness & dihedral). */
    fun addWingPair(
      rootLeadX: Float,
      rootTrailX: Float,
      rootY: Float,
      rootZ: Float,
      tipLeadX: Float,
      tipTrailX: Float,
      tipY: Float,
      tipZ: Float,
      thickness: Float = 0.032f,
      role: Byte = MeshRole.WING,
    ) {
      for (side in intArrayOf(1, -1)) {
        val ry = rootY * side
        val ty = tipY * side
        val rl = v(rootLeadX, ry, rootZ)
        val rt = v(rootTrailX, ry, rootZ)
        val rMidTop = v((rootLeadX + rootTrailX) * 0.55f, ry, rootZ + thickness)
        val rMidBot = v((rootLeadX + rootTrailX) * 0.55f, ry, rootZ - thickness * 0.55f)
        val tl = v(tipLeadX, ty, tipZ)
        val tt = v(tipTrailX, ty, tipZ)

        if (side > 0) {
          // Top skin
          tri(rl, tl, rMidTop, role, doubleSided = true)
          tri(rMidTop, tl, tt, role, doubleSided = true)
          tri(rMidTop, tt, rt, role, doubleSided = true)
          // Bottom skin
          tri(rl, rMidBot, tl, role, doubleSided = true)
          tri(rMidBot, tt, tl, role, doubleSided = true)
          tri(rMidBot, rt, tt, role, doubleSided = true)
        } else {
          // Top skin mirrored
          tri(rl, rMidTop, tl, role, doubleSided = true)
          tri(rMidTop, tt, tl, role, doubleSided = true)
          tri(rMidTop, rt, tt, role, doubleSided = true)
          // Bottom skin mirrored
          tri(rl, tl, rMidBot, role, doubleSided = true)
          tri(rMidBot, tl, tt, role, doubleSided = true)
          tri(rMidBot, tt, rt, role, doubleSided = true)
        }
        edge(rl, tl)
        edge(tl, tt)
        edge(tt, rt)
      }
    }

    /** Adds a 3D vertical or canted tail fin (double-sided for clean visibility from every angle). */
    fun addTailFin(
      rootLeadX: Float,
      rootTrailX: Float,
      rootY: Float,
      rootZ: Float,
      tipLeadX: Float,
      tipTrailX: Float,
      tipY: Float,
      tipZ: Float,
      role: Byte = MeshRole.TAIL_FIN,
    ) {
      val rl = v(rootLeadX, rootY, rootZ)
      val rt = v(rootTrailX, rootY, rootZ)
      val tl = v(tipLeadX, tipY, tipZ)
      val tt = v(tipTrailX, tipY, tipZ)
      quad(rl, rt, tt, tl, role, doubleSided = true)
      edge(rl, tl)
      edge(tl, tt)
      edge(tt, rt)
    }

    /** Adds a symmetric pair of canted twin tail fins (e.g., F-22, F-14, F-35, SR-71). */
    fun addTwinTailFins(
      rootLeadX: Float,
      rootTrailX: Float,
      rootY: Float,
      rootZ: Float,
      tipLeadX: Float,
      tipTrailX: Float,
      tipY: Float,
      tipZ: Float,
    ) {
      addTailFin(rootLeadX, rootTrailX, rootY, rootZ, tipLeadX, tipTrailX, tipY, tipZ)
      addTailFin(rootLeadX, rootTrailX, -rootY, rootZ, tipLeadX, tipTrailX, -tipY, tipZ)
    }

    /** Adds a structural strut/skid segment rendered as a crisp glowing edge + thin ribbon. */
    fun addStrut(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) {
      val a = v(x0, y0, z0)
      val b = v(x1, y1, z1)
      edge(a, b)
    }

    fun build(): Aircraft3DMesh =
      Aircraft3DMesh(
        vx = vx.toFloatArray(),
        vy = vy.toFloatArray(),
        vz = vz.toFloatArray(),
        triA = triA.toIntArray(),
        triB = triB.toIntArray(),
        triC = triC.toIntArray(),
        triRole = triRole.toByteArray(),
        triDoubleSided = triDouble.toBooleanArray(),
        edgeA = edgeA.toIntArray(),
        edgeB = edgeB.toIntArray(),
        engines = engines.toList(),
        rotors = rotors.toList(),
      )
  }

  private fun buildMesh(type: AircraftType): Aircraft3DMesh {
    val b = MeshBuilder()
    when (type) {
      // --- WWI Biplanes (double stacked 3D wings + interplane struts) ---
      AircraftType.CURTISS_JN4_JENNY,
      AircraftType.THOMAS_MORSE_S4_SCOUT -> {
        val isJenny = type == AircraftType.CURTISS_JN4_JENNY
        val span = if (isJenny) 0.98f else 0.90f
        val nose = if (isJenny) 0.78f else 0.70f
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.56f, 0.11f, 0.11f, -0.10f),
              floatArrayOf(0.06f, 0.10f, 0.10f, -0.10f),
              floatArrayOf(-0.62f, 0.05f, 0.05f, -0.05f),
            ),
          noseX = nose,
          noseZ = 0.01f,
          tailX = -0.92f,
          tailZ = 0.03f,
        )
        // Lower wing + upper wing (true 3D biplane box!)
        b.addWingPair(0.34f, -0.02f, 0.09f, -0.08f, 0.30f, -0.04f, span * 0.88f, -0.05f, 0.022f)
        b.addWingPair(0.38f, 0.00f, 0.04f, 0.22f, 0.34f, -0.02f, span, 0.24f, 0.024f)
        // Interplane vertical struts
        for (sy in floatArrayOf(-0.56f, 0.56f)) {
          b.addStrut(0.24f, sy, -0.06f, 0.26f, sy, 0.23f)
          b.addStrut(0.04f, sy, -0.06f, 0.06f, sy, 0.23f)
        }
        // Horizontal tailplane + vertical rudder
        b.addWingPair(-0.62f, -0.86f, 0.04f, 0.03f, -0.68f, -0.84f, 0.33f, 0.03f, 0.014f, MeshRole.TAIL_FIN)
        b.addTailFin(-0.62f, -0.90f, 0f, 0.04f, -0.78f, -0.94f, 0f, 0.28f)
        b.engine(nose, 0f, 0.01f)
      }

      // --- WWII Piston Fighters & Bombers ---
      AircraftType.P51D_MUSTANG -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.68f, 0.09f, 0.11f, -0.09f),
              floatArrayOf(0.18f, 0.12f, 0.13f, -0.14f),
              floatArrayOf(-0.22f, 0.09f, 0.11f, -0.14f),
              floatArrayOf(-0.72f, 0.05f, 0.07f, -0.05f),
            ),
          noseX = 0.90f,
          noseZ = 0.02f,
          tailX = -0.94f,
          tailZ = 0.04f,
        )
        b.addCanopy(0.28f, -0.02f, -0.34f, 0.11f, 0.24f, 0.07f)
        b.addWingPair(0.32f, -0.16f, 0.10f, -0.06f, 0.18f, -0.08f, 0.98f, 0.04f, 0.032f)
        b.addWingPair(-0.66f, -0.88f, 0.04f, 0.04f, -0.72f, -0.86f, 0.34f, 0.04f, 0.016f, MeshRole.TAIL_FIN)
        b.addTailFin(-0.58f, -0.90f, 0f, 0.06f, -0.76f, -0.92f, 0f, 0.34f)
        b.engine(0.88f, 0f, 0.02f)
      }

      AircraftType.P38_LIGHTNING -> {
        // Central cockpit nacelle
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.42f, 0.11f, 0.11f, -0.08f),
              floatArrayOf(0.06f, 0.12f, 0.12f, -0.09f),
            ),
          noseX = 0.68f,
          noseZ = 0.00f,
          tailX = -0.22f,
          tailZ = 0.02f,
        )
        b.addCanopy(0.34f, 0.12f, -0.14f, 0.11f, 0.23f, 0.07f)
        // Twin booms + twin vertical fins
        for (side in floatArrayOf(-0.32f, 0.32f)) {
          b.addFuselage(
            sections =
              arrayOf(
                floatArrayOf(0.32f, 0.065f, 0.07f, -0.07f),
                floatArrayOf(-0.20f, 0.055f, 0.06f, -0.06f),
                floatArrayOf(-0.74f, 0.04f, 0.05f, -0.04f),
              ),
            noseX = 0.48f,
            noseZ = 0.00f,
            tailX = -0.88f,
            tailZ = 0.02f,
            role = MeshRole.ACCENT,
            yOffset = side,
          )
          b.addTailFin(-0.64f, -0.86f, side, 0.04f, -0.74f, -0.88f, side, 0.28f)
        }
        // Main continuous wing + rear horizontal bridge connecting twin booms
        b.addWingPair(0.24f, -0.18f, 0.09f, -0.01f, 0.10f, -0.12f, 0.98f, 0.06f, 0.030f)
        b.addWingPair(-0.68f, -0.82f, 0.00f, 0.03f, -0.68f, -0.82f, 0.36f, 0.03f, 0.016f, MeshRole.TAIL_FIN)
        b.engine(0.48f, -0.32f, 0.0f)
        b.engine(0.48f, 0.32f, 0.0f)
      }

      AircraftType.F4U_CORSAIR -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.72f, 0.12f, 0.13f, -0.11f),
              floatArrayOf(0.22f, 0.13f, 0.13f, -0.12f),
              floatArrayOf(-0.26f, 0.10f, 0.11f, -0.10f),
              floatArrayOf(-0.70f, 0.05f, 0.07f, -0.05f),
            ),
          noseX = 0.88f,
          noseZ = 0.01f,
          tailX = -0.92f,
          tailZ = 0.03f,
        )
        b.addCanopy(0.14f, -0.12f, -0.40f, 0.11f, 0.23f, 0.07f)
        // Iconic 3D inverted gull wing: inner anhedral down, outer dihedral up!
        b.addWingPair(0.32f, -0.18f, 0.10f, -0.02f, 0.28f, -0.18f, 0.36f, -0.15f, 0.032f)
        b.addWingPair(0.28f, -0.18f, 0.36f, -0.15f, 0.18f, -0.08f, 0.98f, 0.08f, 0.028f)
        b.addWingPair(-0.68f, -0.88f, 0.04f, 0.04f, -0.74f, -0.86f, 0.36f, 0.04f, 0.016f, MeshRole.TAIL_FIN)
        b.addTailFin(-0.60f, -0.88f, 0f, 0.05f, -0.76f, -0.92f, 0f, 0.35f)
        b.engine(0.88f, 0f, 0.01f)
      }

      AircraftType.B17_FLYING_FORTRESS -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.62f, 0.10f, 0.12f, -0.10f),
              floatArrayOf(0.22f, 0.12f, 0.15f, -0.12f),
              floatArrayOf(-0.28f, 0.10f, 0.13f, -0.10f),
              floatArrayOf(-0.74f, 0.06f, 0.08f, -0.06f),
            ),
          noseX = 0.80f,
          noseZ = 0.01f,
          tailX = -0.96f,
          tailZ = 0.04f,
        )
        b.addCanopy(0.52f, 0.34f, 0.14f, 0.12f, 0.21f, 0.08f)
        b.addWingPair(0.30f, -0.20f, 0.10f, -0.02f, 0.12f, -0.08f, 1.00f, 0.07f, 0.036f)
        // Four radial engine nacelle pods
        for (ny in floatArrayOf(-0.52f, -0.26f, 0.26f, 0.52f)) {
          val nx = if (abs(ny) > 0.35f) 0.26f else 0.34f
          b.addFuselage(
            sections = arrayOf(floatArrayOf(nx - 0.08f, 0.045f, 0.045f, -0.055f)),
            noseX = nx,
            noseZ = -0.01f,
            tailX = nx - 0.22f,
            tailZ = -0.01f,
            role = MeshRole.ACCENT,
            yOffset = ny,
          )
          b.engine(nx, ny, -0.01f)
        }
        b.addWingPair(-0.68f, -0.90f, 0.05f, 0.04f, -0.78f, -0.90f, 0.40f, 0.05f, 0.018f, MeshRole.TAIL_FIN)
        b.addTailFin(-0.48f, -0.92f, 0f, 0.08f, -0.78f, -0.96f, 0f, 0.42f)
      }

      // --- Cold War Jets ---
      AircraftType.F86_SABRE -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.68f, 0.09f, 0.10f, -0.10f),
              floatArrayOf(0.16f, 0.13f, 0.13f, -0.12f),
              floatArrayOf(-0.34f, 0.12f, 0.12f, -0.11f),
              floatArrayOf(-0.78f, 0.08f, 0.09f, -0.08f),
            ),
          noseX = 0.84f,
          noseZ = 0.00f,
          tailX = -0.88f,
          tailZ = 0.00f,
        )
        b.addCanopy(0.46f, 0.18f, -0.16f, 0.12f, 0.24f, 0.07f)
        b.addWingPair(0.30f, -0.26f, 0.11f, -0.04f, -0.18f, -0.34f, 0.92f, 0.02f, 0.028f)
        b.addWingPair(-0.56f, -0.82f, 0.07f, 0.02f, -0.82f, -0.92f, 0.36f, 0.06f, 0.016f, MeshRole.TAIL_FIN)
        b.addTailFin(-0.44f, -0.82f, 0f, 0.09f, -0.78f, -0.92f, 0f, 0.38f)
        b.engine(-0.88f, 0f, 0.0f)
      }

      AircraftType.F4_PHANTOM_II -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.58f, 0.10f, 0.11f, -0.08f),
              floatArrayOf(0.14f, 0.18f, 0.14f, -0.11f),
              floatArrayOf(-0.44f, 0.18f, 0.13f, -0.11f),
              floatArrayOf(-0.78f, 0.12f, 0.10f, -0.07f),
            ),
          noseX = 0.94f,
          noseZ = -0.02f,
          tailX = -0.84f,
          tailZ = 0.02f,
        )
        b.addCanopy(0.62f, 0.30f, -0.06f, 0.11f, 0.24f, 0.075f)
        // Wide delta inner + upturned outer wingtips
        b.addWingPair(0.24f, -0.40f, 0.15f, -0.06f, -0.14f, -0.42f, 0.62f, -0.05f, 0.028f)
        b.addWingPair(-0.14f, -0.42f, 0.62f, -0.05f, -0.26f, -0.44f, 0.88f, 0.08f, 0.022f)
        // Iconic drooped anhedral tailplanes + tall vertical tail
        b.addWingPair(-0.62f, -0.84f, 0.10f, 0.02f, -0.86f, -0.94f, 0.38f, -0.12f, 0.016f, MeshRole.TAIL_FIN)
        b.addTailFin(-0.46f, -0.82f, 0f, 0.10f, -0.78f, -0.94f, 0f, 0.42f)
        b.engine(-0.80f, -0.10f, -0.01f)
        b.engine(-0.80f, 0.10f, -0.01f)
      }

      AircraftType.SR71_BLACKBIRD -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.64f, 0.10f, 0.08f, -0.06f),
              floatArrayOf(0.10f, 0.12f, 0.09f, -0.07f),
              floatArrayOf(-0.48f, 0.11f, 0.09f, -0.07f),
              floatArrayOf(-0.84f, 0.07f, 0.06f, -0.05f),
            ),
          noseX = 1.00f,
          noseZ = 0.00f,
          tailX = -0.96f,
          tailZ = 0.00f,
        )
        b.addCanopy(0.56f, 0.32f, 0.06f, 0.08f, 0.17f, 0.055f)
        // Rear blended delta wing
        b.addWingPair(0.02f, -0.74f, 0.10f, -0.01f, -0.60f, -0.78f, 0.72f, -0.01f, 0.024f)
        // Twin J58 engine nacelles + inward-canted vertical tails
        for (side in floatArrayOf(-0.32f, 0.32f)) {
          b.addFuselage(
            sections =
              arrayOf(
                floatArrayOf(-0.12f, 0.075f, 0.08f, -0.08f),
                floatArrayOf(-0.68f, 0.075f, 0.08f, -0.08f),
              ),
            noseX = 0.06f,
            noseZ = 0.0f,
            tailX = -0.82f,
            tailZ = 0.0f,
            role = MeshRole.ACCENT,
            yOffset = side,
          )
          val cantIn = if (side > 0f) side - 0.08f else side + 0.08f
          b.addTailFin(-0.48f, -0.78f, side, 0.07f, -0.66f, -0.84f, cantIn, 0.30f)
          b.engine(-0.82f, side, 0.0f)
        }
      }

      // --- Modern & Stealth Jets ---
      AircraftType.F14_TOMCAT -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.58f, 0.10f, 0.11f, -0.08f),
              floatArrayOf(0.24f, 0.24f, 0.13f, -0.10f),
              floatArrayOf(-0.56f, 0.24f, 0.12f, -0.10f),
              floatArrayOf(-0.82f, 0.22f, 0.09f, -0.08f),
            ),
          noseX = 0.94f,
          noseZ = 0.00f,
          tailX = -0.74f,
          tailZ = 0.00f,
        )
        b.addCanopy(0.64f, 0.34f, -0.04f, 0.11f, 0.23f, 0.07f)
        b.addWingPair(0.28f, -0.30f, 0.22f, 0.04f, -0.28f, -0.44f, 0.94f, 0.03f, 0.026f)
        b.addWingPair(-0.58f, -0.84f, 0.22f, 0.00f, -0.84f, -0.92f, 0.46f, -0.01f, 0.016f, MeshRole.TAIL_FIN)
        b.addTwinTailFins(-0.50f, -0.82f, 0.18f, 0.10f, -0.72f, -0.88f, 0.22f, 0.36f)
        b.engine(-0.84f, -0.17f, 0.0f)
        b.engine(-0.84f, 0.17f, 0.0f)
      }

      AircraftType.F16_FIGHTING_FALCON -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.56f, 0.09f, 0.10f, -0.08f),
              floatArrayOf(0.16f, 0.16f, 0.12f, -0.14f),
              floatArrayOf(-0.46f, 0.15f, 0.11f, -0.11f),
              floatArrayOf(-0.82f, 0.09f, 0.09f, -0.08f),
            ),
          noseX = 0.94f,
          noseZ = 0.00f,
          tailX = -0.88f,
          tailZ = 0.00f,
        )
        b.addCanopy(0.58f, 0.28f, -0.06f, 0.10f, 0.25f, 0.075f)
        b.addWingPair(0.24f, -0.36f, 0.14f, 0.00f, -0.16f, -0.36f, 0.86f, 0.00f, 0.024f)
        b.addWingPair(-0.56f, -0.82f, 0.12f, -0.02f, -0.82f, -0.92f, 0.42f, -0.04f, 0.016f, MeshRole.TAIL_FIN)
        b.addTailFin(-0.44f, -0.82f, 0f, 0.10f, -0.74f, -0.90f, 0f, 0.40f)
        b.engine(-0.88f, 0f, 0.0f)
      }

      AircraftType.F22_RAPTOR,
      AircraftType.F35_LIGHTNING_II -> {
        val isF22 = type == AircraftType.F22_RAPTOR
        val span = if (isF22) 0.90f else 0.86f
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.54f, 0.14f, 0.10f, -0.07f),
              floatArrayOf(0.18f, 0.22f, 0.13f, -0.10f),
              floatArrayOf(-0.48f, 0.22f, 0.12f, -0.09f),
              floatArrayOf(-0.80f, 0.16f, 0.09f, -0.07f),
            ),
          noseX = 0.96f,
          noseZ = 0.00f,
          tailX = -0.84f,
          tailZ = 0.00f,
        )
        b.addCanopy(0.60f, 0.30f, -0.04f, 0.11f, 0.24f, 0.08f)
        b.addWingPair(0.30f, -0.42f, 0.20f, 0.01f, -0.12f, -0.34f, span, 0.00f, 0.026f)
        b.addWingPair(-0.56f, -0.84f, 0.18f, 0.00f, -0.84f, -0.94f, 0.48f, 0.00f, 0.016f, MeshRole.TAIL_FIN)
        // Outward-canted stealth twin tail fins
        b.addTwinTailFins(-0.46f, -0.78f, 0.14f, 0.10f, -0.70f, -0.88f, 0.32f, 0.34f)
        if (isF22) {
          b.engine(-0.84f, -0.12f, 0.0f)
          b.engine(-0.84f, 0.12f, 0.0f)
        } else {
          b.engine(-0.86f, 0f, 0.0f)
        }
      }

      AircraftType.B2_SPIRIT -> {
        // Iconic 3D faceted stealth flying wing with W-sawtooth trailing edge
        val nose = b.v(0.48f, 0f, 0.02f)
        val crest = b.v(0.12f, 0f, 0.18f)
        val belly = b.v(0.06f, 0f, -0.07f)
        val centerTrail = b.v(-0.36f, 0f, 0.01f)
        b.edge(nose, crest)
        b.edge(crest, centerTrail)

        for (side in intArrayOf(1, -1)) {
          val s = side.toFloat()
          val tipLead = b.v(-0.30f, 1.00f * s, 0.00f)
          val tipTrail = b.v(-0.46f, 0.92f * s, 0.00f)
          val saw1 = b.v(-0.28f, 0.64f * s, 0.01f)
          val saw2 = b.v(-0.40f, 0.48f * s, 0.01f)
          val saw3 = b.v(-0.20f, 0.22f * s, 0.02f)
          val humpSide = b.v(0.04f, 0.22f * s, 0.11f)

          if (side > 0) {
            b.tri(nose, humpSide, crest, MeshRole.CANOPY)
            b.tri(nose, tipLead, humpSide, MeshRole.WING, true)
            b.tri(humpSide, tipLead, tipTrail, MeshRole.WING, true)
            b.tri(humpSide, tipTrail, saw1, MeshRole.WING, true)
            b.tri(humpSide, saw1, saw2, MeshRole.WING, true)
            b.tri(humpSide, saw2, saw3, MeshRole.WING, true)
            b.tri(crest, humpSide, saw3, MeshRole.FUSELAGE, true)
            b.tri(crest, saw3, centerTrail, MeshRole.FUSELAGE, true)
            // Underside
            b.tri(nose, belly, tipLead, MeshRole.FUSELAGE, true)
            b.tri(belly, centerTrail, saw3, MeshRole.FUSELAGE, true)
            b.tri(belly, saw3, tipLead, MeshRole.WING, true)
          } else {
            b.tri(nose, crest, humpSide, MeshRole.CANOPY)
            b.tri(nose, humpSide, tipLead, MeshRole.WING, true)
            b.tri(humpSide, tipTrail, tipLead, MeshRole.WING, true)
            b.tri(humpSide, saw1, tipTrail, MeshRole.WING, true)
            b.tri(humpSide, saw2, saw1, MeshRole.WING, true)
            b.tri(humpSide, saw3, saw2, MeshRole.WING, true)
            b.tri(crest, saw3, humpSide, MeshRole.FUSELAGE, true)
            b.tri(crest, centerTrail, saw3, MeshRole.FUSELAGE, true)
            b.tri(nose, tipLead, belly, MeshRole.FUSELAGE, true)
            b.tri(belly, saw3, centerTrail, MeshRole.FUSELAGE, true)
            b.tri(belly, tipLead, saw3, MeshRole.WING, true)
          }
          b.edge(nose, tipLead)
          b.edge(tipLead, tipTrail)
          b.edge(tipTrail, saw1)
          b.edge(saw1, saw2)
          b.edge(saw2, saw3)
          b.edge(saw3, centerTrail)
        }
        b.engine(-0.22f, -0.22f, 0.04f)
        b.engine(-0.22f, 0.22f, 0.04f)
      }

      // --- Iconic American Helicopters (3D cabin + elevated rotor masts + 3D rotor planes) ---
      AircraftType.UH1_HUEY -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.52f, 0.16f, 0.16f, -0.14f),
              floatArrayOf(0.24f, 0.21f, 0.21f, -0.16f),
              floatArrayOf(-0.10f, 0.18f, 0.19f, -0.14f),
              floatArrayOf(-0.28f, 0.08f, 0.10f, -0.05f),
              floatArrayOf(-0.84f, 0.04f, 0.06f, -0.02f),
            ),
          noseX = 0.68f,
          noseZ = -0.03f,
          tailX = -0.96f,
          tailZ = 0.03f,
        )
        b.addCanopy(0.64f, 0.42f, 0.16f, 0.06f, 0.22f, 0.15f)
        // Tail elevators + vertical fin + twin landing skids + rotor mast
        b.addWingPair(-0.64f, -0.78f, 0.04f, 0.03f, -0.68f, -0.78f, 0.24f, 0.03f, 0.014f, MeshRole.TAIL_FIN)
        b.addTailFin(-0.82f, -0.96f, 0f, 0.04f, -0.90f, -1.00f, 0f, 0.30f)
        for (sy in floatArrayOf(-0.24f, 0.24f)) {
          b.addStrut(0.46f, sy, -0.24f, -0.16f, sy, -0.24f)
          b.addStrut(0.30f, sy, -0.24f, 0.24f, sy * 0.7f, -0.14f)
          b.addStrut(-0.04f, sy, -0.24f, -0.04f, sy * 0.7f, -0.14f)
        }
        b.addStrut(0.10f, 0f, 0.20f, 0.10f, 0f, 0.34f)
        b.engine(-0.18f, 0f, 0.12f)
        b.rotor(0.10f, 0f, 0.35f, radiusFrac = 0.96f, bladeCount = 2)
      }

      AircraftType.AH64_APACHE -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.62f, 0.09f, 0.11f, -0.11f),
              floatArrayOf(0.24f, 0.14f, 0.20f, -0.13f),
              floatArrayOf(-0.14f, 0.13f, 0.17f, -0.11f),
              floatArrayOf(-0.82f, 0.05f, 0.08f, -0.04f),
            ),
          noseX = 0.84f,
          noseZ = -0.04f,
          tailX = -0.98f,
          tailZ = 0.04f,
        )
        b.addCanopy(0.66f, 0.36f, 0.06f, 0.10f, 0.24f, 0.09f)
        // Stub weapons wings + T-tail fin & horizontal stabilator
        b.addWingPair(0.18f, -0.06f, 0.13f, -0.02f, 0.12f, -0.06f, 0.46f, -0.06f, 0.026f, MeshRole.ACCENT)
        b.addTailFin(-0.82f, -0.98f, 0f, 0.04f, -0.92f, -1.02f, 0f, 0.32f)
        b.addWingPair(-0.86f, -0.98f, 0.03f, 0.08f, -0.88f, -0.98f, 0.26f, 0.08f, 0.014f, MeshRole.TAIL_FIN)
        b.addStrut(0.10f, 0f, 0.19f, 0.10f, 0f, 0.35f)
        b.engine(-0.12f, -0.16f, 0.08f)
        b.engine(-0.12f, 0.16f, 0.08f)
        b.rotor(0.10f, 0f, 0.36f, radiusFrac = 0.92f, bladeCount = 4)
      }

      AircraftType.UH60_BLACK_HAWK -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.54f, 0.14f, 0.14f, -0.12f),
              floatArrayOf(0.24f, 0.20f, 0.19f, -0.14f),
              floatArrayOf(-0.18f, 0.18f, 0.18f, -0.13f),
              floatArrayOf(-0.34f, 0.09f, 0.10f, -0.05f),
              floatArrayOf(-0.84f, 0.05f, 0.07f, -0.03f),
            ),
          noseX = 0.74f,
          noseZ = -0.03f,
          tailX = -0.98f,
          tailZ = 0.04f,
        )
        b.addCanopy(0.64f, 0.40f, 0.14f, 0.08f, 0.20f, 0.14f)
        b.addTailFin(-0.80f, -0.96f, 0f, 0.04f, -0.92f, -1.02f, 0f, 0.32f)
        b.addWingPair(-0.84f, -0.98f, 0.04f, 0.04f, -0.86f, -0.98f, 0.32f, 0.04f, 0.014f, MeshRole.TAIL_FIN)
        b.addStrut(0.12f, 0f, 0.18f, 0.12f, 0f, 0.31f)
        b.engine(-0.18f, -0.17f, 0.10f)
        b.engine(-0.18f, 0.17f, 0.10f)
        b.rotor(0.12f, 0f, 0.32f, radiusFrac = 0.94f, bladeCount = 4)
      }

      AircraftType.CH47_CHINOOK -> {
        b.addFuselage(
          sections =
            arrayOf(
              floatArrayOf(0.68f, 0.15f, 0.17f, -0.14f),
              floatArrayOf(0.38f, 0.24f, 0.22f, -0.16f),
              floatArrayOf(-0.40f, 0.24f, 0.22f, -0.16f),
              floatArrayOf(-0.74f, 0.15f, 0.24f, -0.12f),
            ),
          noseX = 0.86f,
          noseZ = -0.02f,
          tailX = -0.90f,
          tailZ = 0.08f,
        )
        b.addCanopy(0.82f, 0.62f, 0.42f, 0.08f, 0.21f, 0.14f)
        // Raised front & rear tandem rotor pylons
        b.addStrut(0.56f, 0f, 0.20f, 0.56f, 0f, 0.34f)
        b.addStrut(-0.56f, 0f, 0.23f, -0.56f, 0f, 0.40f)
        b.engine(-0.62f, -0.20f, 0.12f)
        b.engine(-0.62f, 0.20f, 0.12f)
        b.rotor(0.56f, 0f, 0.35f, radiusFrac = 0.68f, bladeCount = 3, spinDir = 1f)
        b.rotor(-0.56f, 0f, 0.41f, radiusFrac = 0.68f, bladeCount = 3, spinDir = -1f)
      }
    }
    return b.build()
  }
}

/**
 * Reusable zero-allocation 3D rotation, perspective projection, lighting, and painter's sort
 * scratch buffer shared across OLED and 3D pixel renderers.
 *
 * Orientation convention:
 * - Right-handed aircraft local space: +X forward (nose), +Y right wing, +Z up (dorsal).
 * - Screen projection space: +X screen right, +Y screen down, +Z toward camera (viewer above sky).
 * - Rotation order: Roll (around local X) -> Pitch (around local Y) -> Yaw (heading around world Z).
 */
class Aircraft3DProjector {
  companion object {
    private const val MAX_VERTS = 160
    private const val MAX_TRIS = 220
    const val PERSPECTIVE_FOV = 3.1f

    // Key light from upper-left-front sky + subtle cool rim light
    private const val LX = -0.38f
    private const val LY = -0.52f
    private const val LZ = 0.765f
  }

  // 3x3 rotation matrix rows (worldX, worldY, worldZ)
  var m00 = 1f; var m01 = 0f; var m02 = 0f
  var m10 = 0f; var m11 = 1f; var m12 = 0f
  var m20 = 0f; var m21 = 0f; var m22 = 1f

  // Transformed vertices in screen space
  val sx = FloatArray(MAX_VERTS)
  val sy = FloatArray(MAX_VERTS)
  val wz = FloatArray(MAX_VERTS)
  val vertVisible = BooleanArray(MAX_VERTS)
  val vertInTri = BooleanArray(MAX_VERTS)

  // Visible sorted triangles
  var visibleTriCount: Int = 0
    private set
  val sortedTriIdx = IntArray(MAX_TRIS)
  val triDepth = FloatArray(MAX_TRIS)
  val triLight = FloatArray(MAX_TRIS) // 0.18 .. 1.0 directional Lambert + ambient
  val triUnderside = BooleanArray(MAX_TRIS)

  /** Builds the 3x3 orientation matrix from yaw (screen heading), pitch (nose up), and roll (right bank). */
  fun setOrientation(yawRad: Float, pitchRad: Float, rollRad: Float) {
    val cy = cos(yawRad)
    val sy = sin(yawRad)
    // In screen space (+X right, +Y down, +Z toward viewer), positive pitch lifts nose toward +Z
    // and positive roll dips the right (+Y) wing downward (-Z) away from the viewer.
    val p = -pitchRad
    val cp2 = cos(p)
    val sp2 = sin(p)
    val r = -rollRad
    val cr = cos(r)
    val sr = sin(r)

    // R = Rz(yaw) * Ry(-pitch) * Rx(-roll)
    m00 = cy * cp2
    m01 = cy * sp2 * sr - sy * cr
    m02 = cy * sp2 * cr + sy * sr

    m10 = sy * cp2
    m11 = sy * sp2 * sr + cy * cr
    m12 = sy * sp2 * cr - cy * sr

    m20 = -sp2
    m21 = cp2 * sr
    m22 = cp2 * cr
  }

  /** Projects a single local point (lx, ly, lz) into screen coordinates using current matrix. */
  inline fun projectPoint(
    lx: Float,
    ly: Float,
    lz: Float,
    centerX: Float,
    centerY: Float,
    scalePx: Float,
    out: (px: Float, py: Float, depth: Float) -> Unit,
  ) {
    val wx = m00 * lx + m01 * ly + m02 * lz
    val wy = m10 * lx + m11 * ly + m12 * lz
    val z = m20 * lx + m21 * ly + m22 * lz
    val persp = PERSPECTIVE_FOV / (PERSPECTIVE_FOV - z).coerceAtLeast(1.1f)
    out(centerX + wx * scalePx * persp, centerY + wy * scalePx * persp, z)
  }

  /** Projects an entire mesh, culls backfaces, computes per-face Lambert light, and sorts back-to-front. */
  fun projectMesh(
    mesh: Aircraft3DMesh,
    centerX: Float,
    centerY: Float,
    scalePx: Float,
    yawRad: Float,
    pitchRad: Float,
    rollRad: Float,
  ) {
    setOrientation(yawRad, pitchRad, rollRad)

    val vc = mesh.vertexCount.coerceAtMost(MAX_VERTS)
    val vxArr = mesh.vx
    val vyArr = mesh.vy
    val vzArr = mesh.vz

    for (i in 0 until vc) {
      val lx = vxArr[i]
      val ly = vyArr[i]
      val lz = vzArr[i]
      val wx = m00 * lx + m01 * ly + m02 * lz
      val wy = m10 * lx + m11 * ly + m12 * lz
      val z = m20 * lx + m21 * ly + m22 * lz
      val persp = PERSPECTIVE_FOV / (PERSPECTIVE_FOV - z).coerceAtLeast(1.1f)
      sx[i] = centerX + wx * scalePx * persp
      sy[i] = centerY + wy * scalePx * persp
      wz[i] = z
      vertVisible[i] = false
      vertInTri[i] = false
    }

    var vis = 0
    val tc = mesh.triangleCount.coerceAtMost(MAX_TRIS)
    val ta = mesh.triA
    val tb = mesh.triB
    val tcArr = mesh.triC
    val dbl = mesh.triDoubleSided

    for (t in 0 until tc) {
      val a = ta[t]
      val b = tb[t]
      val c = tcArr[t]
      vertInTri[a] = true
      vertInTri[b] = true
      vertInTri[c] = true

      val ax = sx[a]; val ay = sy[a]
      val bx = sx[b]; val by = sy[b]
      val cx = sx[c]; val cy = sy[c]

      // 2D screen-space signed cross product (positive = facing camera for outward CCW loft winding)
      val cross = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
      if (!dbl[t] && cross < -0.5f) continue
      if (abs(cross) < 0.05f) continue

      vertVisible[a] = true
      vertVisible[b] = true
      vertVisible[c] = true

      // Compute world-space normal for clean directional 3D lighting
      val wAx = m00 * vxArr[a] + m01 * vyArr[a] + m02 * vzArr[a]
      val wAy = m10 * vxArr[a] + m11 * vyArr[a] + m12 * vzArr[a]
      val wAz = wz[a]
      val e1x = (m00 * vxArr[b] + m01 * vyArr[b] + m02 * vzArr[b]) - wAx
      val e1y = (m10 * vxArr[b] + m11 * vyArr[b] + m12 * vzArr[b]) - wAy
      val e1z = wz[b] - wAz
      val e2x = (m00 * vxArr[c] + m01 * vyArr[c] + m02 * vzArr[c]) - wAx
      val e2y = (m10 * vxArr[c] + m11 * vyArr[c] + m12 * vzArr[c]) - wAy
      val e2z = wz[c] - wAz

      var nx = e1y * e2z - e1z * e2y
      var ny = e1z * e2x - e1x * e2z
      var nz = e1x * e2y - e1y * e2x
      val isUnderside = dbl[t] && nz < 0f
      // Flip normal if double-sided back face is facing camera
      if (nz < 0f) {
        nx = -nx; ny = -ny; nz = -nz
      }
      val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
      val dot = ((nx * LX + ny * LY + nz * LZ) / nLen).coerceIn(-0.4f, 1f)
      val light = (0.28f + 0.72f * ((dot + 0.25f) / 1.25f).coerceIn(0f, 1f)).coerceIn(0.18f, 1f)

      sortedTriIdx[vis] = t
      triDepth[vis] = (wz[a] + wz[b] + wz[c]) * 0.33333334f
      triLight[vis] = if (isUnderside) light * 0.74f else light
      triUnderside[vis] = isUnderside
      vis++
    }

    // Fast insertion sort back-to-front (smaller wz drawn first; ~35-70 tris -> microseconds!)
    for (i in 1 until vis) {
      val keyIdx = sortedTriIdx[i]
      val keyDepth = triDepth[i]
      val keyLight = triLight[i]
      val keyUnder = triUnderside[i]
      var j = i - 1
      while (j >= 0 && triDepth[j] > keyDepth) {
        sortedTriIdx[j + 1] = sortedTriIdx[j]
        triDepth[j + 1] = triDepth[j]
        triLight[j + 1] = triLight[j]
        triUnderside[j + 1] = triUnderside[j]
        j--
      }
      sortedTriIdx[j + 1] = keyIdx
      triDepth[j + 1] = keyDepth
      triLight[j + 1] = keyLight
      triUnderside[j + 1] = keyUnder
    }

    visibleTriCount = vis
  }

  /**
   * Zero-allocation integer scanline triangle rasterizer for 3D pixel objects (8-Bit, 16-Bit, Alchemy).
   * Invokes [emitSpan] for each horizontal pixel row (gridY, gridXStart..gridXEnd inclusive).
   */
  inline fun rasterizeTriangleSpans(
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    pixelSize: Float,
    emitSpan: (gy: Int, gxMin: Int, gxMax: Int) -> Unit,
  ) {
    val invPx = 1f / pixelSize.coerceAtLeast(1f)
    var ax = x0 * invPx; var ay = y0 * invPx
    var bx = x1 * invPx; var by = y1 * invPx
    var cx = x2 * invPx; var cy = y2 * invPx

    // Sort vertices top-to-bottom: ay <= by <= cy
    if (ay > by) {
      val tx = ax; ax = bx; bx = tx
      val ty = ay; ay = by; by = ty
    }
    if (by > cy) {
      val tx = bx; bx = cx; cx = tx
      val ty = by; by = cy; cy = ty
    }
    if (ay > by) {
      val tx = ax; ax = bx; bx = tx
      val ty = ay; ay = by; by = ty
    }

    val yStart = ay.roundToInt()
    val yEnd = cy.roundToInt()
    if (yEnd - yStart > 96) return // Safety guard

    val totalH = (cy - ay).coerceAtLeast(0.001f)
    if (yStart == yEnd) {
      val minX = min(ax, min(bx, cx)).roundToInt()
      val maxX = max(ax, max(bx, cx)).roundToInt()
      emitSpan(yStart, minX, maxX)
      return
    }

    val upperH = (by - ay).coerceAtLeast(0.001f)
    val lowerH = (cy - by).coerceAtLeast(0.001f)

    for (gy in yStart..yEnd) {
      val fy = gy.toFloat()
      val tLong = ((fy - ay) / totalH).coerceIn(0f, 1f)
      val xLong = ax + (cx - ax) * tLong
      val xShort =
        if (fy < by) {
          val t = ((fy - ay) / upperH).coerceIn(0f, 1f)
          ax + (bx - ax) * t
        } else {
          val t = ((fy - by) / lowerH).coerceIn(0f, 1f)
          bx + (cx - bx) * t
        }
      val gxMin = min(xLong, xShort).roundToInt()
      val gxMax = max(xLong, xShort).roundToInt()
      emitSpan(gy, gxMin, gxMax)
    }
  }
}
