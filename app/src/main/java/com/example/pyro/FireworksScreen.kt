package com.example.pyro

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.IncandescentWhite
import kotlin.math.hypot
import kotlin.random.Random
import kotlinx.coroutines.delay

private enum class PointerGestureMode {
  PENDING,
  DRAGGING,
  HOLDING,
  FINALE_HOLD,
  AIRCRAFT_CHORD,
  CORNER_TRIGGER,
}

private class ActivePointerState(
  var anchorX: Float,
  var anchorY: Float,
  var currentX: Float,
  var currentY: Float,
  var prevX: Float,
  var prevY: Float,
  var lastMoveTimeMs: Long,
  var vx: Float = 0f,
  var vy: Float = 0f,
  var peakVx: Float = 0f,
  var peakVy: Float = 0f,
  var peakSpeed: Float = 0f,
  var peakSpeedTimeMs: Long = 0L,
  val downTimeMs: Long,
  var lastEmitTimeMs: Long,
  val inBottomZone: Boolean,
  var deferredBurstPending: Boolean,
  var mode: PointerGestureMode = PointerGestureMode.PENDING,
  var cornerTrigger: ScreenCorner? = null,
)

private const val HOLD_ACTIVATION_MS = 210L
private const val HOLD_INTERVAL_MS = 100L // 0.1 seconds random bursts while holding
private const val DRAG_INTERVAL_MS = 200L // 0.2 seconds bursts while dragging
private const val FINALE_HOLD_ACTIVATION_MS = 240L // Two-finger hold Grand Finale salvo
private const val FLICK_MAX_DURATION_MS = 290L // Fast 360-degree flick rocket window
private const val CORNER_TAP_MAX_MS = 380L // Clean tap window for corner event triggers
private const val MODE_TRANSITION_DURATION_SEC = 1.35f
private const val BOTTOM_ZONE_START_FRACTION = 0.80f // Bottom 20% of the screen
private const val BOTTOM_CHORD_GRACE_MS = 55L // Brief grace to keep 3-finger launches clean
private const val THREE_FINGER_WINDOW_MS = 240L

@Composable
fun FireworksScreen(modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val density = LocalDensity.current.density
  val dragThresholdPx = with(LocalDensity.current) { 14.dp.toPx() }
  val holdBreakoutDragPx = with(LocalDensity.current) { 24.dp.toPx() }
  val flickMinDistancePx = with(LocalDensity.current) { 36.dp.toPx() }
  val flickMinVelocityPx = with(LocalDensity.current) { 460.dp.toPx() }
  val cornerHitSizePx = with(LocalDensity.current) { CornerTriggerDetector.CORNER_HIT_SIZE_DP.dp.toPx() }
  val canvasDescription = stringResource(R.string.fireworks_canvas_description)

  // Brief, chrome-free controls overlay shown on every app load (fades on first touch or ~4.8s)
  var showControlsOverlay by remember { mutableStateOf(true) }
  var overlayDismissed by remember { mutableStateOf(false) }
  val overlayAlpha = remember { Animatable(0f) }

  LaunchedEffect(showControlsOverlay, overlayDismissed) {
    if (!showControlsOverlay) return@LaunchedEffect
    if (overlayDismissed) {
      overlayAlpha.animateTo(0f, animationSpec = tween(durationMillis = 280))
      showControlsOverlay = false
    } else {
      overlayAlpha.animateTo(1f, animationSpec = tween(durationMillis = 550))
      delay(4800L)
      overlayAlpha.animateTo(0f, animationSpec = tween(durationMillis = 900))
      showControlsOverlay = false
    }
  }

  val audioEngine = remember { PyroAudioEngine(context) }
  val aircraftAudioEngine = remember { AircraftAudioEngine() }
  val hapticsEngine = remember { PyroHapticsEngine(context) }
  val sizeHolder = remember { object { var size = IntSize.Zero } }
  val modeHolder = remember { object { var mode = PresentationMode.LUMINOUS_OLED } }
  val alchemyEngine = remember { PixelAlchemyEngine() }
  val alchemyRenderer = remember { PixelAlchemyRenderer() }

  val aircraftEngineRef = remember { arrayOfNulls<AircraftFlybyEngine>(1) }
  val engineRef = remember { arrayOfNulls<FireworksEngine>(1) }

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
            hapticsEngine.triggerExplosion(signature, zDepth, isRapidBarrage)
            val w = sizeHolder.size.width.toFloat()
            val h = sizeHolder.size.height.toFloat()
            if (w > 1f && h > 1f) {
              val fw = engineRef[0]
              val ac = aircraftEngineRef[0]
              if (fw != null && ac != null && ac.activePlaneCount > 0) {
                val blastRadiusPx =
                  ((if (signature.isSalute) 150f else 112f) + signature.breakEnergy * 78f) * density
                ac.notifyFireworkBurst(
                  bx = xNorm * w,
                  by = yNorm * h,
                  blastRadiusPx = blastRadiusPx,
                  energy = if (signature.isSalute) signature.breakEnergy * 1.35f else signature.breakEnergy,
                  width = w,
                  height = h,
                  density = density,
                  fireworksEngine = fw,
                )
              }
              if (modeHolder.mode == PresentationMode.PIXEL_ALCHEMY) {
                alchemyEngine.ensureGrid(w, h, density)
                alchemyEngine.injectFireworkBurst(
                  screenX = xNorm * w,
                  screenY = yNorm * h,
                  canvasWidth = w,
                  canvasHeight = h,
                  breakEnergy = signature.breakEnergy,
                  isRapidBarrage = isRapidBarrage,
                  isSalute = signature.isSalute,
                )
              }
            }
          }

          override fun onMortarLaunched(
            xNorm: Float,
            yNorm: Float,
            zDepth: Float,
            launchEnergy: Float,
          ) {
            audioEngine.playMortarLaunch(xNorm, yNorm, zDepth, launchEnergy)
            hapticsEngine.triggerMortarThump(launchEnergy)
          }

          override fun onCracklePop(xNorm: Float, yNorm: Float, zDepth: Float, intensity: Float) {
            audioEngine.playCrackle(xNorm, yNorm, zDepth, intensity)
            hapticsEngine.triggerMicroPop(zDepth)
            if (modeHolder.mode == PresentationMode.PIXEL_ALCHEMY) {
              val w = sizeHolder.size.width.toFloat()
              val h = sizeHolder.size.height.toFloat()
              if (w > 1f && h > 1f) {
                alchemyEngine.injectSubPop(xNorm * w, yNorm * h, w, h, intensity * 0.65f)
              }
            }
          }

          override fun onCrossetteSplit(xNorm: Float, yNorm: Float, zDepth: Float, intensity: Float) {
            audioEngine.playCrossetteSplit(xNorm, yNorm, zDepth, intensity)
            hapticsEngine.triggerMicroPop(zDepth)
            if (modeHolder.mode == PresentationMode.PIXEL_ALCHEMY) {
              val w = sizeHolder.size.width.toFloat()
              val h = sizeHolder.size.height.toFloat()
              if (w > 1f && h > 1f) {
                alchemyEngine.injectSubPop(xNorm * w, yNorm * h, w, h, intensity * 0.85f)
              }
            }
          }

          override fun onSubShellBreak(xNorm: Float, yNorm: Float, zDepth: Float, subMass: Float) {
            audioEngine.playSubShellBreak(xNorm, yNorm, zDepth, subMass)
            hapticsEngine.triggerSubShellPop(subMass, zDepth)
            val w = sizeHolder.size.width.toFloat()
            val h = sizeHolder.size.height.toFloat()
            if (w > 1f && h > 1f) {
              val fw = engineRef[0]
              val ac = aircraftEngineRef[0]
              if (fw != null && ac != null && ac.activePlaneCount > 0) {
                ac.notifyFireworkBurst(
                  bx = xNorm * w,
                  by = yNorm * h,
                  blastRadiusPx = (82f + subMass * 50f) * density,
                  energy = 0.65f + subMass * 0.45f,
                  width = w,
                  height = h,
                  density = density,
                  fireworksEngine = fw,
                )
              }
              if (modeHolder.mode == PresentationMode.PIXEL_ALCHEMY) {
                alchemyEngine.injectSubPop(xNorm * w, yNorm * h, w, h, subMass)
              }
            }
          }
        },
    ).also { engineRef[0] = it }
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

          override fun onAircraftOverheadPass(era: AircraftEra, formationSize: Int) {
            hapticsEngine.triggerAircraftOverheadPass(era, formationSize)
          }

          override fun onAircraftDamaged(
            xNorm: Float,
            yNorm: Float,
            enteredSpinout: Boolean,
          ) {
            audioEngine.playCrackle(xNorm, yNorm, zDepth = 0.22f, intensity = if (enteredSpinout) 0.95f else 0.55f)
            hapticsEngine.triggerAircraftHit(enteredSpinout)
          }

          override fun onAircraftDestroyed(
            x: Float,
            y: Float,
            xNorm: Float,
            yNorm: Float,
            era: AircraftEra,
            wingspanPx: Float,
          ) {
            val destroySig =
              AcousticSignature(
                shellMass = 0.96f,
                burstVelocity = 0.92f,
                breakEnergy = 1.0f,
                trailDensity = 0.78f,
                materialTexture = MaterialAcousticTexture.CRACKLE_PRIMED,
                kineticLayer = KineticAcousticLayer.NONE,
                isSalute = true,
                isSoftBreak = false,
                subShellCount = 0,
              )
            audioEngine.playShellDetonation(xNorm, yNorm, zDepth = 0.16f, sig = destroySig, isRapidBarrage = false)
            hapticsEngine.triggerAircraftDestroyed()
            if (modeHolder.mode == PresentationMode.PIXEL_ALCHEMY) {
              val w = sizeHolder.size.width.toFloat()
              val h = sizeHolder.size.height.toFloat()
              if (w > 1f && h > 1f) {
                alchemyEngine.ensureGrid(w, h, density)
                alchemyEngine.injectAircraftDestructionBlast(x, y, w, h, wingspanPx)
              }
            }
          }
        },
    ).also { aircraftEngineRef[0] = it }
  }

  val activePointers = remember { LinkedHashMap<PointerId, ActivePointerState>() }
  var presentationMode by remember { mutableStateOf(PresentationMode.LUMINOUS_OLED) }
  var modeSwitchTimeMs by remember { mutableLongStateOf(-10_000L) }
  val oledBadgeAlpha = remember { Animatable(0f) }

  LaunchedEffect(presentationMode, modeSwitchTimeMs) {
    if (modeSwitchTimeMs >= 0L && presentationMode == PresentationMode.LUMINOUS_OLED) {
      oledBadgeAlpha.snapTo(0.75f)
      delay(720L)
      oledBadgeAlpha.animateTo(0f, animationSpec = tween(durationMillis = 420))
    } else {
      oledBadgeAlpha.snapTo(0f)
    }
  }
  val finaleConductor = remember {
    object {
      var beatIndex: Int = 0
      var lastBeatMs: Long = 0L
      fun reset() {
        beatIndex = 0
        lastBeatMs = 0L
      }
    }
  }
  val holdRng = remember { Random(System.nanoTime()) }
  var canvasSize by remember { mutableLongStateOf(0L) }
  var frameTick by remember { mutableLongStateOf(0L) }
  val frameCounterHolder = remember { object { var value = 0L } }
  val oledRenderer = remember { LuminousOledRenderer() }

  // Unified audio + visual + haptic presentation switcher
  fun switchPresentationMode(nextMode: PresentationMode, nowMs: Long) {
    val prevMode = presentationMode
    presentationMode = nextMode
    modeHolder.mode = nextMode
    aircraftEngine.isAlchemyMode = nextMode == PresentationMode.PIXEL_ALCHEMY
    modeSwitchTimeMs = nowMs
    if (nextMode == PresentationMode.PIXEL_ALCHEMY) {
      val w = sizeHolder.size.width.toFloat()
      val h = sizeHolder.size.height.toFloat()
      if (w > 1f && h > 1f) {
        alchemyEngine.ensureGrid(w, h, density)
      }
    } else if (prevMode == PresentationMode.PIXEL_ALCHEMY) {
      alchemyEngine.clear()
    }
    audioEngine.setPresentationMode(nextMode)
    aircraftAudioEngine.setPresentationMode(nextMode)
    audioEngine.playModeSwitchChime(nextMode)
    hapticsEngine.triggerModeSwitch(nextMode)
    frameTick = nowMs
  }

  // Centralized 4-corner event dispatcher:
  // - TOP_RIGHT cycles OLED -> 8-Bit -> 16-Bit -> Pixel Alchemy
  // - BOTTOM_RIGHT acts as a 1-tap shortcut for a 3-finger aircraft/helicopter flyby
  // - TOP_LEFT (Alchemy mode only) triggers an expanding Void Sweep to vaporize settled pixels
  fun handleCornerEvent(corner: ScreenCorner, nowMs: Long) {
    when (corner) {
      ScreenCorner.TOP_RIGHT -> switchPresentationMode(presentationMode.next(), nowMs)
      ScreenCorner.BOTTOM_RIGHT -> {
        val width = sizeHolder.size.width.toFloat()
        val height = sizeHolder.size.height.toFloat()
        if (width > 1f && height > 1f) {
          finaleConductor.reset()
          aircraftEngine.launchFlyby(width, height, density)
          aircraftEngine.syncAudio(aircraftAudioEngine, width, height)
          frameTick = nowMs
        }
      }
      ScreenCorner.TOP_LEFT -> {
        if (modeHolder.mode == PresentationMode.PIXEL_ALCHEMY) {
          alchemyEngine.triggerVoidSweep(originXNorm = 0.5f, originYNorm = 0.5f)
          audioEngine.playVoidSweep()
          hapticsEngine.triggerVoidSweep()
          frameTick = nowMs
        }
      }
      ScreenCorner.BOTTOM_LEFT -> Unit
    }
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_PAUSE -> {
          activePointers.clear()
          finaleConductor.reset()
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
      finaleConductor.reset()
      alchemyEngine.clear()
      alchemyRenderer.release()
      aircraftEngine.clear()
      aircraftAudioEngine.release()
      hapticsEngine.cancel()
      audioEngine.release()
    }
  }

  // Dedicated 60–120fps physics, aircraft flyby, and multi-touch gesture-cadence frame loop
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
          // Promote 2+ stationary non-chord fingers into a choreographed Grand Finale salvo
          var stationaryEligibleCount = 0
          for (state in activePointers.values) {
            if (
              (state.mode == PointerGestureMode.PENDING ||
                state.mode == PointerGestureMode.HOLDING ||
                state.mode == PointerGestureMode.FINALE_HOLD) &&
                nowMs - state.downTimeMs >= FINALE_HOLD_ACTIVATION_MS
            ) {
              stationaryEligibleCount++
            }
          }

          if (stationaryEligibleCount >= 2) {
            for (state in activePointers.values) {
              if (
                state.mode == PointerGestureMode.PENDING ||
                  state.mode == PointerGestureMode.HOLDING
              ) {
                state.mode = PointerGestureMode.FINALE_HOLD
                state.deferredBurstPending = false
              }
            }
          } else {
            // If fewer than 2 fingers remain in FINALE_HOLD, smoothly release back to single hold
            var finaleCount = 0
            for (state in activePointers.values) {
              if (state.mode == PointerGestureMode.FINALE_HOLD) finaleCount++
            }
            if (finaleCount < 2) {
              if (finaleCount == 1) {
                for (state in activePointers.values) {
                  if (state.mode == PointerGestureMode.FINALE_HOLD) {
                    state.mode = PointerGestureMode.HOLDING
                    state.lastEmitTimeMs = nowMs
                  }
                }
              }
              finaleConductor.reset()
            }
          }

          var activeFinalePointers = 0
          for (state in activePointers.values) {
            if (
              state.mode == PointerGestureMode.AIRCRAFT_CHORD ||
                state.mode == PointerGestureMode.CORNER_TRIGGER
            ) {
              continue
            }
            if (state.mode == PointerGestureMode.FINALE_HOLD) {
              activeFinalePointers++
              continue
            }

            // Flush bottom-20% 1- or 2-finger taps once brief 55ms chord grace elapses
            // (hold back briefly if the finger is currently streaking in any 360-degree flick)
            val moveDist = hypot(state.currentX - state.anchorX, state.currentY - state.anchorY)
            val moveSpeed = maxOf(hypot(state.vx, state.vy), state.peakSpeed)
            val isLikelyFlick =
              nowMs - state.downTimeMs < FLICK_MAX_DURATION_MS &&
                moveDist >= dragThresholdPx * 0.65f &&
                moveSpeed >= flickMinVelocityPx * 0.55f

            if (
              state.deferredBurstPending &&
                !isLikelyFlick &&
                nowMs - state.downTimeMs >= BOTTOM_CHORD_GRACE_MS
            ) {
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
              PointerGestureMode.FINALE_HOLD,
              PointerGestureMode.AIRCRAFT_CHORD,
              PointerGestureMode.CORNER_TRIGGER -> Unit
            }
          }

          // Conduct escalating two-finger Grand Finale beats
          if (activeFinalePointers >= 2) {
            val beatIntervalMs =
              (280L - (finaleConductor.beatIndex.coerceAtMost(12) * 7L)).coerceAtLeast(195L)
            if (
              finaleConductor.lastBeatMs == 0L ||
                nowMs - finaleConductor.lastBeatMs >= beatIntervalMs
            ) {
              finaleConductor.lastBeatMs = nowMs
              val isClimax =
                engine.spawnFinaleSalvoBeat(finaleConductor.beatIndex, width, height, density)
              hapticsEngine.triggerFinaleCrescendoPulse(isClimax)
              finaleConductor.beatIndex++
            }
          }
        } else if (finaleConductor.lastBeatMs != 0L) {
          finaleConductor.reset()
        }

        val modeTransitionActive =
          modeSwitchTimeMs >= 0L && (nowMs - modeSwitchTimeMs) <= (MODE_TRANSITION_DURATION_SEC * 1000f).toLong()
        val hadActivePlanes = aircraftEngine.activePlaneCount > 0 || aircraftEngine.activeDebrisCount > 0
        val isAlchemy = modeHolder.mode == PresentationMode.PIXEL_ALCHEMY
        val hasAlchemyActivity =
          isAlchemy && (alchemyEngine.nonEmptyCount > 0 || alchemyEngine.voidSweepActive)
        val hadActiveVisuals =
          engine.activeParticleCount > 0 ||
            engine.activeInsertCount > 0 ||
            engine.activeMortarCount > 0 ||
            hadActivePlanes ||
            hasAlchemyActivity ||
            modeTransitionActive ||
            hasActiveFlash(engine)

        if (hadActiveVisuals || activePointers.isNotEmpty()) {
          if (hadActivePlanes) {
            aircraftEngine.update(dt, width, height, density, engine)
            aircraftEngine.syncAudio(aircraftAudioEngine, width, height)
          }
          engine.update(dt, width, height, density)
          if (isAlchemy && width > 1f && height > 1f) {
            alchemyEngine.ensureGrid(width, height, density)
            if (engine.activeMortarCount > 0) {
              alchemyEngine.injectMortarWake(engine.mortars, width, height)
            }
            if (aircraftEngine.activePlaneCount > 0) {
              alchemyEngine.applyAircraftInteraction(aircraftEngine, engine, width, height, density, dt)
            }
            alchemyEngine.update(dt)
            audioEngine.playAlchemyReactions(alchemyEngine.telemetry)
            if (alchemyEngine.telemetry.chainPopCount > 0) {
              hapticsEngine.triggerAlchemyChainPop(alchemyEngine.telemetry.chainPopCount)
            }
          }
          frameCounterHolder.value++
          frameTick = frameNanos
        }
      }
    }
  }

  val skyColor = MaterialTheme.colorScheme.background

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
          if (modeHolder.mode == PresentationMode.PIXEL_ALCHEMY && newSize.width > 10 && newSize.height > 10) {
            alchemyEngine.ensureGrid(newSize.width.toFloat(), newSize.height.toFloat(), density)
          }
          canvasSize = (newSize.width.toLong() shl 32) or (newSize.height.toLong() and 0xffffffffL)
        }
        .pointerInput(
          density,
          dragThresholdPx,
          holdBreakoutDragPx,
          flickMinDistancePx,
          flickMinVelocityPx,
          cornerHitSizePx,
        ) {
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
                  if (showControlsOverlay && !overlayDismissed) {
                    overlayDismissed = true
                  }

                  val existing = activePointers[id]
                  if (existing == null) {
                    val hitCorner =
                      CornerTriggerDetector.detectCorner(
                        x = pos.x,
                        y = pos.y,
                        width = width,
                        height = height,
                        cornerSizePx = cornerHitSizePx,
                      )
                    if (
                      hitCorner != null &&
                        CornerTriggerDetector.isCornerAssigned(hitCorner, modeHolder.mode)
                    ) {
                      // Assigned corner touch point: defer action to tap-up without firing a stray burst
                      val isBottomRight = hitCorner == ScreenCorner.BOTTOM_RIGHT
                      activePointers[id] =
                        ActivePointerState(
                          anchorX = pos.x,
                          anchorY = pos.y,
                          currentX = pos.x,
                          currentY = pos.y,
                          prevX = pos.x,
                          prevY = pos.y,
                          lastMoveTimeMs = nowMs,
                          downTimeMs = nowMs,
                          lastEmitTimeMs = nowMs,
                          inBottomZone = isBottomRight,
                          deferredBurstPending = false,
                          mode = PointerGestureMode.CORNER_TRIGGER,
                          cornerTrigger = hitCorner,
                        )
                      if (isBottomRight) {
                        newBottomPointerAdded = true
                      }
                      frameTick = nowMs
                    } else {
                      val inBottom = height > 1f && pos.y >= bottomZoneY
                      val state =
                        ActivePointerState(
                          anchorX = pos.x,
                          anchorY = pos.y,
                          currentX = pos.x,
                          currentY = pos.y,
                          prevX = pos.x,
                          prevY = pos.y,
                          lastMoveTimeMs = nowMs,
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
                    }
                  } else if (existing.mode == PointerGestureMode.CORNER_TRIGGER) {
                    existing.currentX = pos.x
                    existing.currentY = pos.y
                    val dist = hypot(pos.x - existing.anchorX, pos.y - existing.anchorY)
                    if (dist >= dragThresholdPx * 1.5f) {
                      // Dragging out of a corner smoothly hands off into normal sky dragging
                      existing.mode = PointerGestureMode.DRAGGING
                      existing.cornerTrigger = null
                      existing.lastEmitTimeMs = nowMs
                    }
                  } else if (existing.mode != PointerGestureMode.AIRCRAFT_CHORD) {
                    // Track smoothed 2D pointer velocity for 360-degree rocket flicks in any orientation
                    val moveDtMs = (nowMs - existing.lastMoveTimeMs).coerceAtLeast(4L)
                    val moveDtSec = moveDtMs / 1000f
                    val instVx = (pos.x - existing.prevX) / moveDtSec
                    val instVy = (pos.y - existing.prevY) / moveDtSec
                    existing.vx = existing.vx * 0.35f + instVx * 0.65f
                    existing.vy = existing.vy * 0.35f + instVy * 0.65f
                    val instSpeed = hypot(existing.vx, existing.vy)
                    if (instSpeed >= existing.peakSpeed || nowMs - existing.peakSpeedTimeMs > 120L) {
                      existing.peakVx = existing.vx
                      existing.peakVy = existing.vy
                      existing.peakSpeed = instSpeed
                      existing.peakSpeedTimeMs = nowMs
                    }
                    existing.prevX = pos.x
                    existing.prevY = pos.y
                    existing.lastMoveTimeMs = nowMs
                    existing.currentX = pos.x
                    existing.currentY = pos.y

                    val dx = pos.x - existing.anchorX
                    val dy = pos.y - existing.anchorY
                    val dist = hypot(dx, dy)
                    if (existing.mode == PointerGestureMode.PENDING && dist >= dragThresholdPx) {
                      existing.mode = PointerGestureMode.DRAGGING
                      if (modeHolder.mode == PresentationMode.PIXEL_ALCHEMY) {
                        alchemyEngine.beginWandStroke()
                      }
                      val flickCandidate =
                        nowMs - existing.downTimeMs < FLICK_MAX_DURATION_MS &&
                          maxOf(instSpeed, existing.peakSpeed) >= flickMinVelocityPx * 0.50f
                      if (existing.deferredBurstPending && !flickCandidate) {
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
                      if (modeHolder.mode == PresentationMode.PIXEL_ALCHEMY) {
                        alchemyEngine.beginWandStroke()
                      }
                      existing.anchorX = pos.x
                      existing.anchorY = pos.y
                      existing.lastEmitTimeMs = nowMs
                    } else if (
                      existing.mode == PointerGestureMode.FINALE_HOLD &&
                        dist >= holdBreakoutDragPx * 1.6f
                    ) {
                      existing.mode = PointerGestureMode.DRAGGING
                      if (modeHolder.mode == PresentationMode.PIXEL_ALCHEMY) {
                        alchemyEngine.beginWandStroke()
                      }
                      existing.anchorX = pos.x
                      existing.anchorY = pos.y
                      existing.lastEmitTimeMs = nowMs
                    }

                    // Wand-style live elemental pixel stream while dragging in Pixel Alchemy mode
                    if (
                      existing.mode == PointerGestureMode.DRAGGING &&
                        modeHolder.mode == PresentationMode.PIXEL_ALCHEMY
                    ) {
                      alchemyEngine.injectWandStream(
                        screenX = pos.x,
                        screenY = pos.y,
                        vxPx = existing.vx,
                        vyPx = existing.vy,
                        canvasWidth = width,
                        canvasHeight = height,
                      )
                    }
                  }
                } else {
                  val removed = activePointers.remove(id)
                  if (removed != null && removed.mode == PointerGestureMode.CORNER_TRIGGER) {
                    val elapsedMs = nowMs - removed.downTimeMs
                    val corner = removed.cornerTrigger
                    if (corner != null && elapsedMs <= CORNER_TAP_MAX_MS) {
                      handleCornerEvent(corner, nowMs)
                    }
                  } else if (
                    removed != null &&
                      removed.mode != PointerGestureMode.AIRCRAFT_CHORD &&
                      removed.mode != PointerGestureMode.FINALE_HOLD
                  ) {
                    val elapsedMs = nowMs - removed.downTimeMs
                    val dx = pos.x - removed.anchorX
                    val dy = pos.y - removed.anchorY
                    val dist = hypot(dx, dy)
                    val currentSpeed = hypot(removed.vx, removed.vy)
                    val usePeak =
                      nowMs - removed.peakSpeedTimeMs <= 120L && removed.peakSpeed >= currentSpeed
                    val effVx = if (usePeak) removed.peakVx else removed.vx
                    val effVy = if (usePeak) removed.peakVy else removed.vy
                    val effSpeed = hypot(effVx, effVy)
                    val isOmnidirectionalFlick =
                      elapsedMs <= FLICK_MAX_DURATION_MS &&
                        dist >= flickMinDistancePx &&
                        effSpeed >= flickMinVelocityPx

                    if (isOmnidirectionalFlick) {
                      // Blend release velocity with swipe displacement for true 360-degree aim
                      val dirX = (effVx / effSpeed) * 0.72f + (dx / dist) * 0.28f
                      val dirY = (effVy / effSpeed) * 0.72f + (dy / dist) * 0.28f
                      val norm = hypot(dirX, dirY).coerceAtLeast(0.001f)
                      engine.launchMortar(
                        startX = pos.x,
                        startY = pos.y,
                        flickVx = (dirX / norm) * effSpeed,
                        flickVy = (dirY / norm) * effSpeed,
                        density = density,
                        canvasWidth = width,
                        canvasHeight = height,
                      )
                      frameTick = nowMs
                    } else if (removed.deferredBurstPending) {
                      // Bottom-zone quick tap lifted before 55ms chord grace: fire its burst now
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
                }
                change.consume()
              }

              // Check for a clean 3-finger tap within the bottom zone to launch American aircraft!
              if (newBottomPointerAdded) {
                val eligible =
                  activePointers.values.filter {
                    it.inBottomZone &&
                      it.mode != PointerGestureMode.AIRCRAFT_CHORD &&
                      (it.mode != PointerGestureMode.CORNER_TRIGGER ||
                        it.cornerTrigger == ScreenCorner.BOTTOM_RIGHT) &&
                      (nowMs - it.downTimeMs <= THREE_FINGER_WINDOW_MS)
                  }
                if (eligible.size >= 3) {
                  for (i in 0 until 3) {
                    eligible[i].mode = PointerGestureMode.AIRCRAFT_CHORD
                    eligible[i].cornerTrigger = null
                    eligible[i].deferredBurstPending = false
                  }
                  finaleConductor.reset()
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

      val modeElapsedSec =
        if (modeSwitchTimeMs >= 0L) {
          (SystemClock.uptimeMillis() - modeSwitchTimeMs) / 1000f
        } else {
          -1f
        }

      if (presentationMode == PresentationMode.RETRO_8BIT) {
        RetroPixelRenderer.drawScene(
          scope = this,
          engine = engine,
          aircraftEngine = aircraftEngine,
          density = density,
          frameCounter = frameCounterHolder.value,
        )
        if (modeElapsedSec in 0f..MODE_TRANSITION_DURATION_SEC) {
          RetroPixelRenderer.drawModeSwitchTransition(
            scope = this,
            mode = PresentationMode.RETRO_8BIT,
            elapsedSec = modeElapsedSec,
            density = density,
            canvasWidth = size.width,
          )
        }
        return@Canvas
      }

      if (presentationMode == PresentationMode.RETRO_16BIT) {
        Retro16BitRenderer.drawScene(
          scope = this,
          engine = engine,
          aircraftEngine = aircraftEngine,
          density = density,
          frameCounter = frameCounterHolder.value,
        )
        if (modeElapsedSec in 0f..MODE_TRANSITION_DURATION_SEC) {
          Retro16BitRenderer.drawModeSwitchTransition(
            scope = this,
            elapsedSec = modeElapsedSec,
            density = density,
            canvasWidth = size.width,
          )
        }
        return@Canvas
      }

      if (presentationMode == PresentationMode.PIXEL_ALCHEMY) {
        alchemyRenderer.drawScene(
          scope = this,
          engine = engine,
          aircraftEngine = aircraftEngine,
          alchemyEngine = alchemyEngine,
          density = density,
          frameCounter = frameCounterHolder.value,
        )
        if (modeElapsedSec in 0f..MODE_TRANSITION_DURATION_SEC) {
          alchemyRenderer.drawModeSwitchTransition(
            scope = this,
            elapsedSec = modeElapsedSec,
            density = density,
            canvasWidth = size.width,
          )
        }
        return@Canvas
      }

      // Luminous OLED mode: zero-allocation native Skia renderer (zero BlendMode.Plus stalls)
      oledRenderer.drawScene(
        scope = this,
        engine = engine,
        aircraftEngine = aircraftEngine,
        density = density,
      )

      if (modeElapsedSec in 0f..MODE_TRANSITION_DURATION_SEC) {
        RetroPixelRenderer.drawModeSwitchTransition(
          scope = this,
          mode = PresentationMode.LUMINOUS_OLED,
          elapsedSec = modeElapsedSec,
          density = density,
          canvasWidth = size.width,
        )
      }
    }

    // Fleeting top-right whisper when returning to Luminous OLED (zero persistent chrome)
    if (oledBadgeAlpha.value > 0.01f) {
      Text(
        text = stringResource(R.string.mode_label_luminous_oled),
        style = MaterialTheme.typography.labelLarge,
        color = IncandescentWhite,
        modifier =
          Modifier.align(Alignment.TopEnd)
            .padding(top = 18.dp, end = 20.dp)
            .graphicsLayer { alpha = oledBadgeAlpha.value }
            .testTag("mode_switch_badge"),
      )
    }

    // Zero-chrome controls overlay shown each time the app loads (fades on first touch or ~4.8s)
    if (showControlsOverlay) {
      Column(
        modifier =
          Modifier.align(Alignment.Center)
            .padding(horizontal = 32.dp)
            .graphicsLayer { alpha = overlayAlpha.value }
            .testTag("controls_overlay"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = stringResource(R.string.hint_tap_drag_hold),
          style = MaterialTheme.typography.titleMedium,
          color = ChampagneGold.copy(alpha = 0.78f),
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = stringResource(R.string.hint_flick_mortar),
          style = MaterialTheme.typography.bodyMedium,
          color = IncandescentWhite.copy(alpha = 0.54f),
          textAlign = TextAlign.Center,
        )
        Text(
          text = stringResource(R.string.hint_two_finger_finale),
          style = MaterialTheme.typography.bodyMedium,
          color = IncandescentWhite.copy(alpha = 0.54f),
          textAlign = TextAlign.Center,
        )
        Text(
          text = stringResource(R.string.hint_three_finger_planes),
          style = MaterialTheme.typography.bodyMedium,
          color = IncandescentWhite.copy(alpha = 0.44f),
          textAlign = TextAlign.Center,
        )
        Text(
          text = stringResource(R.string.hint_corner_mode),
          style = MaterialTheme.typography.bodyMedium,
          color = ChampagneGold.copy(alpha = 0.50f),
          textAlign = TextAlign.Center,
        )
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
