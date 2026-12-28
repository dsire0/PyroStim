package com.example.pyro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Aircraft3DEngineTest {

  @Test
  fun all18AircraftBuildValid3DMeshesAndProjectCleanly() {
    val projector = Aircraft3DProjector()
    for (type in AircraftType.entries) {
      val mesh = Aircraft3DCatalog.meshFor(type)
      assertTrue("$type should have 3D vertices", mesh.vertexCount >= 12)
      assertTrue("$type should have 3D triangles", mesh.triangleCount >= 12)
      assertTrue("$type should have glowing edges", mesh.edgeCount >= 8)

      // Verify front-facing fuselage & canopy faces are NOT inverted-culled in level flight
      projector.projectMesh(
        mesh = mesh,
        centerX = 500f,
        centerY = 400f,
        scalePx = 80f,
        yawRad = 0f,
        pitchRad = 0f,
        rollRad = 0f,
      )
      var sawFuselage = false
      var sawCanopy = false
      for (i in 0 until projector.visibleTriCount) {
        when (mesh.triRole[projector.sortedTriIdx[i]]) {
          MeshRole.FUSELAGE -> sawFuselage = true
          MeshRole.CANOPY -> sawCanopy = true
        }
      }
      val hasCanopy = mesh.triRole.any { it == MeshRole.CANOPY }
      assertTrue("$type must show front-facing fuselage triangles at level flight", sawFuselage)
      if (hasCanopy) {
        assertTrue("$type must show front-facing canopy triangles at level flight", sawCanopy)
      }

      projector.projectMesh(
        mesh = mesh,
        centerX = 500f,
        centerY = 400f,
        scalePx = 80f,
        yawRad = 0.7f,
        pitchRad = 0.35f,
        rollRad = 0.65f,
      )
      assertTrue("$type should have visible projected faces", projector.visibleTriCount > 0)

      // Verify back-to-front painter's depth ordering invariant
      for (i in 1 until projector.visibleTriCount) {
        assertTrue(
          "Triangles must be sorted back-to-front",
          projector.triDepth[i] >= projector.triDepth[i - 1],
        )
      }

      // Verify scanline pixel rasterizer emits spans for first visible triangle
      val tIdx = projector.sortedTriIdx[0]
      var spans = 0
      projector.rasterizeTriangleSpans(
        projector.sx[mesh.triA[tIdx]],
        projector.sy[mesh.triA[tIdx]],
        projector.sx[mesh.triB[tIdx]],
        projector.sy[mesh.triB[tIdx]],
        projector.sx[mesh.triC[tIdx]],
        projector.sy[mesh.triC[tIdx]],
        pixelSize = 4f,
      ) { _, gxMin, gxMax ->
        assertTrue(gxMax >= gxMin)
        spans++
      }
      assertTrue("Expected rasterized pixel spans for $type", spans > 0)
    }
  }

  @Test
  fun pitchAndRollCauseTrue3DProjectionNotFlat2DRotation() {
    val projector = Aircraft3DProjector()
    val mesh = Aircraft3DCatalog.meshFor(AircraftType.F22_RAPTOR)

    projector.projectMesh(mesh, 500f, 400f, 100f, yawRad = 0f, pitchRad = 0f, rollRad = 0f)
    var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
    var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    for (i in 0 until mesh.vertexCount) {
      if (projector.sx[i] < minX) minX = projector.sx[i]
      if (projector.sx[i] > maxX) maxX = projector.sx[i]
      if (projector.sy[i] < minY) minY = projector.sy[i]
      if (projector.sy[i] > maxY) maxY = projector.sy[i]
    }
    val flatLenX = maxX - minX
    val flatSpanY = maxY - minY

    // Roll 70 degrees right: wingspan must visibly foreshorten along Y and dip right (+Y) wing
    projector.projectMesh(mesh, 500f, 400f, 100f, yawRad = 0f, pitchRad = 0f, rollRad = 1.22f)
    minY = Float.MAX_VALUE; maxY = -Float.MAX_VALUE
    var rightWingZ = 0f
    var leftWingZ = 0f
    for (i in 0 until mesh.vertexCount) {
      if (projector.sy[i] < minY) minY = projector.sy[i]
      if (projector.sy[i] > maxY) maxY = projector.sy[i]
      if (mesh.vy[i] > 0.8f) rightWingZ = projector.wz[i]
      if (mesh.vy[i] < -0.8f) leftWingZ = projector.wz[i]
    }
    val rolledSpanY = maxY - minY
    assertTrue("Right bank roll must foreshorten wingspan", rolledSpanY < flatSpanY * 0.72f)
    assertTrue("Positive roll must dip right (+Y) wing below left (-Y) wing", rightWingZ < leftWingZ)

    // Pitch 60 degrees nose up: fuselage length must visibly foreshorten along X
    projector.projectMesh(mesh, 500f, 400f, 100f, yawRad = 0f, pitchRad = 1.05f, rollRad = 0f)
    minX = Float.MAX_VALUE; maxX = -Float.MAX_VALUE
    for (i in 0 until mesh.vertexCount) {
      if (projector.sx[i] < minX) minX = projector.sx[i]
      if (projector.sx[i] > maxX) maxX = projector.sx[i]
    }
    val pitchedLenX = maxX - minX
    assertTrue("Steep pitch must foreshorten nose-to-tail length", pitchedLenX < flatLenX * 0.75f)
  }

  @Test
  fun persistent3DAircraftStayOnScreenUntilDestroyedByFireworks() {
    var didSpinout = false
    var destroyedCount = 0
    val fw = FireworksEngine()
    val aircraft =
      AircraftFlybyEngine(
        listener =
          object : AircraftEventListener {
            override fun onFlybyLaunched(
              era: AircraftEra,
              engineCount: Int,
              formationSize: Int,
              startXNorm: Float,
              endXNorm: Float,
            ) {}

            override fun onAircraftOverheadPass(era: AircraftEra, formationSize: Int) {}

            override fun onAircraftDamaged(xNorm: Float, yNorm: Float, enteredSpinout: Boolean) {
              if (enteredSpinout) didSpinout = true
            }

            override fun onAircraftDestroyed(
              x: Float,
              y: Float,
              xNorm: Float,
              yNorm: Float,
              era: AircraftEra,
              wingspanPx: Float,
            ) {
              destroyedCount++
            }
          },
      )

    val w = 1080f
    val h = 1920f
    val density = 3f
    aircraft.launchFlyby(w, h, density)
    val initialCount = aircraft.activePlaneCount
    assertTrue("Expected spawned 3D aircraft", initialCount >= 1)

    // Simulate 8 full seconds of autonomous flight without fireworks: all aircraft must stay alive on screen!
    repeat(480) {
      aircraft.update(1f / 60f, w, h, density, fw)
    }
    assertEquals("Aircraft must persist until destroyed by fireworks", initialCount, aircraft.activePlaneCount)

    // Verify craft stays within screen bounds after entering
    val target = aircraft.planes.first { it.active }
    assertTrue("Aircraft X should stay on screen", target.x in -target.wingspanPx..(w + target.wingspanPx))
    assertTrue("Aircraft Y should stay on screen", target.y in -target.wingspanPx..(h + target.wingspanPx))

    // Hit the target repeatedly with direct firework bursts until progressive damage -> spinout -> destruction!
    var hits = 0
    while (target.active && hits < 12) {
      aircraft.notifyFireworkBurst(
        bx = target.x,
        by = target.y,
        blastRadiusPx = 220f,
        energy = 1.1f,
        width = w,
        height = h,
        density = density,
        fireworksEngine = fw,
      )
      aircraft.update(1f / 60f, w, h, density, fw)
      hits++
    }
    // Step through remaining spinout if still spinning
    repeat(120) {
      if (target.active) aircraft.update(1f / 60f, w, h, density, fw)
    }

    assertTrue("Expected aircraft to enter spinout", didSpinout)
    assertTrue("Expected aircraft to be destroyed by fireworks", destroyedCount >= 1)
    assertTrue("Expected tumbling 3D debris shards on destruction", aircraft.activeDebrisCount > 0)
  }

  @Test
  fun alchemyAircraftDestructionUsesNoFlashRingsOrCrackleParticles() {
    var destroyedCount = 0
    val fw = FireworksEngine()
    val aircraft =
      AircraftFlybyEngine(
        listener =
          object : AircraftEventListener {
            override fun onFlybyLaunched(
              era: AircraftEra,
              engineCount: Int,
              formationSize: Int,
              startXNorm: Float,
              endXNorm: Float,
            ) {}

            override fun onAircraftOverheadPass(era: AircraftEra, formationSize: Int) {}

            override fun onAircraftDestroyed(
              x: Float,
              y: Float,
              xNorm: Float,
              yNorm: Float,
              era: AircraftEra,
              wingspanPx: Float,
            ) {
              destroyedCount++
            }
          },
      ).apply { isAlchemyMode = true }

    aircraft.launchFlyby(1080f, 1920f, 3f)
    val target = aircraft.planes.first { it.active }
    var hits = 0
    while (target.active && hits < 14) {
      aircraft.notifyFireworkBurst(target.x, target.y, 240f, 1.2f, 1080f, 1920f, 3f, fw)
      aircraft.update(1f / 60f, 1080f, 1920f, 3f, fw)
      hits++
    }
    repeat(120) {
      if (target.active) aircraft.update(1f / 60f, 1080f, 1920f, 3f, fw)
    }

    assertTrue("Expected aircraft destruction callback", destroyedCount >= 1)
    assertTrue("Alchemy destruction must not spawn floating 3D triangle debris shards", aircraft.activeDebrisCount == 0)
    assertTrue("Alchemy destruction must not spawn flash/shockwave overlays", fw.flashes.none { it.active })
    assertTrue(
      "Alchemy destruction must not spawn crackle-branching firework particles",
      fw.particles.none { it.active && it.triggerType == FireworksEngine.TRIGGER_CRACKLE },
    )
  }
}
