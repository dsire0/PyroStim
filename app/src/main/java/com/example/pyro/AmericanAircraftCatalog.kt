package com.example.pyro

/** Historical era driving cruise speed, wingspan feel, and procedural engine audio/haptics. */
enum class AircraftEra {
  WWI_BIPLANE,
  WWII_PISTON,
  COLD_WAR_JET,
  MODERN_STEALTH,
}

/** Iconic American aircraft roster spanning WWI (1917) to present day. */
enum class AircraftType {
  CURTISS_JN4_JENNY,
  THOMAS_MORSE_S4_SCOUT,
  P51D_MUSTANG,
  P38_LIGHTNING,
  F4U_CORSAIR,
  B17_FLYING_FORTRESS,
  F86_SABRE,
  F4_PHANTOM_II,
  SR71_BLACKBIRD,
  F14_TOMCAT,
  F16_FIGHTING_FALCON,
  F22_RAPTOR,
  B2_SPIRIT,
  F35_LIGHTNING_II,
}

/** Local aircraft coordinate mount (+X = nose/forward, -X = tail/aft, +/-Y = wingspan). */
data class VectorEngineMount(val x: Float, val y: Float)

/** Single clean vector outline contour (closed polygon or structural accent stroke). */
data class VectorStroke(val coords: FloatArray, val closed: Boolean = true)

/** Pure geometric vector aircraft definition with zero decals. */
data class AircraftSpec(
  val type: AircraftType,
  val era: AircraftEra,
  val wingspanDp: Float,
  val baseSpeedDp: Float,
  val strokes: List<VectorStroke>,
  val engines: List<VectorEngineMount>,
)

/**
 * Clean, mathematically symmetric top-down luminous vector outlines for 14 iconic American aircraft
 * from WWI to present day. All coordinates live in normalized [-1, +1] airframe space facing +X.
 */
object AmericanAircraftCatalog {
  val all: List<AircraftSpec> =
    listOf(
      // --- WWI Era (1917–1918) ---
      AircraftSpec(
        type = AircraftType.CURTISS_JN4_JENNY,
        era = AircraftEra.WWI_BIPLANE,
        wingspanDp = 58f,
        baseSpeedDp = 155f,
        strokes =
          listOf(
            // Main straight high-aspect biplane wings
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.34f, 0.08f,
                  0.34f, 0.96f,
                  0.24f, 1.00f,
                  -0.02f, 0.94f,
                  -0.04f, 0.08f,
                ),
              ),
            ),
            // Slim fuselage + flared WWI stabilizer
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.76f, 0.06f,
                  0.64f, 0.11f,
                  -0.58f, 0.06f,
                  -0.70f, 0.32f,
                  -0.84f, 0.30f,
                  -0.86f, 0.06f,
                  -0.94f, 0.00f,
                ),
              ),
            ),
            // Subtle biplane wing strut / leading-edge line
            VectorStroke(floatArrayOf(0.16f, -0.82f, 0.16f, 0.82f), closed = false),
          ),
        engines = listOf(VectorEngineMount(0.76f, 0f)),
      ),

      AircraftSpec(
        type = AircraftType.THOMAS_MORSE_S4_SCOUT,
        era = AircraftEra.WWI_BIPLANE,
        wingspanDp = 50f,
        baseSpeedDp = 170f,
        strokes =
          listOf(
            // Compact squared WWI fighter wings
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.36f, 0.10f,
                  0.36f, 0.92f,
                  -0.06f, 0.92f,
                  -0.06f, 0.10f,
                ),
              ),
            ),
            // Short stubby fuselage & squared tailplane
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.68f, 0.12f,
                  0.58f, 0.15f,
                  -0.54f, 0.07f,
                  -0.64f, 0.34f,
                  -0.80f, 0.34f,
                  -0.82f, 0.06f,
                ),
              ),
            ),
          ),
        engines = listOf(VectorEngineMount(0.68f, 0f)),
      ),

      // --- WWII Era (1941–1945) ---
      AircraftSpec(
        type = AircraftType.P51D_MUSTANG,
        era = AircraftEra.WWII_PISTON,
        wingspanDp = 56f,
        baseSpeedDp = 250f,
        strokes =
          listOf(
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.88f, 0.00f,
                  0.76f, 0.08f,
                  0.34f, 0.12f,
                  0.26f, 0.92f,
                  0.14f, 0.98f,
                  -0.08f, 0.92f,
                  -0.18f, 0.11f,
                  -0.66f, 0.07f,
                  -0.74f, 0.34f,
                  -0.86f, 0.32f,
                  -0.90f, 0.05f,
                  -0.94f, 0.00f,
                ),
              ),
            ),
            // Sleek bubble canopy spine accent
            VectorStroke(floatArrayOf(0.24f, 0f, -0.34f, 0f), closed = false),
          ),
        engines = listOf(VectorEngineMount(0.86f, 0f)),
      ),

      AircraftSpec(
        type = AircraftType.P38_LIGHTNING,
        era = AircraftEra.WWII_PISTON,
        wingspanDp = 64f,
        baseSpeedDp = 255f,
        strokes =
          listOf(
            // Main wing + central cockpit pod + iconic twin tail booms + rear tail bar
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.66f, 0.00f,
                  0.52f, 0.10f,
                  0.24f, 0.12f,
                  0.24f, 0.24f,
                  0.46f, 0.27f,
                  0.46f, 0.37f,
                  0.22f, 0.40f,
                  0.10f, 0.96f,
                  -0.02f, 0.98f,
                  -0.14f, 0.92f,
                  -0.20f, 0.39f,
                  -0.78f, 0.36f,
                  -0.86f, 0.32f,
                  -0.86f, 0.27f,
                  -0.76f, 0.27f,
                  -0.76f, 0.00f,
                ),
              ),
            ),
            // Inner cutouts between twin booms & rear tail bar
            VectorStroke(
              floatArrayOf(
                -0.18f, -0.25f,
                -0.66f, -0.25f,
                -0.66f, 0.25f,
                -0.18f, 0.25f,
              ),
              closed = true,
            ),
          ),
        engines =
          listOf(
            VectorEngineMount(0.46f, -0.32f),
            VectorEngineMount(0.46f, 0.32f),
          ),
      ),

      AircraftSpec(
        type = AircraftType.F4U_CORSAIR,
        era = AircraftEra.WWII_PISTON,
        wingspanDp = 58f,
        baseSpeedDp = 248f,
        strokes =
          listOf(
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.86f, 0.00f,
                  0.78f, 0.11f,
                  0.32f, 0.13f,
                  0.30f, 0.34f,
                  0.24f, 0.92f,
                  0.08f, 0.98f,
                  -0.10f, 0.92f,
                  -0.20f, 0.34f,
                  -0.20f, 0.11f,
                  -0.68f, 0.07f,
                  -0.76f, 0.36f,
                  -0.88f, 0.32f,
                  -0.92f, 0.00f,
                ),
              ),
            ),
            // Inverted gull-wing dihedral crease accents
            VectorStroke(floatArrayOf(0.28f, -0.34f, -0.18f, -0.34f), closed = false),
            VectorStroke(floatArrayOf(0.28f, 0.34f, -0.18f, 0.34f), closed = false),
          ),
        engines = listOf(VectorEngineMount(0.86f, 0f)),
      ),

      AircraftSpec(
        type = AircraftType.B17_FLYING_FORTRESS,
        era = AircraftEra.WWII_PISTON,
        wingspanDp = 76f,
        baseSpeedDp = 195f,
        strokes =
          listOf(
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.78f, 0.00f,
                  0.70f, 0.09f,
                  0.30f, 0.11f,
                  0.16f, 0.96f,
                  0.04f, 1.00f,
                  -0.10f, 0.94f,
                  -0.22f, 0.10f,
                  -0.66f, 0.08f,
                  -0.78f, 0.40f,
                  -0.90f, 0.36f,
                  -0.92f, 0.04f,
                  -0.96f, 0.00f,
                ),
              ),
            ),
            // Four engine nacelle pods along the leading edge
            VectorStroke(floatArrayOf(0.32f, -0.26f, 0.12f, -0.26f), closed = false),
            VectorStroke(floatArrayOf(0.32f, 0.26f, 0.12f, 0.26f), closed = false),
            VectorStroke(floatArrayOf(0.24f, -0.52f, 0.06f, -0.52f), closed = false),
            VectorStroke(floatArrayOf(0.24f, 0.52f, 0.06f, 0.52f), closed = false),
          ),
        engines =
          listOf(
            VectorEngineMount(0.32f, -0.26f),
            VectorEngineMount(0.32f, 0.26f),
            VectorEngineMount(0.24f, -0.52f),
            VectorEngineMount(0.24f, 0.52f),
          ),
      ),

      // --- Cold War / Korean & Vietnam Era (1950s–1970s) ---
      AircraftSpec(
        type = AircraftType.F86_SABRE,
        era = AircraftEra.COLD_WAR_JET,
        wingspanDp = 54f,
        baseSpeedDp = 325f,
        strokes =
          listOf(
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.82f, 0.08f,
                  0.32f, 0.13f,
                  -0.18f, 0.92f,
                  -0.32f, 0.92f,
                  -0.28f, 0.13f,
                  -0.62f, 0.10f,
                  -0.84f, 0.36f,
                  -0.92f, 0.34f,
                  -0.84f, 0.09f,
                ),
              ),
            ),
          ),
        engines = listOf(VectorEngineMount(-0.84f, 0f)),
      ),

      AircraftSpec(
        type = AircraftType.F4_PHANTOM_II,
        era = AircraftEra.COLD_WAR_JET,
        wingspanDp = 60f,
        baseSpeedDp = 355f,
        strokes =
          listOf(
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.94f, 0.00f,
                  0.58f, 0.10f,
                  0.26f, 0.18f,
                  -0.24f, 0.86f,
                  -0.44f, 0.86f,
                  -0.40f, 0.22f,
                  -0.68f, 0.18f,
                  -0.88f, 0.38f,
                  -0.94f, 0.34f,
                  -0.84f, 0.12f,
                  -0.78f, 0.00f,
                ),
              ),
            ),
          ),
        engines =
          listOf(
            VectorEngineMount(-0.78f, -0.10f),
            VectorEngineMount(-0.78f, 0.10f),
          ),
      ),

      AircraftSpec(
        type = AircraftType.SR71_BLACKBIRD,
        era = AircraftEra.COLD_WAR_JET,
        wingspanDp = 68f,
        baseSpeedDp = 425f,
        strokes =
          listOf(
            // Razor-slim needle fuselage + chines + rear delta wing + twin engine nacelles
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  1.00f, 0.00f,
                  0.66f, 0.09f,
                  0.10f, 0.11f,
                  -0.18f, 0.26f,
                  0.06f, 0.32f,
                  -0.18f, 0.39f,
                  -0.62f, 0.68f,
                  -0.78f, 0.68f,
                  -0.74f, 0.38f,
                  -0.82f, 0.32f,
                  -0.74f, 0.25f,
                  -0.86f, 0.07f,
                  -0.96f, 0.00f,
                ),
              ),
            ),
            // Twin mid-wing cylindrical nacelle accents
            VectorStroke(floatArrayOf(0.02f, -0.32f, -0.78f, -0.32f), closed = false),
            VectorStroke(floatArrayOf(0.02f, 0.32f, -0.78f, 0.32f), closed = false),
          ),
        engines =
          listOf(
            VectorEngineMount(-0.80f, -0.32f),
            VectorEngineMount(-0.80f, 0.32f),
          ),
      ),

      // --- Modern & Stealth Era (1980s–Present Day) ---
      AircraftSpec(
        type = AircraftType.F14_TOMCAT,
        era = AircraftEra.MODERN_STEALTH,
        wingspanDp = 62f,
        baseSpeedDp = 370f,
        strokes =
          listOf(
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.94f, 0.00f,
                  0.58f, 0.10f,
                  0.32f, 0.24f,
                  -0.30f, 0.94f,
                  -0.44f, 0.92f,
                  -0.34f, 0.26f,
                  -0.60f, 0.24f,
                  -0.86f, 0.44f,
                  -0.92f, 0.40f,
                  -0.84f, 0.22f,
                  -0.84f, 0.12f,
                  -0.70f, 0.08f,
                  -0.70f, 0.00f,
                ),
              ),
            ),
          ),
        engines =
          listOf(
            VectorEngineMount(-0.84f, -0.17f),
            VectorEngineMount(-0.84f, 0.17f),
          ),
      ),

      AircraftSpec(
        type = AircraftType.F16_FIGHTING_FALCON,
        era = AircraftEra.MODERN_STEALTH,
        wingspanDp = 54f,
        baseSpeedDp = 375f,
        strokes =
          listOf(
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.94f, 0.00f,
                  0.56f, 0.09f,
                  0.24f, 0.16f,
                  -0.16f, 0.84f,
                  -0.36f, 0.84f,
                  -0.38f, 0.18f,
                  -0.58f, 0.15f,
                  -0.84f, 0.42f,
                  -0.92f, 0.36f,
                  -0.82f, 0.11f,
                  -0.88f, 0.07f,
                ),
              ),
            ),
          ),
        engines = listOf(VectorEngineMount(-0.88f, 0f)),
      ),

      AircraftSpec(
        type = AircraftType.F22_RAPTOR,
        era = AircraftEra.MODERN_STEALTH,
        wingspanDp = 62f,
        baseSpeedDp = 390f,
        strokes =
          listOf(
            // Chined nose + diamond stealth wings + canted twin tailplanes
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.96f, 0.00f,
                  0.56f, 0.14f,
                  0.32f, 0.20f,
                  -0.14f, 0.90f,
                  -0.36f, 0.90f,
                  -0.44f, 0.24f,
                  -0.58f, 0.24f,
                  -0.86f, 0.50f,
                  -0.94f, 0.44f,
                  -0.84f, 0.18f,
                  -0.84f, 0.06f,
                  -0.76f, 0.00f,
                ),
              ),
            ),
          ),
        engines =
          listOf(
            VectorEngineMount(-0.84f, -0.12f),
            VectorEngineMount(-0.84f, 0.12f),
          ),
      ),

      AircraftSpec(
        type = AircraftType.B2_SPIRIT,
        era = AircraftEra.MODERN_STEALTH,
        wingspanDp = 78f,
        baseSpeedDp = 285f,
        strokes =
          listOf(
            // Unmistakable stealth flying wing with sharp sawtooth W-trailing edge
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.46f, 0.00f,
                  -0.30f, 1.00f,
                  -0.46f, 0.92f,
                  -0.28f, 0.64f,
                  -0.40f, 0.48f,
                  -0.20f, 0.22f,
                  -0.34f, 0.00f,
                ),
              ),
            ),
            // Subtle cockpit ridge accent
            VectorStroke(floatArrayOf(0.28f, 0f, -0.02f, -0.10f, -0.02f, 0.10f), closed = true),
          ),
        engines =
          listOf(
            VectorEngineMount(-0.22f, -0.22f),
            VectorEngineMount(-0.22f, 0.22f),
          ),
      ),

      AircraftSpec(
        type = AircraftType.F35_LIGHTNING_II,
        era = AircraftEra.MODERN_STEALTH,
        wingspanDp = 56f,
        baseSpeedDp = 380f,
        strokes =
          listOf(
            VectorStroke(
              mirrorPolygon(
                floatArrayOf(
                  0.92f, 0.00f,
                  0.52f, 0.14f,
                  0.26f, 0.20f,
                  -0.10f, 0.86f,
                  -0.32f, 0.86f,
                  -0.38f, 0.22f,
                  -0.54f, 0.20f,
                  -0.84f, 0.44f,
                  -0.90f, 0.38f,
                  -0.80f, 0.12f,
                  -0.86f, 0.08f,
                ),
              ),
            ),
          ),
        engines = listOf(VectorEngineMount(-0.86f, 0f)),
      ),
    )

  /** Mirrors a +Y half-contour across the X centerline to form a crisp symmetric closed polygon. */
  private fun mirrorPolygon(half: FloatArray): FloatArray {
    val halfPts = half.size / 2
    val out = ArrayList<Float>(half.size * 2)
    // Forward pass (+Y side)
    for (i in 0 until halfPts) {
      out.add(half[i * 2])
      out.add(half[i * 2 + 1])
    }
    // Reverse pass (-Y side), skipping exact centerline duplicates
    for (i in halfPts - 1 downTo 0) {
      val x = half[i * 2]
      val y = half[i * 2 + 1]
      if (y != 0f) {
        out.add(x)
        out.add(-y)
      }
    }
    return out.toFloatArray()
  }
}
