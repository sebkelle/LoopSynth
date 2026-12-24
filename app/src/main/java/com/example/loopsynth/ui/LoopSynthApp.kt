package com.example.loopsynth.ui

import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.loopsynth.LoopViewModel
import com.example.loopsynth.audio.ExportLength
import com.example.loopsynth.audio.LoopExport
import com.example.loopsynth.music.Track
import com.example.loopsynth.ui.theme.Palette
import java.io.File
import java.io.IOException

private enum class OpenSheet { SOUND, LIBRARY }

@Composable
fun LoopSynthApp(viewModel: LoopViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var openSheet by rememberSaveable { mutableStateOf<OpenSheet?>(null) }
    var showOnboarding by rememberSaveable { mutableStateOf(viewModel.isFirstStart) }

    // Bildschirm während der Wiedergabe anlassen
    val view = LocalView.current
    DisposableEffect(view, uiState.isPlaying) {
        view.keepScreenOn = uiState.isPlaying
        onDispose { view.keepScreenOn = false }
    }

    var trackToRecord by rememberSaveable { mutableStateOf<Track?>(null) }
    val requestMicrophone = rememberLauncherForActivityResult(RequestPermission()) { isGranted ->
        trackToRecord?.takeIf { isGranted }?.let(viewModel::record)
        trackToRecord = null
    }

    var pendingExport by rememberSaveable { mutableStateOf(ExportLength.SHORT) }
    val saveToDevice = rememberLauncherForActivityResult(CreateDocument(WAV_TYPE)) { uri ->
        if (uri != null) {
            viewModel.exportWav(
                length = pendingExport,
                open = { context.contentResolver.openOutputStream(uri) ?: throw IOException("Kein Zugriff auf $uri") },
                onDone = { ok -> context.toast(if (ok) "Gespeichert" else "Speichern fehlgeschlagen") }
            )
        }
    }
    val exportName = { LoopExport.fileName(uiState.document.name, uiState.song.bpm) }

    Surface(Modifier.fillMaxSize(), color = Palette.Background) {
        BoxWithConstraints {
            val isStacked = maxWidth < 600.dp && maxHeight > maxWidth
            val isLarge = !isStacked && maxHeight >= 600.dp
            Column {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    SequencerCanvas(uiState, viewModel.display, viewModel, Modifier.fillMaxSize())
                    if (uiState.visibleNotes.isEmpty()) {
                        Label(
                            "Tippe auf die Fläche, um Töne zu setzen",
                            Modifier.align(Alignment.TopCenter).padding(top = 32.dp),
                            color = Color.White.copy(alpha = 0.55f),
                            size = 16.sp,
                            weight = FontWeight.Normal
                        )
                    }
                }
                ControlPanel(
                    uiState = uiState,
                    viewModel = viewModel,
                    isStacked = isStacked,
                    isLarge = isLarge,
                    onRecord = { track ->
                        val permission = Manifest.permission.RECORD_AUDIO
                        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
                            viewModel.record(track)
                        } else {
                            trackToRecord = track
                            requestMicrophone.launch(permission)
                        }
                    },
                    onOpenSound = { openSheet = OpenSheet.SOUND },
                    onOpenLibrary = { openSheet = OpenSheet.LIBRARY },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            when (openSheet) {
                OpenSheet.SOUND -> SoundEditorSheet(uiState, viewModel) { openSheet = null }
                OpenSheet.LIBRARY -> LibrarySheet(
                    uiState = uiState,
                    viewModel = viewModel,
                    onSaved = { name -> context.toast("„$name“ gespeichert") },
                    onShare = { length ->
                        val file = newShareFile(context, exportName())
                        viewModel.exportWav(length, open = { file.outputStream() }) { ok ->
                            if (ok) shareAudio(context, file) else context.toast("Export fehlgeschlagen")
                        }
                    },
                    onSaveToDevice = { length ->
                        pendingExport = length
                        saveToDevice.launch(exportName())
                    },
                    onDismiss = { openSheet = null }
                )
                null -> {}
            }
            if (showOnboarding) {
                Onboarding(
                    onDemo = {
                        showOnboarding = false
                        viewModel.randomGroove()
                        viewModel.setPlaying(true)
                    },
                    onSkip = { showOnboarding = false }
                )
            }
        }
    }
}

private const val WAV_TYPE = "audio/wav"

private fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

/** Datei im Cache, die andere Apps über den FileProvider lesen dürfen; räumt ältere Exporte weg. */
private fun newShareFile(context: Context, name: String): File {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val anHourAgo = System.currentTimeMillis() - 60 * 60 * 1000
    dir.listFiles()?.filter { it.lastModified() < anHourAgo }?.forEach { it.delete() }
    return File(dir, name)
}

private fun shareAudio(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType(WAV_TYPE)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(send, "Loop teilen"))
}
