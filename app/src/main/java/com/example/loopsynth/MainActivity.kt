package com.example.loopsynth

import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val viewModel: LoopViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                LoopViewModel(application) as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemUI()

        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.startAudio()
                Lifecycle.Event.ON_PAUSE -> viewModel.pauseAudio()
                else -> {}
            }
        })

        setContent {
            com.example.loopsynth.ui.theme.LoopSynthTheme {
                LoopSynthApp(viewModel = viewModel)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemUI()
        }
    }

    private fun hideSystemUI() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}

@Composable
fun LoopSynthApp(
    viewModel: LoopViewModel = remember { LoopViewModel() }
) {
    val uiState by viewModel.uiState.collectAsState()
    val pulseTrigger by viewModel.pulseTrigger.collectAsState()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current

    // Selected Instrument (0 = Kick, 1 = Snare, 2 = Hi-Hat, 3 = Bass, 4 = Synth, 5 = Marimba, 6 = Pad, 7..10 = Custom Slots 1..4)
    var selectedInstrument by remember { mutableIntStateOf(0) }

    // Onboarding beim ersten Start
    var showOnboarding by remember { mutableStateOf(!viewModel.isOnboardingDone()) }

    // State für die Anzeige des Sound-Editors (SynthEditorSheet)
    var showSynthEditor by rememberSaveable { mutableStateOf(false) }

    // Bibliothek mit gespeicherten Loops und Export
    var showLibrary by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = showSynthEditor || showLibrary) {
        showSynthEditor = false
        showLibrary = false
    }

    // Bildschirm während der Wiedergabe anlassen
    val view = LocalView.current
    DisposableEffect(view, uiState.isPlaying) {
        view.keepScreenOn = uiState.isPlaying
        onDispose { view.keepScreenOn = false }
    }

    // Synchronisiere selectedInstrument, wenn sich das aktive Instrument im ViewModel ändert (z. B. nach Aufnahmen)
    LaunchedEffect(uiState.selectedInstrument) {
        selectedInstrument = uiState.selectedInstrument
    }

    // Permission Handling für die Mikrofon-Aufnahme
    var pendingRecordSlot by remember { mutableStateOf<Int?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            pendingRecordSlot?.let { slot ->
                viewModel.startRecordingCustomSlot(slot)
                pendingRecordSlot = null
            }
        } else {
            pendingRecordSlot = null
        }
    }

    val handleRecordSlot: (Int) -> Unit = { slotIndex ->
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            viewModel.startRecordingCustomSlot(slotIndex)
        } else {
            pendingRecordSlot = slotIndex
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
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
    val exportName = { LoopExport.fileName(uiState.currentLoopName, uiState.bpm) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF080B12)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF080B12))
            ) {
                // 1. Spielfeld
                val patchTranspose = uiState.activePatch.pitchOffsetSemitones.roundToInt()
                val noteLabels = remember(selectedInstrument, uiState.scaleMode, patchTranspose) {
                    when (selectedInstrument) {
                        3 -> Tuning.noteLabels(uiState.scaleMode, patchTranspose - 12) // Bass klingt eine Oktave tiefer
                        in 4..6 -> Tuning.noteLabels(uiState.scaleMode, patchTranspose)
                        else -> emptyList()
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    RadialSequencerCanvas(
                        orbs = uiState.orbs,
                        playheadAngle = uiState.playheadAngle,
                        isPlaying = uiState.isPlaying,
                        bpm = uiState.bpm,
                        selectedInstrument = selectedInstrument,
                        pulseTrigger = pulseTrigger,
                        kickPulseTimestamp = uiState.kickPulseTimestamp,
                        mutedInstruments = uiState.silentInstruments,
                        noteLabels = noteLabels,
                        showPlayhead = uiState.playBar == uiState.viewBar,
                        modifier = Modifier.fillMaxSize(),
                        onGestureStart = { viewModel.beginGesture() },
                        onGestureEnd = { viewModel.endGesture() },
                        onPaintOrb = { angle, radius -> viewModel.paintOrbAt(angle, radius) },
                        onAddOrb = { angle, radius, size, inst ->
                            viewModel.addOrb(angle, radius, size, inst)
                        },
                        onMoveOrb = { id, angle, radius ->
                            viewModel.moveOrb(id, angle, radius)
                        },
                        onTapOrb = { id -> viewModel.cycleIntensity(id) },
                        onDeleteOrb = { id ->
                            viewModel.removeOrb(id)
                        },
                        onUpdateOrbArc = { id, angle, radius, sweep ->
                            viewModel.updateOrbArc(id, angle, radius, sweep)
                        }
                    )
                    if (uiState.bars > 1) {
                        BarSelector(
                            bars = uiState.bars,
                            viewBar = uiState.viewBar,
                            playBar = if (uiState.isPlaying) uiState.playBar else null,
                            onSelect = { viewModel.setViewBar(it) },
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                    }
                }

                // 2. ControlPanel direkt darunter
                ControlPanel(
                    uiState = uiState,
                    selectedInstrument = selectedInstrument,
                    activeDjEffect = uiState.activeDjEffect,
                    onDjEffectChange = { viewModel.setDjEffect(it) },
                    onScaleModeChange = { viewModel.setScaleMode(it) },
                    onBarsChange = { viewModel.setBars(it) },
                    onSwingChange = { viewModel.setSwing(it) },
                    onSelectInstrument = { idx ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        selectedInstrument = idx
                        viewModel.selectInstrument(idx)
                    },
                    onTogglePlay = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.togglePlay()
                    },
                    onBpmChange = { newBpm ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.setBpm(newBpm)
                    },
                    onGeneratePresetPattern = { instIdx ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.generatePresetPattern(instIdx, 4)
                    },
                    onClearAll = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.clearAll()
                    },
                    onUndo = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.undo()
                    },
                    onGenerateRandomGroove = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.generateRandomGroove()
                    },
                    onToggleMute = { instIdx ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.toggleMute(instIdx)
                    },
                    onRecordSlot = { slotIndex ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        handleRecordSlot(slotIndex)
                    },
                    onStopRecordingEarly = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.stopRecordingEarly()
                    },
                    onClearInstrument = { instIdx ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.clearInstrument(instIdx)
                    },
                    onOpenSynthEditor = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showSynthEditor = true
                    },
                    onOpenLibrary = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showLibrary = true
                    },
                    onVolumeChange = { instIdx, volume -> viewModel.setTrackVolume(instIdx, volume) },
                    onToggleSolo = { instIdx ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.toggleSolo(instIdx)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            // Leerer Zustand: Hinweis mitten auf der Spielfläche
            if (uiState.orbs.isEmpty() && !showOnboarding) {
                Text(
                    text = "Tippe auf die Fläche, um Töne zu setzen",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 16.sp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 32.dp)
                )
            }

            // Onboarding-Overlay (nur beim ersten Start)
            if (showOnboarding) {
                OnboardingOverlay(
                    onDemo = {
                        viewModel.setOnboardingDone()
                        showOnboarding = false
                        viewModel.generateRandomGroove()
                        if (!uiState.isPlaying) viewModel.togglePlay()
                    },
                    onSkip = {
                        viewModel.setOnboardingDone()
                        showOnboarding = false
                    }
                )
            }

            // 3. SynthEditorSheet Overlay
            if (showSynthEditor) {
                val currentInstInfo = (Instruments + CustomInstruments).find { it.index == selectedInstrument }
                val trackName = currentInstInfo?.let { "${it.symbol} ${it.name}" } ?: "🎹 Synth"
                val trackColor = currentInstInfo?.color ?: Color(0xFF69F0AE)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showSynthEditor = false },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    SynthEditorSheet(
                        trackName = trackName,
                        trackColor = trackColor,
                        activePatch = uiState.activePatch,
                        savedPresets = uiState.savedPresets,
                        onPatchChange = { patch -> viewModel.updateActivePatch(patch) },
                        onPreviewSound = { viewModel.updateActivePatch(uiState.activePatch, playPreview = true) },
                        onResetPatch = { viewModel.resetActivePatch() },
                        onSavePreset = { name -> viewModel.saveCurrentPatchAs(name) },
                        onLoadPreset = { patch -> viewModel.loadSavedPatch(patch) },
                        onDeletePreset = { name -> viewModel.deleteSavedPatch(name) },
                        onDismiss = { showSynthEditor = false },
                        modifier = Modifier
                            .padding(12.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { /* Verhindert Klicks durch das Sheet hindurch */ }
                    )
                }
            }

            // 4. Bibliothek mit gespeicherten Loops und Export
            if (showLibrary) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showLibrary = false }
                        .imePadding()
                ) {
                    LoopLibrarySheet(
                        savedLoops = uiState.savedLoops,
                        currentLoopName = uiState.currentLoopName,
                        canExport = uiState.hasAudibleNodes,
                        isExporting = uiState.isExporting,
                        onSave = { name ->
                            viewModel.saveLoopAs(name)
                            context.toast("„${name.trim()}“ gespeichert")
                        },
                        onLoad = { name ->
                            viewModel.loadLoop(name)
                            showLibrary = false
                        },
                        onDuplicate = { name -> viewModel.duplicateLoop(name) },
                        onDelete = { name -> viewModel.deleteLoop(name) },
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
                        onDismiss = { showLibrary = false },
                        modifier = Modifier
                            .padding(12.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { /* Verhindert Klicks durch das Sheet hindurch */ }
                    )
                }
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

@Preview(showBackground = true)
@Composable
fun LoopSynthAppPreview() {
    com.example.loopsynth.ui.theme.LoopSynthTheme {
        LoopSynthApp()
    }
}

@Composable
private fun OnboardingOverlay(onDemo: () -> Unit, onSkip: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.8f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Text("Willkommen bei LoopSynth", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            listOf(
                "👆 Tippen setzt einen Ton, Wischen malt eine Linie",
                "✋ Ziehen verschiebt einen Ton, Antippen ändert die Lautstärke, Doppeltippen löscht ihn",
                "🎹 Unten wählst du Instrument, 🎙️ eigene Aufnahmen ⚡ Effekte, 🎼 Skala, Takte, Swing und 🎚️ Lautstärke",
                "📂 speichert deine Loops und exportiert sie als Audio",
                "🔇 Instrument lange drücken schaltet es stumm"
            ).forEach { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF00E5FF).copy(alpha = 0.3f))
                        .border(1.5.dp, Color(0xFF00E5FF), RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button, onClick = onDemo)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) { Text("▶ Demo-Groove starten", color = Color(0xFF00E5FF), fontWeight = FontWeight.ExtraBold) }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button, onClick = onSkip)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) { Text("Selbst loslegen", color = Color.White, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
