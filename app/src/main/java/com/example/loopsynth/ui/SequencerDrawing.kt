package com.example.loopsynth.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Track
import com.example.loopsynth.ui.theme.Palette
import com.example.loopsynth.ui.theme.color
import kotlin.math.roundToInt

// Raster des Spielfelds: Spalten für Schritte, Zeilen für Tonlinien
private val SidePadding = 36.dp
private const val LOWEST_LINE = 0.86f
private const val LINE_DISTANCE = 0.08f
private const val DELETE_ZONE = 0.04f

/** Farben der Tonlinien von tief (warm) nach hoch (kühl). */
internal val LineColors = listOf(
    0xFFFF5252, 0xFFFF4081, 0xFFEA80FC, 0xFFFF9100, 0xFFFFAB40,
    0xFFFFD740, 0xFFAEEA00, 0xFF69F0AE, 0xFF84FFFF, 0xFF00E5FF
).map { Color(it) }

private fun Density.gridX(position: Float, width: Float): Float =
    SidePadding.toPx() + position * (width - 2 * SidePadding.toPx())

/** Breite eines Schritts und Abstand der Tonlinien. */
internal fun PointerInputScope.cellSize(): Size =
    Size((size.width - 2 * SidePadding.toPx()) / Song.STEPS, LINE_DISTANCE * size.height)

private fun gridY(degree: Int, height: Float): Float = (LOWEST_LINE - LINE_DISTANCE * degree) * height

internal fun DrawScope.lineY(degree: Int): Float = gridY(degree, size.height)
private fun DrawScope.center(note: Note) = Offset(gridX(note.step / 16f, size.width), lineY(note.degree))

internal fun PointerInputScope.stepX(step: Int): Float = gridX(step / 16f, size.width.toFloat())
internal fun PointerInputScope.lineY(degree: Int): Float = gridY(degree, size.height.toFloat())

internal fun PointerInputScope.stepAt(x: Float): Int {
    val padding = SidePadding.toPx()
    return ((x - padding) / (size.width - 2 * padding) * Song.STEPS).roundToInt().coerceIn(0, Song.STEPS - 1)
}

internal fun PointerInputScope.degreeAt(y: Float): Int =
    ((LOWEST_LINE - y / size.height) / LINE_DISTANCE).roundToInt().coerceIn(0, Song.DEGREES - 1)

internal fun PointerInputScope.isDeleteZone(y: Float): Boolean = y / size.height !in DELETE_ZONE..1 - DELETE_ZONE

/** Hintergrund, Taktraster, Tonlinien und die roten Löschzonen. */
internal fun DrawScope.drawGrid(showMarkers: Boolean) {
    drawRect(Brush.verticalGradient(listOf(Color(0x1F00E5FF), Color(0x08131A2B), Color(0x1FFF5252))))
    for (step in 0..Song.STEPS) {
        val x = gridX(step / 16f, size.width)
        val isBeat = step % 4 == 0
        drawLine(
            color = if (isBeat) Color(0xFF34435F) else Color(0xFF182033),
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = (if (isBeat) 1.5.dp else 0.75.dp).toPx()
        )
    }
    val padding = SidePadding.toPx()
    LineColors.forEachIndexed { degree, color ->
        val y = lineY(degree)
        drawLine(color.copy(alpha = 0.22f), Offset(padding / 2, y), Offset(size.width - padding / 2, y), 1.25.dp.toPx())
        if (showMarkers) {
            val isEdge = degree == 0 || degree == LineColors.lastIndex
            drawCircle(
                color.copy(alpha = if (isEdge) 0.8f else 0.45f),
                (if (isEdge) 4.dp else 2.5.dp).toPx(),
                Offset(padding * 0.4f, y)
            )
        }
    }
    val zone = Size(size.width, size.height * 0.05f)
    val hazard = Palette.Danger.copy(alpha = 0.2f)
    drawRect(Brush.verticalGradient(listOf(hazard, Color.Transparent), endY = zone.height), size = zone)
    drawRect(
        Brush.verticalGradient(listOf(Color.Transparent, hazard), size.height - zone.height, size.height),
        Offset(0f, size.height - zone.height),
        zone
    )
}

/** Geschwungene Linie einer Spur mit ihren Tönen. */
internal fun DrawScope.drawTrack(track: Track, notes: List<Note>, isSelected: Boolean, isSilent: Boolean, touched: Long?) {
    if (notes.isEmpty()) return
    val focus = if (isSelected) 1f else 0.45f
    val lineAlpha = if (isSilent) 0.25f else focus
    val dashes = if (isSilent) PathEffect.dashPathEffect(floatArrayOf(14f, 14f)) else null
    // Bei Akkorden läuft die Linie durch den obersten Ton
    val melody = notes.groupBy { it.step }.values.map { chord -> chord.maxBy { it.degree } }
    val path = curve(melody.map { center(it) })
    drawPath(path, track.color.copy(alpha = 0.25f * lineAlpha), style = Stroke(8.dp.toPx(), cap = StrokeCap.Round, pathEffect = dashes))
    drawPath(path, track.color.copy(alpha = 0.9f * lineAlpha), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, pathEffect = dashes))
    if (isSelected && !isSilent) notes.forEach { drawLength(it) }
    for (note in notes) {
        val isTouched = note.id == touched
        drawNote(note, scale = 1f, isTouched, isSilent, focus)
        if (isTouched) {
            drawCircle(Color.White.copy(alpha = 0.95f), 16.dp.toPx(), center(note), style = Stroke(2.dp.toPx()))
            drawCircle(Color.White.copy(alpha = 0.35f), 21.dp.toPx(), center(note), style = Stroke(1.dp.toPx()))
        }
    }
}

/** Schritt, bis zu dem der Balken eines gehaltenen Tons reicht; er endet spätestens am Taktende. */
internal val Note.endStep: Int get() = (step + length).coerceAtMost(Song.STEPS)

/** Balken über die Schritte, die ein Ton gehalten wird. */
private fun DrawScope.drawLength(note: Note) {
    if (note.length < 1) return
    val start = center(note)
    val end = start.copy(x = gridX(note.endStep / 16f, size.width))
    drawLine(note.track.color.copy(alpha = 0.55f), start, end, 7.dp.toPx(), StrokeCap.Round)
    drawLine(Color.White.copy(alpha = 0.8f), end.copy(y = end.y - 5.dp.toPx()), end.copy(y = end.y + 5.dp.toPx()), 2.5.dp.toPx(), StrokeCap.Round)
}

private fun DrawScope.drawNote(note: Note, scale: Float, isTouched: Boolean, isSilent: Boolean, focus: Float) {
    val center = center(note)
    val color = note.track.color
    val loudness = 0.3f + 0.875f * note.intensity // Lautere Töne sind größer
    if (!isSilent) {
        val radius = (if (isTouched) 24.dp else 14.dp).toPx() * scale * loudness
        val glow = listOf(
            color.copy(alpha = if (isTouched || scale > 1f) 0.85f else 0.5f * focus),
            color.copy(alpha = 0.2f * focus),
            Color.Transparent
        )
        drawCircle(Brush.radialGradient(glow, center, radius), radius, center)
    }
    drawCircle(
        color.copy(alpha = if (isSilent) 0.5f else maxOf(focus, 0.75f)),
        (if (isTouched) 8.dp else 6.dp).toPx() * scale * loudness,
        center
    )
    drawCircle(Color.White.copy(alpha = if (isSilent) 0.6f else maxOf(focus, 0.75f)), 2.8.dp.toPx() * scale, center)
}

/** Erklungener Ton: kurz größer, mit einem Ring, der nach außen läuft ([progress] 0..1). */
internal fun DrawScope.drawHit(note: Note, progress: Float) {
    if (progress >= 1f) return
    val fading = 1f - progress
    val radius = 10.dp.toPx() + 24.dp.toPx() * progress
    drawNote(note, scale = 1f + fading * 0.6f, isTouched = false, isSilent = false, focus = 1f)
    drawCircle(note.track.color.copy(alpha = fading * 0.85f), radius, center(note), style = Stroke(2.dp.toPx()))
    drawCircle(Color.White.copy(alpha = fading * 0.42f), radius, center(note), style = Stroke(1.dp.toPx()))
}

internal fun DrawScope.drawPlayhead(position: Float) {
    val x = gridX(position, size.width)
    val trail = 48.dp.toPx()
    val accent = Palette.Accent
    drawRect(
        Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.2f), accent.copy(alpha = 0.5f)), x - trail, x),
        Offset(x - trail, 0f),
        Size(trail, size.height)
    )
    drawLine(accent.copy(alpha = 0.2f), Offset(x, 0f), Offset(x, size.height), 6.dp.toPx())
    drawLine(
        Brush.verticalGradient(listOf(Color.Transparent, accent, Color.White, accent, Color.Transparent)),
        Offset(x, 0f),
        Offset(x, size.height),
        2.dp.toPx()
    )
}

/** Weiche Kurve (Catmull-Rom) durch alle Punkte, an beiden Seiten bis zum Rand verlängert. */
private fun DrawScope.curve(points: List<Offset>): Path {
    val all = listOf(Offset(0f, points.first().y)) + points + Offset(size.width, points.last().y)
    return Path().apply {
        moveTo(all[0].x, all[0].y)
        for (i in 0 until all.lastIndex) {
            val from = all[i]
            val to = all[i + 1]
            val control1 = from + (to - all[maxOf(i - 1, 0)]) / 6f
            val control2 = to - (all[minOf(i + 2, all.lastIndex)] - from) / 6f
            cubicTo(control1.x, control1.y, control2.x, control2.y, to.x, to.y)
        }
    }
}
