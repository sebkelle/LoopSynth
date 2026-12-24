package com.example.loopsynth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Accent = Color(0xFF00E5FF)
private val Danger = Color(0xFFFF5252)
private val FieldShape = RoundedCornerShape(10.dp)

/** Bibliothek: links aktuellen Loop speichern und exportieren, rechts gespeicherte Loops. */
@Composable
fun LoopLibrarySheet(
    savedLoops: List<LibraryLoop>,
    currentLoopName: String?,
    canExport: Boolean,
    isExporting: Boolean,
    onSave: (String) -> Unit,
    onLoad: (String) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onShare: (ExportLength) -> Unit,
    onSaveToDevice: (ExportLength) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color(0xFF121722),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, Accent.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("📂 Meine Loops", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(40.dp)
                        .background(Color(0xFF1B2333), CircleShape)
                        .border(1.dp, Color(0xFF2A364F), CircleShape)
                        .semantics { contentDescription = "Schließen" }
                ) { Text("✕", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            }
            Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(
                    modifier = Modifier.weight(0.45f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SaveSection(savedLoops, currentLoopName, onSave)
                    ExportSection(canExport, isExporting, onShare, onSaveToDevice)
                }
                LoopList(savedLoops, currentLoopName, onLoad, onDuplicate, onDelete, Modifier.weight(0.55f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Color(0xFF8FA3BF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun SaveSection(savedLoops: List<LibraryLoop>, currentLoopName: String?, onSave: (String) -> Unit) {
    var name by rememberSaveable(currentLoopName) {
        mutableStateOf(currentLoopName ?: nextLoopName(savedLoops))
    }
    val exists = savedLoops.any { it.name == name.trim() }
    SectionTitle("Aktuellen Loop speichern")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(MAX_NAME_LENGTH) },
            singleLine = true,
            placeholder = { Text("Name", color = Color(0xFF63748D), fontSize = 13.sp) },
            modifier = Modifier.weight(1f).semantics { contentDescription = "Name des Loops" },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color(0xFF1B2333),
                unfocusedContainerColor = Color(0xFF1B2333),
                focusedBorderColor = Accent,
                unfocusedBorderColor = Color(0xFF2B384F),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            shape = FieldShape
        )
        SheetButton(if (exists) "Überschreiben" else "💾 Speichern", enabled = name.isNotBlank()) { onSave(name) }
    }
}

@Composable
private fun ExportSection(
    canExport: Boolean,
    isExporting: Boolean,
    onShare: (ExportLength) -> Unit,
    onSaveToDevice: (ExportLength) -> Unit
) {
    var length by rememberSaveable { mutableStateOf(ExportLength.SHORT) }
    val enabled = canExport && !isExporting
    SectionTitle("Als Audio exportieren (WAV)")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(FieldShape)
            .border(1.dp, Color(0xFF2B384F), FieldShape)
    ) {
        ExportLength.entries.forEach { option ->
            val selected = option == length
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (selected) Accent.copy(alpha = 0.3f) else Color.Transparent)
                    .clickable(role = Role.RadioButton) { length = option },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    option.label,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetButton("📤 Teilen", enabled, Modifier.weight(1f)) { onShare(length) }
        SheetButton("⬇️ Auf Gerät", enabled, Modifier.weight(1f)) { onSaveToDevice(length) }
    }
    val hint = when {
        isExporting -> "Audio wird erstellt …"
        !canExport -> "Es gibt gerade nichts Hörbares zu exportieren."
        else -> null
    }
    if (hint != null) Text(hint, color = Color(0xFF8FA3BF), fontSize = 12.sp)
}

@Composable
private fun LoopList(
    savedLoops: List<LibraryLoop>,
    currentLoopName: String?,
    onLoad: (String) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier
) {
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    if (savedLoops.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                "Noch keine Loops gespeichert.\nGib links einen Namen ein und tippe auf Speichern.",
                color = Color(0xFF8FA3BF),
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }
        return
    }
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(savedLoops, key = { it.name }) { entry ->
            val isCurrent = entry.name == currentLoopName
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1B2333))
                    .border(1.dp, if (isCurrent) Accent else Color(0xFF2B384F), RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = "Loop laden", role = Role.Button) { onLoad(entry.name) }
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(
                        entry.name,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(entry.loop.summary(), color = Color(0xFF8FA3BF), fontSize = 11.sp, maxLines = 1)
                }
                if (confirmDelete == entry.name) {
                    RowAction("Löschen", "${entry.name} endgültig löschen", Danger) {
                        confirmDelete = null
                        onDelete(entry.name)
                    }
                    RowAction("Behalten", "${entry.name} behalten", Color.White) { confirmDelete = null }
                } else {
                    RowAction("⧉", "${entry.name} duplizieren", Color.White) { onDuplicate(entry.name) }
                    RowAction("🗑", "${entry.name} löschen", Danger) { confirmDelete = entry.name }
                }
            }
        }
    }
}

@Composable
private fun RowAction(label: String, description: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = color, fontSize = if (label.length > 2) 12.sp else 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SheetButton(text: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = FieldShape,
        contentPadding = PaddingValues(horizontal = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Accent,
            contentColor = Color.Black,
            disabledContainerColor = Accent.copy(alpha = 0.2f),
            disabledContentColor = Color.White.copy(alpha = 0.4f)
        )
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

private const val MAX_NAME_LENGTH = 40

private fun SavedLoop.summary(): String =
    "$bpm BPM · ${if (bars == 1) "1 Takt" else "$bars Takte"} · ${Tuning.SCALE_NAMES[scaleMode]}"

/** Vorschlag für einen neuen Loop: "Loop 1", "Loop 2" usw. */
private fun nextLoopName(savedLoops: List<LibraryLoop>): String {
    val taken = savedLoops.map { it.name }.toSet()
    return generateSequence(1) { it + 1 }.map { "Loop $it" }.first { it !in taken }
}

@Preview(widthDp = 850, heightDp = 390)
@Composable
private fun LoopLibrarySheetPreview() {
    val loop = SavedLoop(emptyList(), 2, 110, 1, 0, emptySet())
    LoopLibrarySheet(
        savedLoops = listOf(LibraryLoop("Refrain", 2, loop), LibraryLoop("Strophe", 1, loop)),
        currentLoopName = "Refrain",
        canExport = true,
        isExporting = false,
        onSave = {}, onLoad = {}, onDuplicate = {}, onDelete = {}, onShare = {}, onSaveToDevice = {}, onDismiss = {}
    )
}
