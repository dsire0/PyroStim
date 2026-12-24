package com.example.pyro

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.IncandescentWhite
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private enum class PointerGestureMode {
  PENDING,
  DRAGGING,
  HOLDING,
  AIRCRAFT_CHORD,
}

private class ActivePointerState(
  var anchorX: Float,
  var anchorY: Float,
  var currentX: Float,
  var currentY: Float,
  val downTimeMs: Long,
  var lastEmitTimeMs: Long,
  val inBottomZone: Boolean,
  var deferredBurstPending: Boolean,
  var mode: PointerGestureMode = PointerGestureMode.PENDING,
)

private const val HOLD_ACTIVATION_MS = 210L
private const val HOLD_INTERVAL_MS = 100L // 0.1 seconds random bursts while holding
private const val DRAG_INTERVAL_MS = 200L // 0.2 seconds bursts while dragging
private const val BOTTOM_ZONE_START_FRACTION = 0.80f // Bottom 20% of the screen
private const val BOTTOM_CHORD_GRACE_MS = 55L // Brief grace to keep 3-finger launches clean
private const val THREE_FINGER_WINDOW_MS = 240L
private const val RAD_TO_DEG = (180.0 / PI).toFloat()

@Composable
fun FireworksScreen(modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val density = LocalDensity.current.density
  val dragThresholdPx = with(LocalDensity.current) { 14.dp.toPx() }
  val holdBreakoutDragPx = with(LocalDensity.current) { 24.dp.toPx() }
  val canvasDescription = stringResource(R.string.fireworks_canvas_description)

  val audioEngine = remember { PyroAudioEngine(context) }
  val aircraftAudioEngine = remember { AircraftAudioEngine() }
  val hapticsEngine = remember { PyroHapticsEngine(context) }

  val engine = remember {
    FireworksEngine(
      listener =
        object : PyroEventListener {
          override fun onShellDetonated(
            xNorm: Float,
            yNorm: Float,
            zDepth: Float,
            signature: AcousticSignature,
            isRapidBarrage: Boolean,
          ) {
            audioEngine.playShellDetonation(xNorm, yNorm, zDepth, signature, isRapidBarrage)
            hapticsEngine.triggerExplosion(signature, isRapidBarrage)
          }

          override fun onCracklePop(xNorm: Float, yNorm: Float, zDepth: Float, intensity: Float) {
            audioEngine.playCrackle(xNorm, yNorm, zDepth, intensity)
            hapticsEngine.triggerMicroPop()
          }

          override fun onCrossetteSplit(xNorm: Float, yNorm: Float, zDepth: Float, intensity: Float) {
            audioEngine.playCrossetteSplit(xNorm, yNorm, zDepth, intensity)
            hapticsEngine.triggerMicroPop()
          }

          override fun onSubShellBreak(xNorm: Float, yNorm: Float, zDepth: Float, subMass: Float) {
            audioEngine.playSubShellBreak(xNorm, yNorm, zDepth, subMass)
            hapticsEngine.triggerSubShellPop(subMass)
          }
        },
    )
  }

  val aircraftEngine = remember {
    AircraftFlybyEngine(
      listener =
        object : AircraftEventListener {
          override fun onFlybyLaunched(
            era: AircraftEra,
            engineCount: Int,
            formationSize: Int,
            startXNorm: Float,
            endXNorm: Float,
          ) {
            hapticsEngine.triggerFlybyRumble(era, formationSize)
          }
        },
    )
  }

  val activePointers = remember { LinkedHashMap<PointerId, ActivePointerState>() }
  val holdRng = remember { Random(System.nanoTime()) }
  var canvasSize by remember { mutableLongStateOf(0L) }
  val sizeHolder = remember { object { var size = IntSize.Zero } }
  var frameTick by remember { mutableLongStateOf(0L) }
  val aircraftPath = remember { Path() }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_PAUSE -> {
          activePointers.clear()
          audioEngine.pause()
          aircraftAudioEngine.pause()
          hapticsEngine.cancel()
        }
        Lifecycle.Event.ON_RESUME -> {
          audioEngine.resume()
          aircraftAudioEngine.resume()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      activePointers.clear()
      aircraftEngine.clear()
      aircraftAudioEngine.release()
      hapticsEngine.cancel()
      audioEngine.release()
    }
  }

  // Dedicated 60–120fps physics, aircraft flyby, and gesture-cadence frame loop
  LaunchedEffect(density) {
    var lastFrameNanos = 0L
    while (true) {
      withFrameNanos { frameNanos ->
        val dt =
          if (lastFrameNanos == 0L) 0.016f
          else ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.0001f, 0.045f)
        lastFrameNanos = frameNanos

        val width = sizeHolder.size.width.toFloat()
        val height = sizeHolder.size.height.toFloat()
        val nowMs = SystemClock.uptimeMillis()

        if (activePointers.isNotEmpty() && width > 1f && height > 1f) {
          for (state in activePointers.values) {
            if (state.mode == PointerGestureMode.AIRCRAFT_CHORD) continue

            // Flush bottom-20% 1- or 2-finger taps once brief 55ms chord grace elapses
            if (state.deferredBurstPending && nowMs - state.downTimeMs >= BOTTOM_CHORD_GRACE_MS) {
              state.deferredBurstPending = false
              state.lastEmitTimeMs = nowMs
              engine.spawnFirework(
                x = state.anchorX,
                y = state.anchorY,
                density = density,
                canvasWidth = width,
                canvasHeight = height,
                intensityMultiplier = 1.0f,
                isRapidBarrage = false,
              )
            }

            when (state.mode) {
              PointerGestureMode.PENDING -> {
                if (nowMs - state.downTimeMs >= HOLD_ACTIVATION_MS) {
                  state.mode = PointerGestureMode.HOLDING
                  state.lastEmitTimeMs = nowMs
                  spawnRandomHoldBurst(engine, holdRng, width, height, density)
                }
              }
              PointerGestureMode.HOLDING -> {
                if (nowMs - state.lastEmitTimeMs >= HOLD_INTERVAL_MS) {
                  state.lastEmitTimeMs =
                    if (nowMs - state.lastEmitTimeMs > HOLD_INTERVAL_MS * 3L) {
                      nowMs
                    } else {
                      state.lastEmitTimeMs + HOLD_INTERVAL_MS
                    }
                  spawnRandomHoldBurst(engine, holdRng, width, height, density)
                }
              }
              PointerGestureMode.DRAGGING -> {
                if (nowMs - state.lastEmitTimeMs >= DRAG_INTERVAL_MS) {
                  state.lastEmitTimeMs =
                    if (nowMs - state.lastEmitTimeMs > DRAG_INTERVAL_MS * 3L) {
                      nowMs
                    } else {
                      state.lastEmitTimeMs + DRAG_INTERVAL_MS
                    }
                  engine.spawnFirework(
                    x = state.currentX,
                    y = state.currentY,
                    density = density,
                    canvasWidth = width,
                    canvasHeight = height,
                    intensityMultiplier = 0.88f,
                    isRapidBarrage = false,
                  )
                }
              }
              PointerGestureMode.AIRCRAFT_CHORD -> Unit
            }
          }
        }

        val hadActivePlanes = aircraftEngine.activePlaneCount > 0
        val hadActiveVisuals =
          engine.activeParticleCount > 0 ||
            engine.activeInsertCount > 0 ||
            hadActivePlanes ||
            hasActiveFlash(engine)

        if (hadActiveVisuals || activePointers.isNotEmpty()) {
          if (hadActivePlanes) {
            aircraftEngine.update(dt, width, height, density, engine)
            aircraftEngine.syncAudio(aircraftAudioEngine, width, height)
          }
          engine.update(dt, width, height, density)
          frameTick = frameNanos
        }
      }
    }
  }

  val skyColor = MaterialTheme.colorScheme.background
  val whiteCoreArgb = remember { IncandescentWhite.toArgb() }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(skyColor)
        .testTag("fireworks_canvas")
        .semantics { contentDescription = canvasDescription }
        .onSizeChanged { newSize ->
          val oldSize = sizeHolder.size
          if (
            oldSize.width > 10 &&
              oldSize.height > 10 &&
              newSize.width > 10 &&
              newSize.height > 10 &&
              (oldSize.width != newSize.width || oldSize.height != newSize.height)
          ) {
            engine.remapForResize(
              oldSize.width.toFloat(),
              oldSize.height.toFloat(),
              newSize.width.toFloat(),
              newSize.height.toFloat(),
            )
            aircraftEngine.remapForResize(
              oldSize.width.toFloat(),
              oldSize.height.toFloat(),
              newSize.width.toFloat(),
              newSize.height.toFloat(),
            )
          }
          sizeHolder.size = newSize
          canvasSize = (newSize.width.toLong() shl 32) or (newSize.height.toLong() and 0xffffffffL)
        }
        .pointerInput(density, dragThresholdPx, holdBreakoutDragPx) {
          awaitPointerEventScope {
            while (true) {
              val event = awaitPointerEvent()
              val nowMs = SystemClock.uptimeMillis()
              val width = size.width.toFloat()
              val height = size.height.toFloat()
              // Bottom 20% in portrait; guarantees at least a comfortable 112dp strip in short landscape
              val minLandscapeStripPx = 112f * density
              val bottomZoneY =
                minOf(
                  height * BOTTOM_ZONE_START_FRACTION,
                  (height - minLandscapeStripPx).coerceAtLeast(height * 0.65f),
                )
              var newBottomPointerAdded = false

              for (change in event.changes) {
                val id = change.id
                val pos = change.position

                if (change.pressed) {
                  val existing = activePointers[id]
                  if (existing == null) {
                    val inBottom = height > 1f && pos.y >= bottomZoneY
                    val state =
                      ActivePointerState(
                        anchorX = pos.x,
                        anchorY = pos.y,
                        currentX = pos.x,
                        currentY = pos.y,
                        downTimeMs = nowMs,
                        lastEmitTimeMs = nowMs,
                        inBottomZone = inBottom,
                        deferredBurstPending = inBottom,
                        mode = PointerGestureMode.PENDING,
                      )
                    activePointers[id] = state
                    if (inBottom) {
                      newBottomPointerAdded = true
                    } else {
                      // Upper sky: 0ms instant firework detonation
                      engine.spawnFirework(
                        x = pos.x,
                        y = pos.y,
                        density = density,
                        canvasWidth = width,
                        canvasHeight = height,
                        intensityMultiplier = 1.0f,
                        isRapidBarrage = false,
                      )
                    }
                    frameTick = nowMs
                  } else if (existing.mode != PointerGestureMode.AIRCRAFT_CHORD) {
                    existing.currentX = pos.x
                    existing.currentY = pos.y
                    val dist = hypot(pos.x - existing.anchorX, pos.y - existing.anchorY)
                    if (existing.mode == PointerGestureMode.PENDING && dist >= dragThresholdPx) {
                      existing.mode = PointerGestureMode.DRAGGING
                      if (existing.deferredBurstPending) {
                        existing.deferredBurstPending = false
                        existing.lastEmitTimeMs = nowMs
                        engine.spawnFirework(
                          x = existing.anchorX,
                          y = existing.anchorY,
                          density = density,
                          canvasWidth = width,
                          canvasHeight = height,
                          intensityMultiplier = 1.0f,
                          isRapidBarrage = false,
                        )
                      }
                    } else if (
                      existing.mode == PointerGestureMode.HOLDING && dist >= holdBreakoutDragPx
                    ) {
                      existing.mode = PointerGestureMode.DRAGGING
                      existing.anchorX = pos.x
                      existing.anchorY = pos.y
                      existing.lastEmitTimeMs = nowMs
                    }
                  }
                } else {
                  val removed = activePointers.remove(id)
                  // If a single/two-finger quick tap in the bottom zone lifted before 55ms, fire its burst now
                  if (
                    removed != null &&
                      removed.deferredBurstPending &&
                      removed.mode != PointerGestureMode.AIRCRAFT_CHORD
                  ) {
                    engine.spawnFirework(
                      x = removed.anchorX,
                      y = removed.anchorY,
                      density = density,
                      canvasWidth = width,
                      canvasHeight = height,
                      intensityMultiplier = 1.0f,
                      isRapidBarrage = false,
                    )
                    frameTick = nowMs
                  }
                }
                change.consume()
              }

              // Check for a clean 3-finger tap within the bottom 20% of the screen!
              if (newBottomPointerAdded) {
                val eligible =
                  activePointers.values.filter {
                    it.inBottomZone &&
                      it.mode != PointerGestureMode.AIRCRAFT_CHORD &&
                      (nowMs - it.downTimeMs <= THREE_FINGER_WINDOW_MS)
                  }
                if (eligible.size >= 3) {
                  for (i in 0 until 3) {
                    eligible[i].mode = PointerGestureMode.AIRCRAFT_CHORD
                    eligible[i].deferredBurstPending = false
                  }
                  aircraftEngine.launchFlyby(width, height, density)
                  aircraftEngine.syncAudio(aircraftAudioEngine, width, height)
                  frameTick = nowMs
                }
              }
            }
          }
        },
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      @Suppress("UNUSED_EXPRESSION") frameTick
      @Suppress("UNUSED_EXPRESSION") canvasSize

      // 1. Atmospheric detonation flash halos & Salute shockwave rings
      val flashes = engine.flashes
      for (i in flashes.indices) {
        val f = flashes[i]
        if (!f.active) continue
        val t = (f.age / f.lifetime).coerceIn(0f, 1f)
        val fade = (1f - t) * (1f - t)
        val radius = (f.maxRadius * (0.42f + 0.58f * t)).coerceAtLeast(1f)
        val tintColor = Color(f.colorArgb)
        val center = Offset(f.x, f.y)

        val coreBoost = if (f.isShockwaveRing) 0.72f else 0.34f
        val haloBoost = if (f.isShockwaveRing) 0.42f else 0.24f

        drawCircle(
          brush =
            Brush.radialGradient(
              0.0f to IncandescentWhite.copy(alpha = (coreBoost * fade).coerceIn(0f, 1f)),
              0.30f to tintColor.copy(alpha = (haloBoost * fade).coerceIn(0f, 1f)),
              1.0f to Color.Transparent,
              center = center,
              radius = radius,
            ),
          radius = radius,
          center = center,
          blendMode = BlendMode.Plus,
        )

        if (f.isShockwaveRing) {
          val ringRadius = (f.maxRadius * (0.25f + 0.95f * t)).coerceAtLeast(1f)
          drawCircle(
            color = IncandescentWhite.copy(alpha = (0.48f * fade).coerceIn(0f, 1f)),
            radius = ringRadius,
            center = center,
            style = Stroke(width = (3.5f * density * (1f - t * 0.6f)).coerceAtLeast(1f)),
            blendMode = BlendMode.Plus,
          )
        }
      }

      // 2. Subtle dim drifting ember dots for traveling Stutata / Thousand Chrysanthemums inserts
      val inserts = engine.inserts
      for (i in inserts.indices) {
        val ins = inserts[i]
        if (!ins.active) continue
        drawCircle(
          color = Color(ins.primaryMaterial.tailArgb).copy(alpha = 0.45f),
          radius = 1.6f * density,
          center = Offset(ins.x, ins.y),
          blendMode = BlendMode.Plus,
        )
      }

      // 3. Modular physics particles & aircraft engine sparks/streamers
      val particles = engine.particles
      for (i in particles.indices) {
        val p = particles[i]
        if (!p.active) continue

        val burnAge = p.age - p.igniteDelaySec
        if (burnAge < 0f) continue

        val progress = (burnAge / p.lifetime).coerceIn(0f, 1f)
        var alpha = (1f - progress).pow(1.42f)

        val depthLum = (0.84f + p.z * 0.00055f).coerceIn(0.55f, 1.15f)
        alpha *= depthLum

        if (p.strobeFreq > 0f && progress > 0.14f) {
          val wave = sin(burnAge * p.strobeFreq + p.strobePhase)
          alpha *= (0.30f + 0.70f * (wave * 0.5f + 0.5f))
        }

        val clampedAlpha = alpha.coerceIn(0f, 1f)
        if (clampedAlpha <= 0.015f) continue

        val argb =
          when {
            progress < p.coreHeatFraction -> {
              val k = progress / p.coreHeatFraction.coerceAtLeast(0.01f)
              lerpArgb(whiteCoreArgb, p.startColor, k)
            }
            progress < 0.80f -> {
              val k = (progress - p.coreHeatFraction) / (0.80f - p.coreHeatFraction)
              lerpArgb(p.startColor, p.endColor, k)
            }
            else -> {
              val k = (progress - 0.80f) / 0.20f
              lerpArgb(p.endColor, p.tailColor, k * 0.65f)
            }
          }

        val starColor = Color(argb)
        val tailBaseColor = Color(lerpArgb(argb, p.tailColor, 0.35f))

        val count = p.trailCount
        if (count >= 2) {
          val maxPts = p.trailMaxCount
          val oldestIdx = (p.trailHead - (count - 1) + maxPts) % maxPts
          var prevX = p.trailX[oldestIdx]
          var prevY = p.trailY[oldestIdx]

          for (step in 1 until count) {
            val idx = (oldestIdx + step) % maxPts
            val curX = p.trailX[idx]
            val curY = p.trailY[idx]
            val frac = step.toFloat() / count.toFloat()
            val segAlpha = (clampedAlpha * frac * frac * 0.72f).coerceIn(0f, 1f)
            if (segAlpha > 0.01f) {
              val strokeWidth = (p.radius * (0.45f + 1.05f * frac)).coerceAtLeast(1f)
              drawLine(
                color = tailBaseColor.copy(alpha = segAlpha),
                start = Offset(prevX, prevY),
                end = Offset(curX, curY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus,
              )
            }
            prevX = curX
            prevY = curY
          }

          val headAlpha = (clampedAlpha * 0.82f).coerceIn(0f, 1f)
          if (headAlpha > 0.01f) {
            drawLine(
              color = starColor.copy(alpha = headAlpha),
              start = Offset(prevX, prevY),
              end = Offset(p.x, p.y),
              strokeWidth = (p.radius * 1.45f).coerceAtLeast(1.2f),
              cap = StrokeCap.Round,
              blendMode = BlendMode.Plus,
            )
          }
        }

        val headCenter = Offset(p.x, p.y)
        val liveRadius = (p.radius * (1.05f - 0.35f * progress)).coerceAtLeast(0.8f)

        if (!p.isSubParticle || liveRadius > 1.6f) {
          drawCircle(
            color = starColor.copy(alpha = (clampedAlpha * 0.22f).coerceIn(0f, 1f)),
            radius = liveRadius * 2.85f,
            center = headCenter,
            blendMode = BlendMode.Plus,
          )
        }

        drawCircle(
          color = starColor.copy(alpha = (clampedAlpha * 0.94f).coerceIn(0f, 1f)),
          radius = liveRadius * 1.12f,
          center = headCenter,
          blendMode = BlendMode.Plus,
        )

        if (progress < 0.72f) {
          val coreAlpha = (clampedAlpha * (1f - progress * 0.8f) * 0.90f).coerceIn(0f, 1f)
          drawCircle(
            color = IncandescentWhite.copy(alpha = coreAlpha),
            radius = liveRadius * 0.52f,
            center = headCenter,
            blendMode = BlendMode.Plus,
          )
        }
      }

      // 4. Clean luminous vector outlines for active American aircraft (no decals)
      val planes = aircraftEngine.planes
      val outerGlowStroke = Stroke(width = 5.6f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
      val crispOutlineStroke = Stroke(width = 1.9f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)

      for (i in planes.indices) {
        val plane = planes[i]
        if (!plane.active || !plane.visible) continue
        val halfSpan = plane.wingspanPx * 0.5f
        val glowTint = Color(plane.streamer.primaryMaterial.primaryArgb)

        withTransform({
          translate(left = plane.x, top = plane.y)
          rotate(degrees = plane.headingRad * RAD_TO_DEG, pivot = Offset.Zero)
        }) {
          for (vecStroke in plane.spec.strokes) {
            val coords = vecStroke.coords
            if (coords.size < 4) continue
            aircraftPath.rewind()
            aircraftPath.moveTo(coords[0] * halfSpan, coords[1] * halfSpan)
            var idx = 2
            while (idx < coords.size) {
              aircraftPath.lineTo(coords[idx] * halfSpan, coords[idx + 1] * halfSpan)
              idx += 2
            }
            if (vecStroke.closed) {
              aircraftPath.close()
            }

            // Soft additive luminous outer silhouette glow
            drawPath(
              path = aircraftPath,
              color = glowTint.copy(alpha = 0.44f),
              style = outerGlowStroke,
              blendMode = BlendMode.Plus,
            )
            // Razor-sharp clean luminous vector outline
            drawPath(
              path = aircraftPath,
              color = IncandescentWhite.copy(alpha = 0.96f),
              style = crispOutlineStroke,
            )
          }

          // Hot incandescent ember glow right at each engine/motor nozzle
          for (mount in plane.spec.engines) {
            val mx = mount.x * halfSpan
            val my = mount.y * halfSpan
            drawCircle(
              color = glowTint.copy(alpha = 0.55f),
              radius = 4.8f * density,
              center = Offset(mx, my),
              blendMode = BlendMode.Plus,
            )
            drawCircle(
              color = IncandescentWhite.copy(alpha = 0.98f),
              radius = 2.0f * density,
              center = Offset(mx, my),
              blendMode = BlendMode.Plus,
            )
          }
        }
      }
    }
  }
}

private fun spawnRandomHoldBurst(
  engine: FireworksEngine,
  rng: Random,
  width: Float,
  height: Float,
  density: Float,
) {
  val rx = width * (0.08f + rng.nextFloat() * 0.84f)
  val ry = height * (0.10f + rng.nextFloat() * 0.74f)
  engine.spawnFirework(
    x = rx,
    y = ry,
    density = density,
    canvasWidth = width,
    canvasHeight = height,
    intensityMultiplier = 0.82f,
    isRapidBarrage = true,
  )
}

private fun hasActiveFlash(engine: FireworksEngine): Boolean {
  val flashes = engine.flashes
  for (i in flashes.indices) {
    if (flashes[i].active) return true
  }
  return false
}

private fun lerpArgb(start: Int, end: Int, t: Float): Int {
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
  return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}
