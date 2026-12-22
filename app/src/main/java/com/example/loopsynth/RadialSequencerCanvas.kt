package com.example.loopsynth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 11 Kontrastreiche Neon-Farben für die Musikinstrumente (0 bis 10):
 * 0: Koralle #FF5252 (Kick / Sub)
 * 1: Cyan #00E5FF (Snare / Percussion)
 * 2: Gold #FFD740 (Hi-Hat)
 * 3: Violett #B388FF (Warm Bass)
 * 4: Mint #69F0AE (Pluck-Synth)
 * 5: Orange #FF9100 (Marimba)
 * 6: Magenta #FF4081 (Space-Pad)
 * 7: Lime #AEEA00 (Custom 1)
 * 8: Eisblau #84FFFF (Custom 2)
 * 9: Bernstein #FFAB40 (Custom 3)
 * 10: Lavendel #EA80FC (Custom 4)
 */
val InstrumentNeonColors = listOf(
    Color(0xFFFF5252), // 0: Koralle
    Color(0xFF00E5FF), // 1: Cyan
    Color(0xFFFFD740), // 2: Gold
    Color(0xFFB388FF), // 3: Violett
    Color(0xFF69F0AE), // 4: Mint
    Color(0xFFFF9100), // 5: Orange
    Color(0xFFFF4081), // 6: Magenta
    Color(0xFFAEEA00), // 7: Lime
    Color(0xFF84FFFF), // 8: Eisblau
    Color(0xFFFFAB40), // 9: Bernstein
    Color(0xFFEA80FC)  // 10: Lavendel
)

private val CanvasBackgroundColor = Color(0xFF080B12)

/**
 * Die 10 harmonischen Tonstufen von 0.14f (oben = Melodie/Treble) bis 0.86f (unten = Bass)
 */
private val PitchLevels = Tuning.Y_LEVELS

/**
 * Dezente Neon-Farbnuancen für die Ton-Saiten (Tonhöhen-Orientierung):
 * Oben (0..2) = Kühles Cyan/Mint/Eisblau (Melodie)
 * Mitte (3..6) = Warmes Gold/Orange (Midrange)
 * Unten (7..9) = Tiefes Lavendel/Magenta/Koralle (Bass)
 */
private val PitchStringColors = listOf(
    Color(0xFF00E5FF), // 0.14f - High Melodie (Cyan)
    Color(0xFF84FFFF), // 0.22f - High Melodie (Eisblau)
    Color(0xFF69F0AE), // 0.30f - High Melodie (Mint)
    Color(0xFFAEEA00), // 0.38f - Mid High (Lime)
    Color(0xFFFFD740), // 0.46f - Mid (Gold)
    Color(0xFFFFAB40), // 0.54f - Mid (Bernstein)
    Color(0xFFFF9100), // 0.62f - Mid Low (Orange)
    Color(0xFFEA80FC), // 0.70f - Low (Lavendel)
    Color(0xFFFF4081), // 0.78f - Low Bass (Magenta)
    Color(0xFFFF5252)  // 0.86f - Deep Bass (Koralle)
)

/**
 * Innerer Randabstand für das Spielfeld links und rechts.
 */
private val HorizontalPadding = 36.dp

/**
 * Findet den angetippten Ton. Töne des gewählten Instruments haben Vorrang und einen größeren Fangradius,
 * damit sich neue Töne auch dicht neben anderen Spuren setzen lassen.
 */
internal fun findHitNode(
    nodes: List<LoopNode>,
    selectedInstrument: Int,
    selectedRadius: Float,
    otherRadius: Float,
    distance: (LoopNode) -> Float
): LoopNode? {
    val (own, others) = nodes.partition { it.instrumentType == selectedInstrument }
    return own.minByOrNull(distance)?.takeIf { distance(it) <= selectedRadius }
        ?: others.minByOrNull(distance)?.takeIf { distance(it) <= otherRadius }
}

/**
 * Bildschirmfüllendes horizontales Linien- und Knoten-Spielfeld (FlowWaveCanvas).
 *
 * @param nodes Liste aller aktiven [LoopNode]-Knoten.
 * @param playheadX Horizontale Abspielposition [0f..1f].
 * @param isPlaying Wiedergabestatus.
 * @param bpm Tempo in BPM.
 * @param selectedInstrument Aktives Instrument für neu erstellte Punkte.
 * @param pulseTrigger Takt-Impulswert [0f..1f] für visuelle Reaktionen.
 * @param kickPulseTimestamp Zeitstempel (ms) des letzten Kick-Schlags für den Hintergrund-Puls.
 * @param mutedInstruments Menge der stummgeschalteten Instrument-Indizes.
 * @param modifier Modifier für das Canvas.
 * @param onGestureStart Callback einmalig beim Berühren des Bildschirms (für Undo-Snapshot).
 * @param onAddNode Callback beim Hinzufügen eines Knotens.
 * @param onPaintNodeAt Callback beim Zeichnen/Malen von Knoten im Pinsel-Modus.
 * @param onMoveNode Callback beim Verschieben eines Knotens.
 * @param onRemoveNode Callback beim Löschen eines Knotens.
 * @param onTapNode Callback beim einfachen Antippen eines Knotens (Lautstärke).
 * @param onGestureEnd Callback nach Ende jeder Geste (für Undo).
 * @param noteLabels Notennamen der Tonlinien von oben nach unten (leer = nur Punkte).
 * @param showPlayhead Ob der gerade gespielte Takt angezeigt wird.
 */
@Composable
fun FlowWaveCanvas(
    nodes: List<LoopNode>,
    playheadX: Float,
    isPlaying: Boolean,
    bpm: Int = 110,
    selectedInstrument: Int = 0,
    pulseTrigger: Float = 0f,
    kickPulseTimestamp: Long = 0L,
    mutedInstruments: Set<Int> = emptySet(),
    modifier: Modifier = Modifier,
    onGestureStart: () -> Unit = {},
    onAddNode: (x: Float, y: Float, instrumentType: Int, intensity: Float) -> String? = { _, _, _, _ -> null },
    onPaintNodeAt: (x: Float, y: Float) -> Unit = { _, _ -> },
    onMoveNode: (id: String, newX: Float, newY: Float) -> Unit = { _, _, _ -> },
    onRemoveNode: (id: String) -> Unit = {},
    onTapNode: (id: String) -> Unit = {},
    onGestureEnd: () -> Unit = {},
    noteLabels: List<String> = emptyList(),
    showPlayhead: Boolean = true
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val currentNodes by rememberUpdatedState(nodes)
    val currentOnRemoveNode by rememberUpdatedState(onRemoveNode)
    val currentOnGestureStart by rememberUpdatedState(onGestureStart)
    val currentOnPaintNodeAt by rememberUpdatedState(onPaintNodeAt)
    val currentOnMoveNode by rememberUpdatedState(onMoveNode)
    val currentOnTapNode by rememberUpdatedState(onTapNode)
    val currentOnGestureEnd by rememberUpdatedState(onGestureEnd)
    val currentSelectedInstrument by rememberUpdatedState(selectedInstrument)

    val playheadXState by rememberUpdatedState(playheadX)
    val kickPulseTimestampState by rememberUpdatedState(kickPulseTimestamp)
    val mutedInstrumentsState by rememberUpdatedState(mutedInstruments)

    val textMeasurer = rememberTextMeasurer()
    val labelLayouts = remember(noteLabels, textMeasurer, density) {
        noteLabels.map { textMeasurer.measure(it, TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)) }
    }

    var canvasWidth by remember { mutableFloatStateOf(0f) }
    var canvasHeight by remember { mutableFloatStateOf(0f) }

    // Id des aktuell per Touch gegriffenen Knotens
    var activeTouchNodeId by remember { mutableStateOf<String?>(null) }

    // Frame-Ticker für flüssige 60/120 FPS Animationen solange isPlaying == true oder Trigger aktiv sind
    var frameTimeMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isPlaying, nodes) {
        val hasActiveTrigger = nodes.any { node ->
            node.lastTriggeredTime > 0L && (System.currentTimeMillis() - node.lastTriggeredTime) < 320L
        }
        if (isPlaying || hasActiveTrigger) {
            while (isPlaying || currentNodes.any { node -> node.lastTriggeredTime > 0L && (System.currentTimeMillis() - node.lastTriggeredTime) < 320L }) {
                withFrameNanos { nanos ->
                    frameTimeMs = nanos / 1_000_000L
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasBackgroundColor)
            .onSizeChanged { size ->
                canvasWidth = size.width.toFloat()
                canvasHeight = size.height.toFloat()
            }
            .pointerInput(Unit) {
                val selectedRadiusPx = with(density) { 26.dp.toPx() }
                val otherRadiusPx = with(density) { 14.dp.toPx() }
                val dragSlopPx = with(density) { 8.dp.toPx() }
                val horizontalPaddingPx = with(density) { HorizontalPadding.toPx() }
                var lastTapNodeId: String? = null
                var lastTapTimeMs = 0L

                fun toScreenX(normX: Float): Float {
                    val usableWidth = canvasWidth - 2 * horizontalPaddingPx
                    return horizontalPaddingPx + normX * usableWidth
                }

                fun toNormX(screenX: Float): Float {
                    val usableWidth = canvasWidth - 2 * horizontalPaddingPx
                    return if (usableWidth > 0f) ((screenX - horizontalPaddingPx) / usableWidth).coerceIn(0f, 1f) else 0f
                }

                awaitEachGesture {
                    if (canvasWidth <= 0f || canvasHeight <= 0f) return@awaitEachGesture

                    var lockedId: String?
                    var maxDragDistPx = 0f

                    try {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downTimeMs = System.currentTimeMillis()

                        // Callback einmalig beim Berühren des Bildschirms ausführen (für Undo-Snapshot)
                        currentOnGestureStart()

                        val downPos = down.position
                        val px = downPos.x
                        val py = downPos.y

                        val normX = toNormX(px)
                        val rawY = py / canvasHeight

                        val nodesList = currentNodes

                        val hitNode = findHitNode(
                            nodes = nodesList,
                            selectedInstrument = currentSelectedInstrument,
                            selectedRadius = selectedRadiusPx,
                            otherRadius = otherRadiusPx
                        ) { node -> hypot(px - toScreenX(node.x), py - node.y * canvasHeight) }

                        if (hitNode != null) {
                            // 1. EXISTIERENDER PUNKT: Verschieben oder kurz antippen (Lautstärke / Löschen)
                            lockedId = hitNode.id
                            activeTouchNodeId = lockedId
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                            down.consume()

                            var wasRemovedByEdge = false

                            do {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.pressed } ?: break
                                val pos = change.position

                                val dist = hypot(pos.x - px, pos.y - py)
                                if (dist > maxDragDistPx) maxDragDistPx = dist

                                val curX = toNormX(pos.x)
                                val curRawY = pos.y / canvasHeight

                                // Kleine Fingerbewegungen beim Antippen verschieben den Ton nicht
                                if (maxDragDistPx < dragSlopPx) {
                                    change.consume()
                                    continue
                                }

                                // Löschen, wenn an den obersten oder untersten Rand gezogen (y < 0.04f oder y > 0.96f)
                                if (curRawY !in 0.04f..0.96f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnRemoveNode(hitNode.id)
                                    change.consume()
                                    lockedId = null // Bereits gelöscht
                                    wasRemovedByEdge = true
                                    break
                                } else {
                                    val curSnappedY = PitchLevels.minByOrNull { abs(it - curRawY) } ?: curRawY.coerceIn(0.14f, 0.86f)
                                    currentOnMoveNode(hitNode.id, curX, curSnappedY)
                                    change.consume()
                                }
                            } while (event.changes.any { it.pressed })

                            val touchDurationMs = System.currentTimeMillis() - downTimeMs

                            // Doppeltippen (2x < 300ms, ohne Ziehen) auf denselben Punkt löscht ihn;
                            // ein einzelnes Tippen schaltet die Lautstärke weiter.
                            if (!wasRemovedByEdge && lockedId != null && touchDurationMs < 300L && maxDragDistPx < dragSlopPx) {
                                val nowMs = System.currentTimeMillis()
                                if (lastTapNodeId == lockedId && nowMs - lastTapTimeMs < 350L) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnRemoveNode(lockedId)
                                    lastTapNodeId = null
                                } else {
                                    currentOnTapNode(lockedId)
                                    lastTapNodeId = lockedId
                                    lastTapTimeMs = nowMs
                                }
                            }
                        } else {
                            // 2. FREIE FLÄCHE: Tippen oder Wischen (Pinsel-Modus)
                            if (rawY in 0.04f..0.96f) {
                                val snappedY = PitchLevels.minByOrNull { abs(it - rawY) } ?: rawY.coerceIn(0.14f, 0.86f)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                                // Punkt sofort beim Aufsetzen malen
                                currentOnPaintNodeAt(normX, snappedY)

                                var lastPaintNormX = normX
                                var lastPaintY = snappedY
                                val minPaintDistancePx = with(density) { 24.dp.toPx() }

                                down.consume()

                                // Beim Weiterziehen mit dem Finger eine ganze Melodie-/Rhythmuslinie malen
                                do {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.pressed } ?: break
                                    val pos = change.position

                                    val curX = toNormX(pos.x)
                                    val curRawY = pos.y / canvasHeight

                                    if (curRawY in 0.04f..0.96f) {
                                        val curSnappedY = PitchLevels.minByOrNull { abs(it - curRawY) } ?: curRawY.coerceIn(0.14f, 0.86f)

                                        val usableWidth = canvasWidth - 2 * horizontalPaddingPx
                                        val moveDistPx = hypot(
                                            (curX - lastPaintNormX) * usableWidth,
                                            (curSnappedY - lastPaintY) * canvasHeight
                                        )

                                        if (moveDistPx >= minPaintDistancePx) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            currentOnPaintNodeAt(curX, curSnappedY)
                                            lastPaintNormX = curX
                                            lastPaintY = curSnappedY
                                        }
                                        change.consume()
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                    } finally {
                        activeTouchNodeId = null
                        currentOnGestureEnd()
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (frameTimeMs < 0) return@Canvas

            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val horizontalPaddingPx = HorizontalPadding.toPx()

            fun toScreenX(normX: Float): Float {
                val usableWidth = w - 2 * horizontalPaddingPx
                return horizontalPaddingPx + normX * usableWidth
            }

            val now = System.currentTimeMillis()

            // 0. Kick-Hintergrundpuls (Sanfter, radialer Lichtschein aus der Bildschirmmitte)
            val currentKickTs = kickPulseTimestampState
            if (currentKickTs > 0L) {
                val elapsedKickMs = (now - currentKickTs).coerceAtLeast(0L)
                val kickDurationMs = 250L
                if (elapsedKickMs < kickDurationMs) {
                    val kickProgress = elapsedKickMs / kickDurationMs.toFloat()
                    val kickAlpha = (1f - kickProgress) * 0.12f
                    if (kickAlpha > 0f) {
                        val maxRadius = maxOf(w, h) * 0.75f
                        val kickGlowBrush = Brush.radialGradient(
                            colors = listOf(
                                InstrumentNeonColors[0].copy(alpha = kickAlpha),
                                Color.Transparent
                            ),
                            center = Offset(w / 2f, h / 2f),
                            radius = maxRadius
                        )
                        drawRect(
                            brush = kickGlowBrush,
                            size = Size(w, h)
                        )
                    }
                }
            }

            // 1. Vertikale Tonhöhen-Orientierung: Dezent abgestufter Hintergrund-Verlauf
            val pitchBgGradient = Brush.verticalGradient(
                colors = listOf(
                    Color(0x1F00E5FF), // Oben (Melodie): Kühles Neon-Cyan
                    Color(0x08131A2B), // Mitte: Dunkler Übergang
                    Color(0x1FFF5252)  // Unten (Bass): Warmes Neon-Koralle
                ),
                startY = 0f,
                endY = h
            )
            drawRect(brush = pitchBgGradient, size = Size(w, h))

            // A. Hintergrund-Gitter (Subtile Hilfslinien)
            val gridColor = Color(0xFF34435F)
            val subGridColor = Color(0xFF182033)

            // Vertikale Takt-Linien (16th Grid)
            for (i in 0..16) {
                val gx = toScreenX(i / 16f)
                val strokeW = if (i % 4 == 0) 1.5.dp.toPx() else 0.75.dp.toPx()
                val lineCol = if (i % 4 == 0) gridColor else subGridColor
                drawLine(
                    color = lineCol,
                    start = Offset(gx, 0f),
                    end = Offset(gx, h),
                    strokeWidth = strokeW
                )
            }

            // Horizontale Tonhöhen-Saiten (10 Tonstufen von 0.14f bis 0.86f, dezent neon-farbig abgestuft)
            PitchLevels.forEachIndexed { index, pY ->
                val stringY = pY * h
                val baseColor = PitchStringColors.getOrElse(index) { Color.White }

                // Saite selbst (dünne leuchtende Hilfslinie)
                drawLine(
                    color = baseColor.copy(alpha = 0.22f),
                    start = Offset(horizontalPaddingPx * 0.5f, stringY),
                    end = Offset(w - horizontalPaddingPx * 0.5f, stringY),
                    strokeWidth = 1.25.dp.toPx()
                )

                // Subtiler Tonhöhen-Indikatorpunkt links
                if (labelLayouts.isNotEmpty()) return@forEachIndexed
                val markerRadius = if (index == 0 || index == 9) 4.dp.toPx() else 2.5.dp.toPx()
                val markerAlpha = if (index == 0 || index == 9) 0.8f else 0.45f
                drawCircle(
                    color = baseColor.copy(alpha = markerAlpha),
                    radius = markerRadius,
                    center = Offset(horizontalPaddingPx * 0.4f, stringY)
                )
            }

            // B. Lösch-Indikatorzonen oben und unten (Hazard Glow)
            val topHazardBrush = Brush.verticalGradient(
                colors = listOf(Color(0x33FF5252), Color.Transparent),
                startY = 0f,
                endY = 0.05f * h
            )
            drawRect(brush = topHazardBrush, size = Size(w, 0.05f * h))

            val bottomHazardBrush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color(0x33FF5252)),
                startY = 0.95f * h,
                endY = h
            )
            drawRect(
                brush = bottomHazardBrush,
                topLeft = Offset(0f, 0.95f * h),
                size = Size(w, 0.05f * h)
            )

            // C. Kometen-Playhead Schweif (Horizontaler Farbverlauf nach links über ca. 48.dp)
            val playheadPx = toScreenX(playheadXState)
            val trailWidthPx = 48.dp.toPx()
            val trailStartX = (playheadPx - trailWidthPx).coerceAtLeast(0f)

            if (showPlayhead && playheadPx > trailStartX) {
                val cometTrailBrush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0x0000E5FF),
                        Color(0x1000E5FF),
                        Color(0x3500E5FF),
                        Color(0x8000E5FF)
                    ),
                    startX = trailStartX,
                    endX = playheadPx
                )
                drawRect(
                    brush = cometTrailBrush,
                    topLeft = Offset(trailStartX, 0f),
                    size = Size(playheadPx - trailStartX, h)
                )
            }

            // D. Linien mit Punkten (Bezier-Kurven & Punkt-Animationen)
            val currentMuted = mutedInstrumentsState

            // Gewählte Spur zuletzt zeichnen, damit sie oben liegt
            for (instIndex in InstrumentNeonColors.indices.sortedBy { it == selectedInstrument }) {
                val instColor = InstrumentNeonColors[instIndex]
                val isMuted = currentMuted.contains(instIndex)
                val focus = if (instIndex == selectedInstrument) 1f else 0.45f
                val instrumentNodes = currentNodes.filter { it.instrumentType == instIndex }
                val sorted = instrumentNodes.sortedBy { it.x }

                if (sorted.isEmpty()) continue

                val points = sorted.map { node ->
                    Offset(toScreenX(node.x), node.y * h)
                }

                // Generiere weiche, geschwungene Bezier-Linie von links (x=0) bis rechts (x=w)
                val path = Path()
                val firstPt = points.first()
                val lastPt = points.last()

                val leftPt = Offset(0f, firstPt.y)
                val rightPt = Offset(w, lastPt.y)

                val allPoints = mutableListOf<Offset>().apply {
                    add(leftPt)
                    addAll(points)
                    add(rightPt)
                }

                path.moveTo(allPoints[0].x, allPoints[0].y)

                for (i in 0 until allPoints.size - 1) {
                    val p0 = if (i > 0) allPoints[i - 1] else allPoints[i]
                    val p1 = allPoints[i]
                    val p2 = allPoints[i + 1]
                    val p3 = if (i + 2 < allPoints.size) allPoints[i + 2] else p2

                    val c1x = p1.x + (p2.x - p0.x) / 6f
                    val c1y = p1.y + (p2.y - p0.y) / 6f
                    val c2x = p2.x - (p3.x - p1.x) / 6f
                    val c2y = p2.y - (p3.y - p1.y) / 6f

                    path.cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
                }

                val lineAlphaMult = if (isMuted) 0.25f else focus
                val strokeEffect = if (isMuted) PathEffect.dashPathEffect(floatArrayOf(14f, 14f)) else null

                // 1. Äußerer weicher Schein (dauerhaft schlank: width = 8.dp, alpha = 0.25f)
                drawPath(
                    path = path,
                    color = instColor.copy(alpha = 0.25f * lineAlphaMult),
                    style = Stroke(
                        width = 8.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = strokeEffect
                    )
                )

                // 2. Mittlerer Kern-Strich (dauerhaft schlank: width = 3.dp)
                drawPath(
                    path = path,
                    color = instColor.copy(alpha = 0.9f * lineAlphaMult),
                    style = Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = strokeEffect
                    )
                )

                // E. Leuchtende Knoten-Punkte & Schockwellen-Animationen zeichnen
                sorted.forEachIndexed { idx, node ->
                    val pt = points[idx]
                    val isTouched = (node.id == activeTouchNodeId)

                    val isTriggered = node.lastTriggeredTime > 0L && (now - node.lastTriggeredTime) < 320L
                    val progress = if (isTriggered) {
                        ((now - node.lastTriggeredTime) / 320f).coerceIn(0f, 1f)
                    } else {
                        1f
                    }

                    // 1. Schockwellen-Ring bei Auslösung (progress < 1f)
                    if (progress < 1f && !isMuted) {
                        val shockwaveRadius = (10.dp + 24.dp * progress).toPx()
                        val shockwaveAlpha = (1f - progress) * 0.85f

                        drawCircle(
                            color = instColor.copy(alpha = shockwaveAlpha),
                            radius = shockwaveRadius,
                            center = pt,
                            style = Stroke(width = 2.dp.toPx())
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = shockwaveAlpha * 0.5f),
                            radius = shockwaveRadius,
                            center = pt,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }

                    // Skalierung des Punktes: kurz auf 1f + (1f - progress) * 0.6f und kehrt dann exakt auf normal zurück
                    val scale = if (progress < 1f) 1f + (1f - progress) * 0.6f else 1f

                    // Glow-Radius und Core-Radius mit Skalierung
                    // Lautere Töne sind größer (0.8 = Normalgröße)
                    val loudness = 0.3f + 0.875f * node.intensity
                    val auraBaseRadius = (if (isTouched) 24.dp else 14.dp).toPx() * scale * loudness
                    val coreRadius = (if (isTouched) 8.dp else 6.dp).toPx() * scale * loudness
                    val innerWhiteRadius = 2.8.dp.toPx() * scale

                    // Weicher farbiger Schein (Glow nur zeichnen, wenn NICHT stummgeschaltet)
                    if (!isMuted) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    instColor.copy(alpha = if (isTouched || progress < 1f) 0.85f else 0.5f * focus),
                                    instColor.copy(alpha = 0.2f * focus),
                                    Color.Transparent
                                ),
                                center = pt,
                                radius = auraBaseRadius
                            ),
                            radius = auraBaseRadius,
                            center = pt
                        )
                    }

                    // Farblicher Knoten-Kern
                    drawCircle(
                        color = instColor.copy(alpha = if (isMuted) 0.5f else maxOf(focus, 0.75f)),
                        radius = coreRadius,
                        center = pt
                    )

                    // Helligkeits-Zentrum (Weißer Punkt)
                    drawCircle(
                        color = Color.White.copy(alpha = if (isMuted) 0.6f else maxOf(focus, 0.75f)),
                        radius = innerWhiteRadius,
                        center = pt
                    )

                    // Falls vom Finger gegriffen: Eingerasteten Punkt mit weißem Doppelring hervorheben
                    if (isTouched) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.95f),
                            radius = 16.dp.toPx(),
                            style = Stroke(width = 2.dp.toPx())
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.35f),
                            radius = 21.dp.toPx(),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
            }

            // Notennamen über den Linien, damit sie lesbar bleiben
            labelLayouts.forEachIndexed { index, layout ->
                val topLeft = Offset(4.dp.toPx(), PitchLevels[index] * h - layout.size.height / 2f)
                drawRect(
                    color = CanvasBackgroundColor.copy(alpha = 0.75f),
                    topLeft = topLeft,
                    size = Size(layout.size.width.toFloat(), layout.size.height.toFloat())
                )
                drawText(layout, color = PitchStringColors[index], topLeft = topLeft)
            }

            if (!showPlayhead) return@Canvas

            // F. Vertikale Playhead-Wiedergabelinie (Kometen-Kopf)
            val playheadGlowBrush = Brush.verticalGradient(
                colors = listOf(
                    Color(0x0000E5FF),
                    Color(0xEE00E5FF),
                    Color(0xFFFFFFFF),
                    Color(0xEE00E5FF),
                    Color(0x0000E5FF)
                ),
                startY = 0f,
                endY = h
            )

            // Outer Glow der Playhead-Linie
            drawLine(
                color = Color(0x3300E5FF),
                start = Offset(playheadPx, 0f),
                end = Offset(playheadPx, h),
                strokeWidth = 6.dp.toPx()
            )

            // Helle Hauptlinie
            drawLine(
                brush = playheadGlowBrush,
                start = Offset(playheadPx, 0f),
                end = Offset(playheadPx, h),
                strokeWidth = 2.dp.toPx()
            )
        }
    }
}

/**
 * Abwärtskompatibles `RadialSequencerCanvas`, das Anfragen an [FlowWaveCanvas] weiterleitet.
 */
@Composable
fun RadialSequencerCanvas(
    orbs: List<LoopNode> = emptyList(),
    playheadAngle: Float = 0f,
    isPlaying: Boolean = false,
    bpm: Int = 110,
    selectedInstrument: Int = 0,
    pulseTrigger: Float = 0f,
    kickPulseTimestamp: Long = 0L,
    mutedInstruments: Set<Int> = emptySet(),
    modifier: Modifier = Modifier,
    onGestureStart: () -> Unit = {},
    onAddOrb: (angle: Float, radius: Float, size: Float, inst: Int) -> Any? = { _, _, _, _ -> },
    onPaintOrb: ((angle: Float, radius: Float) -> Unit)? = null,
    onMoveOrb: (id: String, angle: Float, radius: Float) -> Unit = { _, _, _ -> },
    onTapOrb: (id: String) -> Unit = {},
    onGestureEnd: () -> Unit = {},
    onDeleteOrb: (id: String) -> Unit = {},
    onUpdateOrbArc: (id: String, angle: Float, radius: Float, sweep: Float) -> Unit = { _, _, _, _ -> },
    noteLabels: List<String> = emptyList(),
    showPlayhead: Boolean = true
) {
    val normPlayheadX = (playheadAngle / 360f) % 1.0f

    val onAddOrbState by rememberUpdatedState(onAddOrb)
    val onPaintOrbState by rememberUpdatedState(onPaintOrb)
    val selectedInstrumentState by rememberUpdatedState(selectedInstrument)

    FlowWaveCanvas(
        nodes = orbs,
        playheadX = normPlayheadX,
        isPlaying = isPlaying,
        bpm = bpm,
        selectedInstrument = selectedInstrument,
        pulseTrigger = pulseTrigger,
        kickPulseTimestamp = kickPulseTimestamp,
        mutedInstruments = mutedInstruments,
        modifier = modifier,
        onGestureStart = onGestureStart,
        onAddNode = { x, y, inst, intensity ->
            val res = onAddOrbState(x * 360f, y, intensity, inst)
            when (res) {
                is String -> res
                is LoopNode -> res.id
                else -> null
            }
        },
        onPaintNodeAt = { x, y ->
            val customPainter = onPaintOrbState
            if (customPainter != null) {
                customPainter(x * 360f, y)
            } else {
                onAddOrbState(x * 360f, y, 0.8f, selectedInstrumentState)
            }
        },
        onMoveNode = { id, newX, newY ->
            onMoveOrb(id, newX * 360f, newY)
        },
        onRemoveNode = { id ->
            onDeleteOrb(id)
        },
        onTapNode = onTapOrb,
        onGestureEnd = onGestureEnd,
        noteLabels = noteLabels,
        showPlayhead = showPlayhead
    )
}

@Preview(showBackground = true, widthDp = 800, heightDp = 400)
@Composable
fun FlowWaveCanvasPreview() {
    val sampleNodes = listOf(
        LoopNode(x = 0.10f, y = 0.86f, instrumentType = 0), // Kick (Koralle)
        LoopNode(x = 0.35f, y = 0.78f, instrumentType = 1), // Snare (Cyan)
        LoopNode(x = 0.20f, y = 0.14f, instrumentType = 2), // Hi-Hat (Gold)
        LoopNode(x = 0.50f, y = 0.70f, instrumentType = 3), // Bass (Violett)
        LoopNode(x = 0.65f, y = 0.38f, instrumentType = 4), // Synth (Mint)
        LoopNode(x = 0.80f, y = 0.46f, instrumentType = 5), // Marimba (Orange)
        LoopNode(x = 0.90f, y = 0.30f, instrumentType = 6)  // Pad (Magenta)
    )

    FlowWaveCanvas(
        nodes = sampleNodes,
        playheadX = 0.45f,
        isPlaying = true
    )
}
