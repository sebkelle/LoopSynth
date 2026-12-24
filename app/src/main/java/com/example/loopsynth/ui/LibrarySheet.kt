package com.example.loopsynth.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.loopsynth.LoopUiState
import com.example.loopsynth.LoopViewModel
import com.example.loopsynth.audio.ExportLength
import com.example.loopsynth.data.LibraryLoop
import com.example.loopsynth.data.nextLoopName
import com.example.loopsynth.music.Song
import com.example.loopsynth.ui.theme.Palette

/** Bibliothek: aktuellen Loop speichern und exportieren, daneben oder darunter die gespeicherten Loops. */
@Composable
internal fun LibrarySheet(
    uiState: LoopUiState,
    viewModel: LoopViewModel,
    onSaved: (String) -> Unit,
    onShare: (ExportLength) -> Unit,
    onSaveToDevice: (ExportLength) -> Unit,
    onDismiss: () -> Unit
) = Sheet("📂 Meine Loops", Palette.Accent, onDismiss) {
    val currentLoop = @Composable {
        SaveSection(uiState.library, uiState.document.name) { name ->
            viewModel.saveLoopAs(name)
            onSaved(name.trim())
        }
        ExportSection(uiState.hasAudibleNotes, uiState.isExporting, onShare, onSaveToDevice)
    }
    val savedLoops = @Composable { modifier: Modifier ->
        LoopList(uiState.library, uiState.document.name, viewModel, onLoaded = onDismiss, modifier)
    }
    BoxWithConstraints(Modifier.weight(1f)) {
        if (maxWidth < 560.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                currentLoop()
                savedLoops(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp))
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(
                    modifier = Modifier.weight(0.45f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) { currentLoop() }
                savedLoops(Modifier.weight(0.55f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) = Label(text, color = Palette.TextMuted)

@Composable
private fun SaveSection(library: List<LibraryLoop>, currentName: String?, onSave: (String) -> Unit) {
    var name by rememberSaveable(currentName) { mutableStateOf(currentName ?: nextLoopName(library)) }
    val exists = library.any { it.name == name.trim() }
    SectionTitle("Aktuellen Loop speichern")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        NameField(name, "Name", "Name des Loops", Modifier.weight(1f)) { name = it }
        FilledButton(if (exists) "Überschreiben" else "💾 Speichern", enabled = name.isNotBlank()) { onSave(name) }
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
    Segments("Länge", ExportLength.entries, length, ExportLength::label, Modifier.height(TouchSize)) { length = it }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledButton("📤 Teilen", Modifier.weight(1f), enabled = enabled) { onShare(length) }
        FilledButton("⬇️ Auf Gerät", Modifier.weight(1f), enabled = enabled) { onSaveToDevice(length) }
    }
    if (isExporting) SectionTitle("Audio wird erstellt …")
    if (!canExport) SectionTitle("Es gibt gerade nichts Hörbares zu exportieren.")
}

@Composable
private fun LoopList(
    library: List<LibraryLoop>,
    currentName: String?,
    viewModel: LoopViewModel,
    onLoaded: () -> Unit,
    modifier: Modifier
) {
    if (library.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                "Noch keine Loops gespeichert.\nGib oben einen Namen ein und tippe auf Speichern.",
                color = Palette.TextMuted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }
        return
    }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(library, key = { it.name }) { loop ->
            val name = loop.name
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .tile(
                        RoundedCornerShape(12.dp),
                        fill = Palette.Raised,
                        border = if (name == currentName) Palette.Accent else Palette.Outline,
                        borderWidth = 1.dp
                    )
                    .clickable(onClickLabel = "Loop laden", role = Role.Button) {
                        viewModel.loadLoop(name)
                        onLoaded()
                    }
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Label(name, size = 14.sp)
                    Label(loop.song.summary(), color = Palette.TextMuted, size = 11.sp)
                }
                if (confirmDelete == name) {
                    RowAction("Löschen", "$name endgültig löschen", Palette.Danger) {
                        confirmDelete = null
                        viewModel.deleteLoop(name)
                    }
                    RowAction("Behalten", "$name behalten", Color.White) { confirmDelete = null }
                } else {
                    RowAction("⧉", "$name duplizieren", Color.White) { viewModel.duplicateLoop(name) }
                    RowAction("🗑", "$name löschen", Palette.Danger) { confirmDelete = name }
                }
            }
        }
    }
}

@Composable
private fun RowAction(label: String, description: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = TouchSize)
            .tappable(onClick = onClick)
            .describe(description)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) { Label(label, color = color, size = if (label.length > 2) 12.sp else 17.sp) }
}

private fun Song.summary(): String = "$bpm BPM · ${if (bars == 1) "1 Takt" else "$bars Takte"} · ${scale.label}"
