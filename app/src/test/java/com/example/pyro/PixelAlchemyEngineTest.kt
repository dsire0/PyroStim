package com.example.pyro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelAlchemyEngineTest {

  private fun setCell(engine: PixelAlchemyEngine, x: Int, y: Int, mat: Byte, lifeVal: Byte = 60) {
    val idx = y * engine.gridW + x
    engine.material[idx] = mat
    engine.life[idx] = lifeVal
  }

  @Test
  fun gunpowderIgnitedByFireTriggersChainPop() {
    val engine = PixelAlchemyEngine()
    engine.ensureGrid(400f, 600f, 2f)
    val cx = engine.gridW / 2
    val bottom = engine.gridH - 1

    // Pack settled gunpowder pile on the floor touching live fire
    for (dx in -2..2) {
      setCell(engine, cx + dx, bottom, PixelAlchemyEngine.MAT_GUNPOWDER, 0)
      setCell(engine, cx + dx, bottom - 1, PixelAlchemyEngine.MAT_GUNPOWDER, 0)
    }
    setCell(engine, cx, bottom - 2, PixelAlchemyEngine.MAT_FIRE, 40)

    var totalPops = 0
    repeat(20) {
      engine.update(1f / 60f)
      totalPops += engine.telemetry.chainPopCount
    }

    assertTrue("Expected gunpowder chain-reaction pops when touched by fire", totalPops > 0)
  }

  @Test
  fun lavaMeetsWaterCreatesCrustAndSteam() {
    val engine = PixelAlchemyEngine()
    engine.ensureGrid(400f, 600f, 2f)
    val cx = engine.gridW / 2
    val bottom = engine.gridH - 2

    // Water pool on the floor with lava directly above it
    for (dx in -4..4) {
      setCell(engine, cx + dx, bottom, PixelAlchemyEngine.MAT_WATER, 0)
      setCell(engine, cx + dx, bottom - 1, PixelAlchemyEngine.MAT_WATER, 0)
      setCell(engine, cx + dx, bottom - 2, PixelAlchemyEngine.MAT_LAVA, 0)
    }

    var totalSteamHiss = 0
    var sawCrustOrSteam = false
    repeat(15) {
      engine.update(1f / 60f)
      totalSteamHiss += engine.telemetry.steamHissCount
      if (!sawCrustOrSteam) {
        for (m in engine.material) {
          if (m == PixelAlchemyEngine.MAT_CRUST || m == PixelAlchemyEngine.MAT_STEAM) {
            sawCrustOrSteam = true
            break
          }
        }
      }
    }

    assertTrue("Expected steam hiss telemetry when lava hits water", totalSteamHiss > 0)
    assertTrue("Expected volcanic crust or steam to form", sawCrustOrSteam)
  }

  @Test
  fun oilFloatsAboveHeavierWater() {
    val engine = PixelAlchemyEngine()
    engine.ensureGrid(320f, 480f, 2f)
    val x = engine.gridW / 2
    val yBottom = engine.gridH - 1

    // Trap oil underneath water in a 1-cell column walled by crust
    for (dy in 0..5) {
      setCell(engine, x - 1, yBottom - dy, PixelAlchemyEngine.MAT_CRUST, 0)
      setCell(engine, x + 1, yBottom - dy, PixelAlchemyEngine.MAT_CRUST, 0)
    }
    setCell(engine, x, yBottom, PixelAlchemyEngine.MAT_OIL, 0)
    setCell(engine, x, yBottom - 1, PixelAlchemyEngine.MAT_WATER, 0)

    repeat(10) { engine.update(1f / 60f) }

    assertEquals(
      "Water should sink below lighter oil",
      PixelAlchemyEngine.MAT_WATER,
      engine.material[yBottom * engine.gridW + x],
    )
    assertEquals(
      "Oil should float above water",
      PixelAlchemyEngine.MAT_OIL,
      engine.material[(yBottom - 1) * engine.gridW + x],
    )
  }

  @Test
  fun proceduralFireworkAlwaysHasIncandescentCoreAndVoidSweepClearsAll() {
    val engine = PixelAlchemyEngine()
    engine.ensureGrid(1080f, 1920f, 3f)

    engine.injectFireworkBurst(
      screenX = 540f,
      screenY = 800f,
      canvasWidth = 1080f,
      canvasHeight = 1920f,
      breakEnergy = 0.85f,
      isRapidBarrage = false,
      isSalute = false,
    )

    var hasFireOrSpark = false
    for (m in engine.material) {
      if (PixelAlchemyEngine.isFireLike(m)) {
        hasFireOrSpark = true
        break
      }
    }
    assertTrue("Every procedural firework must inject an incandescent fire/spark core", hasFireOrSpark)

    // Verify orientation remap keeps settled matter alive
    engine.update(1f / 60f)
    assertTrue(engine.nonEmptyCount > 0)
    engine.ensureGrid(1920f, 1080f, 3f)
    assertTrue("Rotation remap should preserve active matter", engine.nonEmptyCount > 0)

    // Verify Top-Left Void Sweep vaporizes all cells by completion
    engine.triggerVoidSweep(0.2f, 0.2f)
    assertTrue(engine.voidSweepActive)
    repeat(60) { engine.update(1f / 60f) }

    assertFalse(engine.voidSweepActive)
    assertEquals(0, engine.nonEmptyCount)
  }

  @Test
  fun aircraftDestructionBlastContainsNoInstantGunpowderCore() {
    val engine = PixelAlchemyEngine()
    engine.ensureGrid(1080f, 1920f, 3f)

    engine.injectAircraftDestructionBlast(
      screenX = 540f,
      screenY = 800f,
      canvasWidth = 1080f,
      canvasHeight = 1920f,
      wingspanPx = 180f,
    )

    var hasFireOrSpark = false
    var hasOilOrAsh = false
    var hasGunpowder = false
    for (m in engine.material) {
      if (PixelAlchemyEngine.isFireLike(m)) hasFireOrSpark = true
      if (m == PixelAlchemyEngine.MAT_OIL || m == PixelAlchemyEngine.MAT_ASH) hasOilOrAsh = true
      if (m == PixelAlchemyEngine.MAT_GUNPOWDER) hasGunpowder = true
    }
    assertTrue("Expected fire or spark cells from aircraft blast", hasFireOrSpark)
    assertTrue("Expected oil or ash wreckage cells from aircraft blast", hasOilOrAsh)
    assertFalse("Aircraft blast must not mix gunpowder inside the fireball core", hasGunpowder)

    var chainPops = 0
    repeat(10) {
      engine.update(1f / 60f)
      chainPops += engine.telemetry.chainPopCount
    }
    assertEquals("Empty-grid aircraft blast should not self-detonate overlapping gunpowder circles", 0, chainPops)
  }
}
