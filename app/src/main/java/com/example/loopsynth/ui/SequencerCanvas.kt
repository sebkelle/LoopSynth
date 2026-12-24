package com.example.loopsynth.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.loopsynth.LoopUiState
import com.example.loopsynth.LoopViewModel
import com.example.loopsynth.PlaybackDisplay
import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Track
import com.example.loopsynth.music.TrackKind
import com.example.loopsynth.music.Tuning
import com.example.loopsynth.ui.theme.Palette
import com.example.loopsynth.ui.theme.color
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Spielfeld: waagerecht die Zeit, senkrecht die Tonhöhe. */
@Composable
internal fun SequencerCanvas(
    uiState: LoopUiState,
    display: PlaybackDisplay,
    viewModel: LoopViewModel,
    modifier: Modifier = Modifier
) {
    val song = uiState.song
    val notes = remember(song.notes, uiState.viewBar) { uiState.visibleNotes }
    val silent = Track.entries.filterNot(uiState::isAudible).toSet()
    var touchedNote by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(uiState.isPlaying) {
        // Nach dem Anhalten kurz weiterlaufen, bis alles Gepufferte verklungen ist
        val end = if (uiState.isPlaying) Long.MAX_VALUE else System.nanoTime() + 600_000_000
        while (System.nanoTime() < end) withFrameNanos(display::update)
    }

    Box(
        modifier
            .background(Palette.Background)
            .kickGlow(song.notes, display)
            .noteGestures(notes, uiState.selected, viewModel) { touchedNote = it }
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer()) { drawGrid(showMarkers = !uiState.selected.isTonal) }
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            // Gewählte Spur zuletzt zeichnen, damit sie oben liegt
            for (track in Track.entries.sortedBy { it == uiState.selected }) {
                val trackNotes = notes.filter { it.track == track }.sortedBy { it.step }
                drawTrack(track, trackNotes, isSelected = track == uiState.selected, isSilent = track in silent, touchedNote)
            }
        }
        if (uiState.selected.isTonal) {
            val transpose = uiState.selected.octave * 12 + uiState.selectedSound.pitch.roundToInt()
            NoteLabels(remember(song.scale, song.root, transpose) { Tuning.noteLabels(song.scale, song.root, transpose) })
        }
        Canvas(Modifier.fillMaxSize()) {
            display.frameTime // Jedes Bild neu zeichnen, solange etwas klingt
            for (note in notes) {
                val millis = display.millisSinceHit(note.id) ?: continue
                if (note.track !in silent) drawHit(note, millis / PlaybackDisplay.HIT_MILLIS.toFloat())
            }
            if (display.bar == uiState.viewBar) drawPlayhead(display.position)
        }
        if (song.bars > 1) {
            BarSelector(
                bars = song.bars,
                viewBar = uiState.viewBar,
                playBar = if (uiState.isPlaying) display.bar else null,
                onSelect = viewModel::setViewBar,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}

private val Track.isTonal: Boolean get() = kind == TrackKind.TONAL

/** Sanfter Lichtschein im Hintergrund bei jeder Kick. */
private fun Modifier.kickGlow(notes: List<Note>, display: PlaybackDisplay): Modifier = drawWithCache {
    val kicks = notes.filter { it.track == Track.KICK }
    val glow = Brush.radialGradient(
        listOf(Track.KICK.color, Color.Transparent),
        center = Offset(size.width / 2, size.height / 2),
        radius = size.maxDimension * 0.75f
    )
    onDrawBehind {
        display.frameTime
        val millis = kicks.mapNotNull { display.millisSinceHit(it.id) }.minOrNull() ?: return@onDrawBehind
        if (millis < KICK_GLOW_MILLIS) drawRect(glow, alpha = (1f - millis / KICK_GLOW_MILLIS) * 0.12f)
    }
}

/** Notennamen der Tonlinien, von oben nach unten. */
@Composable
private fun NoteLabels(labels: List<String>) {
    val measurer = rememberTextMeasurer()
    val layouts = remember(labels) {
        labels.map { measurer.measure(it, TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)) }
    }
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        layouts.forEachIndexed { index, layout ->
            val degree = layouts.lastIndex - index
            val topLeft = Offset(4.dp.toPx(), lineY(degree) - layout.size.height / 2f)
            drawRect(
                Palette.Background.copy(alpha = 0.75f),
                topLeft,
                Size(layout.size.width.toFloat(), layout.size.height.toFloat())
            )
            drawText(layout, LineColors[degree], topLeft)
        }
    }
}

/** Takt-Auswahl am rechten Rand des Spielfelds; der gerade gespielte Takt ist gefüllt. */
@Composable
private fun BarSelector(bars: Int, viewBar: Int, playBar: Int?, onSelect: (Int) -> Unit, modifier: Modifier) {
    Column(modifier.width(34.dp)) {
        repeat(bars) { bar ->
            val isSelected = bar == viewBar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TouchSize)
                    .padding(2.dp)
                    .tile(
                        RoundedCornerShape(10.dp),
                        fill = if (bar == playBar) Palette.Accent.copy(alpha = 0.4f) else Palette.Panel,
                        border = if (isSelected) Color.White else Palette.Accent.copy(alpha = 0.4f),
                        borderWidth = if (isSelected) 2.dp else 1.dp
                    )
                    .tappable { onSelect(bar) }
                    .describe("Takt ${bar + 1}", if (isSelected) "ausgewählt" else null),
                contentAlignment = Alignment.Center
            ) { Label("${bar + 1}", size = 13.sp, weight = FontWeight.ExtraBold) }
        }
    }
}

/**
 * Findet den angetippten Ton. Töne der gewählten Spur haben Vorrang und einen größeren Fangbereich,
 * damit sich neue Töne auch dicht neben anderen Spuren setzen lassen. [distance] ist 1 am Rand des Fangbereichs.
 */
internal fun findHitNote(
    notes: List<Note>,
    selected: Track,
    distance: (Note) -> Float
): Note? {
    val (own, others) = notes.partition { it.track == selected }
    return own.minByOrNull(distance)?.takeIf { distance(it) <= 1f }
        ?: others.minByOrNull(distance)?.takeIf { distance(it) <= 1f }
}

/**
 * Freie Fläche: Tippen setzt einen Ton, Wischen malt eine Linie. Auf einem Ton: Ziehen verschiebt ihn
 * (über den oberen oder unteren Rand hinaus löscht), Halten und dann Ziehen ändert seine Länge, Tippen die
 * Lautstärke, Doppeltippen löscht.
 */
@Composable
private fun Modifier.noteGestures(
    notes: List<Note>,
    selected: Track,
    viewModel: LoopViewModel,
    onTouch: (Long?) -> Unit
): Modifier {
    val haptic = LocalHapticFeedback.current
    val currentNotes by rememberUpdatedState(notes)
    val currentSelected by rememberUpdatedState(selected)
    return pointerInput(viewModel) {
        val slop = 8.dp.toPx()
        var lastTapped: Long? = null
        var lastTapTime = 0L

        fun cell(position: Offset): Pair<Int, Int> = stepAt(position.x) to degreeAt(position.y)

        /** Zieht das Ende eines Tons; links vom Ton gilt wieder die typische Länge des Instruments. */
        suspend fun AwaitPointerEventScope.stretchNote(note: Note) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onTouch(note.id)
            var length = note.length
            trackDrag { change ->
                val steps = ((change.position.x - stepX(note.step)) / cellSize().width).roundToInt()
                val target = if (steps < 0) Note.NATURAL_LENGTH else steps.coerceIn(1, Song.STEPS - note.step)
                // Erst ab dem ersten Schritt nach rechts, damit bloßes Halten nichts verändert
                if (target != length && (steps != 0 || length > 0)) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    length = target
                    viewModel.setNoteLength(note.id, target)
                }
                true
            }
        }

        suspend fun AwaitPointerEventScope.dragNote(note: Note, down: PointerInputChange) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onTouch(note.id)
            var isDragging = false
            var cell = note.step to note.degree
            val canStretch = note.track == currentSelected && note.track.kind != TrackKind.DRUM
            val end = trackDrag(holdMillis = if (canStretch) HOLD_MILLIS else null) { change ->
                val moved = change.position - down.position
                // Kleine Fingerbewegungen beim Antippen verschieben den Ton nicht
                if (hypot(moved.x, moved.y) >= slop) isDragging = true
                if (!isDragging) return@trackDrag true
                if (isDeleteZone(change.position.y)) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.removeNote(note.id)
                    return@trackDrag false
                }
                val target = cell(change.position)
                if (target != cell) {
                    cell = target
                    viewModel.moveNote(note.id, target.first, target.second)
                }
                true
            }
            if (end == null) return stretchNote(note)
            if (isDragging || end - down.uptimeMillis >= TAP_MILLIS) return
            if (lastTapped == note.id && end - lastTapTime < DOUBLE_TAP_MILLIS) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.removeNote(note.id)
                lastTapped = null
            } else {
                viewModel.cycleIntensity(note.id)
                lastTapped = note.id
                lastTapTime = end
            }
        }

        suspend fun AwaitPointerEventScope.paintNotes(down: PointerInputChange) {
            if (isDeleteZone(down.position.y)) return
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            var cell = cell(down.position)
            viewModel.paint(cell.first, cell.second)
            trackDrag { change ->
                val target = cell(change.position)
                if (target != cell && !isDeleteZone(change.position.y)) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    for ((step, degree) in line(cell, target)) viewModel.paint(step, degree)
                    cell = target
                }
                true
            }
        }

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            viewModel.beginGesture()
            try {
                val cell = cellSize()
                fun distance(x: Float, note: Note, radius: Float): Float {
                    // Bei Akkorden muss auch die nächste Linie erreichbar bleiben
                    val radiusY = if (note.track.isPolyphonic) minOf(radius, cell.height * 0.8f) else radius
                    return hypot((down.position.x - x) / minOf(radius, cell.width * 0.7f), (down.position.y - lineY(note.degree)) / radiusY)
                }
                val hit = findHitNote(currentNotes, currentSelected) {
                    distance(stepX(it.step), it, (if (it.track == currentSelected) 26.dp else 14.dp).toPx())
                }
                val handle = currentNotes
                    .filter { it.track == currentSelected && it.length > 1 && it.track.kind != TrackKind.DRUM }
                    .firstOrNull { distance(stepX(it.endStep), it, 18.dp.toPx()) <= 1f }
                when {
                    hit != null && (handle == null || hit.track == currentSelected) -> dragNote(hit, down)
                    handle != null -> stretchNote(handle)
                    else -> paintNotes(down)
                }
            } finally {
                onTouch(null)
                viewModel.endGesture()
            }
        }
    }
}

/** Felder auf dem Weg von [from] nach [to], ohne [from]: Auch schnelles Wischen lässt keine Lücken. */
internal fun line(from: Pair<Int, Int>, to: Pair<Int, Int>): List<Pair<Int, Int>> {
    val distance = abs(to.first - from.first)
    if (distance <= 1) return listOf(to)
    return (1..distance).map { i ->
        val part = i / distance.toFloat()
        from.first + (to.first - from.first) * i / distance to
            (from.second + (to.second - from.second) * part).roundToInt()
    }
}

/**
 * Meldet Fingerbewegungen, bis der Finger abhebt oder [onMove] false liefert; Ergebnis ist die Endzeit
 * oder null, wenn der Finger vorher [holdMillis] lang stillhielt.
 */
private suspend fun AwaitPointerEventScope.trackDrag(
    holdMillis: Long? = null,
    onMove: (PointerInputChange) -> Boolean
): Long? {
    var waitsForHold = holdMillis != null
    var origin: Offset? = null
    val deadline = if (holdMillis != null) currentEvent.changes.first().uptimeMillis + holdMillis else 0L
    while (true) {
        val event = if (waitsForHold) {
            val remaining = deadline - (currentEvent.changes.firstOrNull()?.uptimeMillis ?: deadline)
            if (remaining <= 0) return null
            withTimeoutOrNull(remaining) { awaitPointerEvent() } ?: return null
        } else {
            awaitPointerEvent()
        }
        val change = event.changes.firstOrNull { it.pressed } ?: return event.changes.first().uptimeMillis
        change.consume()
        val start = origin ?: change.previousPosition.also { origin = it }
        if ((change.position - start).getDistance() >= 8.dp.toPx()) waitsForHold = false
        if (!onMove(change)) return change.uptimeMillis
    }
}

private const val KICK_GLOW_MILLIS = 250f
private const val TAP_MILLIS = 300L
private const val DOUBLE_TAP_MILLIS = 350L
private const val HOLD_MILLIS = 400L
